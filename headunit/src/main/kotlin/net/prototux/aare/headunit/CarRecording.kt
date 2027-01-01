package net.prototux.aare.headunit

import aap_protobuf.service.inputsource.message.InputReportOuterClass.InputReport
import java.io.EOFException
import java.io.File
import java.util.zip.GZIPInputStream

/** Reads what AARE recorded of a real car ("Record the car's data"), to play it back. */
internal object CarRecording {
    private val INPUT = Regex("""^(\d\d):(\d\d):(\d\d)\.(\d{3}) rx input\S* INPUT_REPORT .* bytes: ([0-9a-f]+)$""")

    /** The touches between [from] and [to] (HH:MM:SS): when each came, in milliseconds of the day, and the report. */
    fun touches(file: File, from: String, to: String): List<Pair<Long, InputReport>> = lines(file).mapNotNull { line ->
        val m = INPUT.find(line) ?: return@mapNotNull null
        if (line.take(8) < from || line.take(8) > to) return@mapNotNull null
        val (h, min, s, ms, hex) = m.destructured
        val report = InputReport.parseFrom(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        if (report.hasTouchEvent()) ((h.toLong() * 60 + min.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong() to report else null
    }

    /** One that is still being written, or whose car went away, has no proper end. */
    private fun lines(file: File) = buildList {
        GZIPInputStream(file.inputStream()).bufferedReader().use { r ->
            try { while (true) add(r.readLine() ?: break) } catch (_: EOFException) {}
        }
    }
}
