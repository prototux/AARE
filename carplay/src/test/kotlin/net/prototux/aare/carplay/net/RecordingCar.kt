package net.prototux.aare.carplay.net

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive
import net.prototux.aare.carplay.session.SessionCar
import net.prototux.aare.carplay.sound.SoundPackets

/**
 * The made-up car as a program, to run next to the app on a phone: it takes one connection at the
 * given port for so many seconds, touches the screen and shows its camera on the way, and writes
 * down what it got: `screen.h264`, `sound-100.pcm` and `sound-101.pcm` (48 kHz, 16 bit, low byte
 * first) for the music and the spoken directions, and a line for each event.
 */
fun main(args: Array<String>) {
    val (port, seconds, folder) = args
    val out = File(folder).apply { mkdirs() }
    val began = System.nanoTime()
    fun say(line: String) = println("%7.3f %s".format((System.nanoTime() - began) / 1e9, line))
    val picture = FileOutputStream(File(out, "screen.h264"))
    val car = SessionCar()
    car.info = SessionCar.INFO + mapOf("name" to "Made-up car", "audioFormats" to listOf(
        mapOf("type" to 100, "audioType" to "media", "audioOutputFormats" to (1L shl 15)),
        mapOf("type" to 101, "audioType" to "default", "audioOutputFormats" to (1L shl 15))))
    var box: SealedBox? = null
    var frames = 0L
    var unread = 0
    val start = byteArrayOf(0, 0, 0, 1)

    val server = CarServer(car, port.toInt()) { head, body ->
        when (head[4].toInt()) {
            1 -> {
                // The two parameter sets, out of the record a decoder usually gets.
                val b = ByteBuffer.wrap(body); b.position(6)
                val first = ByteArray(b.short.toInt()).also(b::get); b.get()
                val second = ByteArray(b.short.toInt()).also(b::get)
                picture.write(start + first + start + second)
                val size = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
                say("configuration, ${size.getFloat(16).toInt()}x${size.getFloat(20).toInt()}")
            }
            0 -> {
                val key = box ?: SealedBox.of(derive(car.pairing.shared, "DataStream-Salt${car.streams[110]}", "DataStream-Output-Encryption-Key")).also { box = it }
                val units = key.open(SealedBox.nonce(frames++), body, head)
                if (units == null) unread++ else {
                    val b = ByteBuffer.wrap(units)
                    while (b.remaining() > 4) { val unit = ByteArray(b.int).also(b::get); picture.write(start + unit) }
                    if (frames == 1L) say("first picture")
                }
            }
        }
    }
    say("waiting at port ${server.port}")
    var told = 0
    fun tell() = synchronized(car) { while (told < car.asked.size) car.asked[told++].let { if (it != "POST /feedback") say("phone: $it") } }
    fun until(second: Double) { while ((System.nanoTime() - began) / 1e9 < second) { Thread.sleep(20); tell() } }
    while ("RECORD /" !in synchronized(car) { car.asked.toList() }) { until((System.nanoTime() - began) / 1e9 + 0.1); if ((System.nanoTime() - began) / 1e9 > 40) { say("nobody came"); return } }
    val at = (System.nanoTime() - began) / 1e9
    fun touch(down: Boolean, x: Int, y: Int) = server.act {
        asks("hidSendReport", beside = mapOf("uuid" to 1, "hidReport" to byteArrayOf(if (down) 1 else 0, x.toByte(), (x shr 8).toByte(), y.toByte(), (y shr 8).toByte())))
    }
    fun camera(on: Boolean) = server.act { asks("changeModes", mapOf("resources" to listOf(mapOf("resourceID" to 1, "transferType" to if (on) 3 else 4)))) }
    until(at + 6); say("touch in the middle"); touch(true, 640, 240); Thread.sleep(80); touch(false, 640, 240)
    until(at + 9); say("camera"); camera(true); val before = frames
    until(at + 12); say("camera off, ${frames - before} pictures meanwhile"); camera(false)
    until(at + 15); say("night"); server.act { asks("setNightMode", mapOf("nightMode" to true)) }
    until(at + seconds.toDouble()); tell()

    val sound = server.sound.toList()
    for ((stream, packets) in sound.groupBy { it.bytes[1].toInt() and 0x7F }) FileOutputStream(File(out, "sound-$stream.pcm")).use { to ->
        val key = car.streams[stream]?.let { SoundPackets.key(car.pairing.shared, it) }
        val gaps = packets.zipWithNext { a, b -> (b.at - a.at) / 1e6 }.sorted()
        say("sound $stream: ${packets.size} packets" + if (gaps.isEmpty()) "" else ", between two: median %.1f ms, 99 %% under %.1f ms, longest %.1f ms".format(gaps[gaps.size / 2], gaps[gaps.size * 99 / 100], gaps.last()))
        for (p in packets) key?.open(ByteArray(4) + p.bytes.copyOfRange(p.bytes.size - 8, p.bytes.size), p.bytes.copyOfRange(SoundPackets.HEAD, p.bytes.size - 8), p.bytes.copyOfRange(4, SoundPackets.HEAD))
            ?.let { pcm -> to.write(ByteArray(pcm.size) { pcm[it xor 1] }) } ?: unread++
    }
    say("pictures $frames, screen messages ${server.screen.size}, sound packets ${sound.size}, syncs ${server.syncs.size}, signs of life ${server.signs.size}, unreadable $unread")
    picture.close(); server.close()
    System.exit(0)
}
