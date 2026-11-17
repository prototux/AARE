package net.prototux.aare.car

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import net.prototux.aare.BuildConfig
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.util.UUID

/**
 * Records what the car reports, as newline-delimited JSON, so it can be analysed off the phone.
 *
 * Three kinds of line are written:
 *
 *  - `discovery`, once per session: the whole [ServiceDiscoveryResponse] as base64, plus the phone
 *    and app versions. It is the car's capability sheet: identity, display name, every service and
 *    channel, video configurations, touch panels, advertised sensors.
 *  - `video`, once per projection (re)start: the negotiated frame, margins/insets, density, codec
 *    and the touch panel the car declares.
 *  - `batch`, for every sensor batch: the protobuf [SensorBatch] as base64, exactly as the car sent
 *    it, with a wall-clock and an elapsed timestamp and the names of the sensors in it.
 *
 * The protobuf messages are stored as bytes, not as JSON: protobuf-javalite has no descriptors, and
 * a hand-written decoder on the phone would silently drop any field this build does not know (the
 * energy-model and trailer sensors, 23-26, for instance). Keeping the bytes is lossless; the
 * analysis script (analyze-car-data.py) decodes them with the .proto files and the fixed-point
 * fields the car actually used.
 *
 * A `end` line closes the session. Every line is flushed as it is written, so a crash or unplug
 * keeps everything up to the last batch.
 *
 * Off by default: [enabled] follows the user's setting. Writes happen on the caller's thread (the
 * session's reader thread); a batch line is small and the file is local, so no queue is needed.
 * Contains location and driving data: only share it with people the user trusts.
 */
object CarDataRecorder {
    private const val TAG = "AareCarData"
    private const val VERSION = 1
    private const val MAX_BYTES = 64L * 1024 * 1024
    private const val FILE_NAME = "car-data.ndjson"
    private const val PREVIOUS_NAME = "car-data.previous.ndjson"

    @Volatile var enabled = false
        private set

    private data class Meta(val id: String, val peer: String, val transport: String)

    private var appContext: Context? = null
    private var meta: Meta? = null
    private var writer: BufferedWriter? = null

    /** Discovery and video lines, written before the first batch (or as soon as they arrive). */
    private val preamble = ArrayList<String>(2)

