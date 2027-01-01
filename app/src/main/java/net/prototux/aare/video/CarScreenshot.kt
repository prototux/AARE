package net.prototux.aare.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Saves a picture of the car screen, as it's sent to the car, to a PNG in AARE's own folder
 * (Android/data/net.prototux.aare/files/Pictures, no permission needed), or the folder picked in
 * [CaptureFolder]. [CarScreenCaptureSink] hands over the next key frame after [take]; it's decoded
 * off the encoder's thread. Decoding the stream, rather than copying the window, also catches what
 * hosted apps draw on their own surfaces.
 */
object CarScreenshot {
    private val _live = MutableStateFlow(false)
    /** Whether the car screen is being encoded, so there's something to take. */
    val live: StateFlow<Boolean> = _live.asStateFlow()

    @Volatile internal var wanted = false
        private set

    @Volatile private var liveOwner: Any? = null
    @Volatile private var keyFrameRequester: (() -> Unit)? = null

    /** A picture being decoded and saved: one at a time, so a second press waits for it to finish. */
    private val busy = AtomicBoolean(false)

    fun take() {
        if (!_live.value || busy.get()) return
        wanted = true
        // Ask for a key frame immediately so a static car screen still captures without waiting.
        keyFrameRequester?.invoke()
    }

    internal fun setLive(owner: Any, onRequestKeyFrame: () -> Unit) {
        liveOwner = owner
        keyFrameRequester = onRequestKeyFrame
        _live.value = true
    }

    internal fun clearLive(owner: Any) {
        if (liveOwner !== owner) return
        liveOwner = null
        keyFrameRequester = null
        _live.value = false
        wanted = false
    }

    /** Called off-path with a private copy of a key frame and the codec config before it. */
    internal fun onKeyFrame(context: Context, mime: String, width: Int, height: Int, config: ByteArray?, frame: ByteArray) {
        wanted = false
        if (!busy.compareAndSet(false, true)) return
        val app = context.applicationContext
        thread(name = "aare-screenshot") {
            val result = runCatching {
                val bitmap = decode(mime, width, height, config, frame)
                val dir = app.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: app.filesDir
                dir.mkdirs()
                val file = File(dir, captureFileName("png"))
                try {
                    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "the picture couldn't be written" } }
                } catch (e: Exception) {
                    file.delete()
                    throw e
                } finally {
                    bitmap.recycle()
                }
                CaptureFolder.deliver(app, file, "image/png")
            }
            busy.set(false)
            result.onSuccess { DiagLog.add("car screenshot saved: $it") }
                .onFailure { DiagLog.add("car screenshot failed (${it.javaClass.simpleName}: ${it.message})") }
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(app, result.fold({ app.getString(R.string.capture_screenshot_saved, it) },
                    { app.getString(R.string.capture_screenshot_failed) }), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun decode(mime: String, width: Int, height: Int, config: ByteArray?, frame: ByteArray): Bitmap {
        val dec = MediaCodec.createDecoderByType(mime)
        try {
            val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            }
            dec.configure(format, null, null, 0)
            dec.start()
            fun queue(bytes: ByteArray, flags: Int) {
                val i = dec.dequeueInputBuffer(1_000_000)
                check(i >= 0) { "the decoder has no input buffer" }
                dec.getInputBuffer(i)!!.apply { clear(); put(bytes) }
                dec.queueInputBuffer(i, 0, bytes.size, 0, flags)
            }
            if (config != null) queue(config, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
            queue(frame, 0)
            queue(ByteArray(0), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            val info = MediaCodec.BufferInfo()
            val deadline = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < deadline) {
                val o = dec.dequeueOutputBuffer(info, 100_000)
                if (o < 0) continue
                if (info.size > 0) {
                    val bitmap = dec.getOutputImage(o)?.use { toBitmap(it) }
                    dec.releaseOutputBuffer(o, false)
                    if (bitmap != null) return bitmap
                } else {
                    dec.releaseOutputBuffer(o, false)
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            error("the decoder gave no picture")
        } finally {
            runCatching { dec.stop() }
            runCatching { dec.release() }
        }
    }

    /** YUV 4:2:0 (any layout) to an ARGB bitmap of the image's crop rectangle. BT.601, limited range. */
    private fun toBitmap(image: Image): Bitmap {
        check(image.format == ImageFormat.YUV_420_888) { "unexpected picture format ${image.format}" }
        val crop = image.cropRect
        val w = crop.width()
        val h = crop.height()
        val (yP, uP, vP) = image.planes
        val y = yP.buffer; val u = uP.buffer; val v = vP.buffer
        val px = IntArray(w * h)
        for (row in 0 until h) {
            val yr = (row + crop.top) * yP.rowStride
            val cr = ((row + crop.top) / 2) * uP.rowStride
            val vr = ((row + crop.top) / 2) * vP.rowStride
            for (col in 0 until w) {
                val x = col + crop.left
                px[row * w + col] = yuvToArgb(
                    y.get(yr + x * yP.pixelStride).toInt() and 0xff,
                    u.get(cr + (x / 2) * uP.pixelStride).toInt() and 0xff,
                    v.get(vr + (x / 2) * vP.pixelStride).toInt() and 0xff,
                )
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

/** One pixel, BT.601 limited range: [y], [u], [v] as stored (0..255), to an opaque ARGB colour. */
internal fun yuvToArgb(y: Int, u: Int, v: Int): Int {
    val c = 1192 * (y - 16).coerceAtLeast(0)
    val uu = u - 128
    val vv = v - 128
    val r = ((c + 1634 * vv) shr 10).coerceIn(0, 255)
    val g = ((c - 833 * vv - 400 * uu) shr 10).coerceIn(0, 255)
    val b = ((c + 2066 * uu) shr 10).coerceIn(0, 255)
    return (0xff shl 24) or (r shl 16) or (g shl 8) or b
}
