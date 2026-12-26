package net.prototux.aare.car

import android.content.Context
import android.os.Build
import android.util.Log
import net.prototux.aare.aap.MessageTap
import net.prototux.aare.aap.ProtocolTrace
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

/**
 * Settings.recordCarData: writes every message of a car session, sent and received, to a file: what
 * a car really gives, also the fields AARE doesn't know. Sound, picture and pings stay out
 * ([ProtocolTrace.recorded]), and so does the content of what holds secrets or people ([PRIVATE]).
 *
 * One gzipped text file per connection, a line per message: time, "rx" from the car or "tx" to it,
 * channel, name, id, size and the body in hex. A message that says the same as the last of its kind
 * is only counted. The car's position is in there, so the files stay in AARE's own folder on the
 * phone and nothing of them goes to the connection log.
 */
class CarRecorder(private val file: File, private val maxBytes: Long = MAX_BYTES) : MessageTap {
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "aare-car-recorder").apply { isDaemon = true } }

    /** Nothing more is written: closed, full, or the file can't be. */
    @Volatile private var failed = false
    internal val recording: Boolean get() = !failed

    // All below: the writer's thread only.
    private var out: GZIPOutputStream? = null
    private var flushedAt = 0L
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)
    private class Last(val body: ByteArray, var again: Int = 0)
    private val last = HashMap<String, Last>()

    override fun onMessage(received: Boolean, channel: String?, channelId: Int, id: Int, body: ByteArray) {
        if (failed) return
        val at = System.currentTimeMillis()
        // Refused once closed: a message on the session's way out.
        runCatching { writer.execute { write(at, received, channel, channelId, id, body) } }
    }

    /** Writes what is still waiting and closes the file; returns at once. */
    fun close() {
        runCatching {
            writer.execute {
                last.forEach { (what, l) -> if (l.again > 0) line("$what: the last one came ${l.again} more times") }
                runCatching { out?.close() }
                out = null
                failed = true
            }
            writer.shutdown()
        }
    }

    /** For tests: waits until the file is written. */
    internal fun awaitClosed() { writer.awaitTermination(5, TimeUnit.SECONDS) }

    private fun write(at: Long, received: Boolean, channel: String?, channelId: Int, id: Int, body: ByteArray) {
        val what = "${if (received) "rx" else "tx"} ${channel ?: "control"}#$channelId ${ProtocolTrace.name(channel, id)} 0x${id.toString(16)}"
        // A sensor batch's first byte tells which sensor it's about: each has its own last value.
        val key = if (body.isEmpty()) what else "$what/${body[0]}"
        val before = last[key]
        if (before != null && before.body.contentEquals(body)) { before.again++; return }
        last[key] = Last(body)
        val again = if (before != null && before.again > 0) " (the one before came ${before.again} more times)" else ""
        val content = if (channel in PRIVATE) "left out" else body.joinToString("") { "%02x".format(it) }
        line("${time.format(Date(at))} $what ${body.size} bytes$again: $content")
        if (at - flushedAt >= FLUSH_MS) {
            flushedAt = at
            runCatching { out?.flush() }
        }
    }

    private fun line(text: String) {
        if (failed) return
        try {
            val o = out ?: open().also { out = it }
            o.write(text.toByteArray())
            o.write('\n'.code)
            if (file.length() < maxBytes) return
            o.write("the file is full\n".toByteArray())
            o.close()
        } catch (e: IOException) {
            Log.w(TAG, "recording stopped", e)
        }
        out = null
        failed = true
    }

    // syncFlush: a flush writes all there is, so the file can be read up to there if the app is killed.
    private fun open(): GZIPOutputStream {
        file.parentFile?.mkdirs()
        return GZIPOutputStream(FileOutputStream(file), 8192, true)
    }

    companion object {
        private const val TAG = "AareCarRecorder"
        private const val DIR = "car"
        private const val FLUSH_MS = 5_000L
        private const val MAX_BYTES = 24L * 1024 * 1024
        private const val KEPT = 12

        /** Wi-Fi password, Bluetooth addresses and PIN, calls, what is playing. */
        private val PRIVATE = setOf("wifi", "bluetooth", "phonestatus", "playback")

        /** On Android 10 and older other apps with the storage permission could read the external folder. */
        private fun folder(context: Context): File? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.getExternalFilesDir(null)?.let { File(it, DIR) } else File(context.filesDir, DIR)

        fun folderPath(context: Context): String = folder(context)?.absolutePath ?: DIR

        /** A recorder for a new connection; the oldest files beyond [KEPT] go. */
        fun create(context: Context): CarRecorder? {
            val dir = folder(context) ?: return null
            files(dir).dropLast(KEPT - 1).forEach { it.delete() }
            return CarRecorder(File(dir, "car-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())}.txt.gz"))
        }

        fun deleteAll(context: Context) { folder(context)?.let { dir -> files(dir).forEach { it.delete() } } }

        /** Oldest first: the names sort by time. */
        private fun files(dir: File): List<File> =
            dir.listFiles().orEmpty().filter { it.name.startsWith("car-") && it.name.endsWith(".txt.gz") }.sortedBy { it.name }
    }
}