    @Synchronized
    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) {
            closeWriter()
        } else if (meta != null) {
            ensureOpen()
            flushPreamble()
        }
    }

    /** A new connection: start a session id and append to the recording file. */
    @Synchronized
    fun sessionStart(context: Context, peer: String, transport: String) {
        appContext = context.applicationContext
        closeWriter()
        preamble.clear()
        meta = Meta(UUID.randomUUID().toString().take(8), peer, transport)
    }

    /** The car's capability sheet, once per session. */
    @Synchronized
    fun discovery(response: ServiceDiscoveryResponse, name: String) {
        val m = meta ?: return
        val line = buildString(4096) {
            append("{\"v\":").append(VERSION)
            append(",\"t\":").append(System.currentTimeMillis())
            append(",\"type\":\"discovery\"")
            append(",\"session\":").append(quote(m.id))
            append(",\"peer\":").append(quote(m.peer))
            append(",\"name\":").append(quote(name))
            append(",\"transport\":").append(quote(m.transport))
            append(",\"app\":").append(quote(BuildConfig.VERSION_NAME))
            append(",\"phone\":").append(quote("${Build.MANUFACTURER} ${Build.MODEL}"))
            append(",\"android\":").append(Build.VERSION.SDK_INT)
            append(",\"response_b64\":").append(quote(base64(response.toByteArray())))
            append('}')
        }
        preamble += line
        if (enabled) {
            ensureOpen()
            flushPreamble()
        }
    }

    /** The negotiated video: frame, margins/insets, density, codec and the panel the car declares. */
    @Synchronized
    fun video(description: String, codec: String, dpi: Int, touch: Pair<Int, Int>?, layout: ProjectionLayout) {
        val m = meta ?: return
        val line = buildString(256) {
            append("{\"v\":").append(VERSION)
            append(",\"t\":").append(System.currentTimeMillis())
            append(",\"type\":\"video\"")
            append(",\"session\":").append(quote(m.id))
            append(",\"description\":").append(quote(description))
            append(",\"codec\":").append(quote(codec))
            append(",\"dpi\":").append(dpi)
            append(",\"frame\":{\"width\":").append(layout.width).append(",\"height\":").append(layout.height)
            append(",\"margin_left\":").append(layout.marginLeft).append(",\"margin_top\":").append(layout.marginTop)
            append(",\"margin_right\":").append(layout.marginRight).append(",\"margin_bottom\":").append(layout.marginBottom)
            append(",\"inset_left\":").append(layout.insetLeft).append(",\"inset_top\":").append(layout.insetTop)
            append(",\"inset_right\":").append(layout.insetRight).append(",\"inset_bottom\":").append(layout.insetBottom)
            append("},\"touch\":")
            if (touch == null) append("null")
            else append("{\"width\":").append(touch.first).append(",\"height\":").append(touch.second).append('}')
            append('}')
        }
        preamble += line
        if (enabled) {
            ensureOpen()
            flushPreamble()
        }
    }

    /** One sensor batch, exactly as the car sent it. */
    @Synchronized
    fun batch(batch: SensorBatch) {
        val m = meta ?: return
        if (!enabled) return
        val line = buildString(512) {
            append("{\"v\":").append(VERSION)
            append(",\"t\":").append(System.currentTimeMillis())
            append(",\"elapsed\":").append(SystemClock.elapsedRealtime())
            append(",\"type\":\"batch\"")
            append(",\"session\":").append(quote(m.id))
            append(",\"sensors\":[")
            var first = true
            for ((name, _) in presentSensors(batch)) {
                if (!first) append(',')
                first = false
                append(quote(name))
            }
            append("],\"batch_b64\":").append(quote(base64(batch.toByteArray())))
            append('}')
        }
        write(line)
    }

    @Synchronized
    fun sessionEnd(reason: String) {
        val m = meta
        if (m != null && writer != null && enabled) {
            write("{\"v\":$VERSION,\"t\":${System.currentTimeMillis()},\"type\":\"end\"," +
                "\"session\":${quote(m.id)},\"reason\":${quote(reason)}}")
        }
        closeWriter()
        preamble.clear()
        meta = null
    }

    /** The recording file, for saving/sharing. */
    fun file(context: Context): File = File(File(context.filesDir, "car-data"), FILE_NAME)

    fun size(context: Context): Long = file(context).length()

    @Synchronized
    fun clear(context: Context) {
        closeWriter()
        val dir = File(context.filesDir, "car-data")
        File(dir, FILE_NAME).delete()
        File(dir, PREVIOUS_NAME).delete()
        // The preamble stays: the next batch writes the capability sheet and video again, so the
        // new file is still self-describing.
    }

    // ------------------------------------------------------------------ writing

    private fun write(line: String) {
        val w = ensureOpen() ?: return
        flushPreambleTo(w)
        runCatching {
            w.write(line)
            w.newLine()
            w.flush()
        }.onFailure { Log.w(TAG, "write failed: ${it.message}") }
    }

    private fun ensureOpen(): BufferedWriter? {
        writer?.let { return it }
        val ctx = appContext ?: return null
        val dir = File(ctx.filesDir, "car-data").apply { mkdirs() }
        var f = File(dir, FILE_NAME)
        if (f.length() > MAX_BYTES) {
            // Keep one previous file, so a long-running install cannot fill the phone.
            val previous = File(dir, PREVIOUS_NAME)
            previous.delete()
            if (!f.renameTo(previous)) Log.w(TAG, "can't rotate $f")
            f = File(dir, FILE_NAME)
        }
        return runCatching { BufferedWriter(FileWriter(f, true)) }
            .onFailure { Log.w(TAG, "can't open $f: ${it.message}") }
            .getOrNull()
            ?.also { writer = it }
    }

    private fun flushPreamble() {
        val w = writer ?: return
        flushPreambleTo(w)
    }

    private fun flushPreambleTo(w: BufferedWriter) {
        if (preamble.isEmpty()) return
        runCatching {
            for (line in preamble) {
                w.write(line)
                w.newLine()
            }
            preamble.clear()
            w.flush()
        }.onFailure { Log.w(TAG, "preamble write failed: ${it.message}") }
    }

    private fun closeWriter() {
        runCatching {
            writer?.flush()
            writer?.close()
        }
        writer = null
    }

    // ------------------------------------------------------------------ helpers

    /** The sensor names in this batch, in SensorType order: readable at a glance without decoding. */
    private fun presentSensors(b: SensorBatch): List<Pair<String, Int>> = buildList {
        fun put(name: String, count: Int) { if (count > 0) add(name to count) }
        put("LOCATION", b.locationDataCount)
        put("COMPASS", b.compassDataCount)
        put("SPEED", b.speedDataCount)
        put("RPM", b.rpmDataCount)
        put("ODOMETER", b.odometerDataCount)
        put("FUEL", b.fuelDataCount)
        put("PARKING_BRAKE", b.parkingBrakeDataCount)
        put("GEAR", b.gearDataCount)
        put("OBDII_DIAGNOSTIC_CODE", b.diagnosticsDataCount)
        put("NIGHT_MODE", b.nightModeDataCount)
        put("ENVIRONMENT_DATA", b.environmentDataCount)
        put("HVAC_DATA", b.hvacDataCount)
        put("DRIVING_STATUS_DATA", b.drivingStatusDataCount)
        put("DEAD_RECKONING_DATA", b.deadReckoningDataCount)
        put("PASSENGER_DATA", b.passengerDataCount)
        put("DOOR_DATA", b.doorDataCount)
        put("LIGHT_DATA", b.lightDataCount)
        put("TIRE_PRESSURE_DATA", b.tirePressureDataCount)
        put("ACCELEROMETER_DATA", b.accelerometerDataCount)
        put("GYROSCOPE_DATA", b.gyroscopeDataCount)
        put("GPS_SATELLITE_DATA", b.gpsSatelliteDataCount)
        put("TOLL_CARD", b.tollCardDataCount)
    }

    private fun base64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append(String.format("\\u%04x", c.code))
                else -> sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
