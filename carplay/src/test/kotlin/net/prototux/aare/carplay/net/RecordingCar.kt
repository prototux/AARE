package net.prototux.aare.carplay.net

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin
import net.prototux.aare.carplay.accessory.FakeCar
import net.prototux.aare.carplay.accessory.Marker
import net.prototux.aare.carplay.accessory.Messages
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive
import net.prototux.aare.carplay.session.SessionCar
import net.prototux.aare.carplay.sound.SoundPackets

/**
 * The made-up car as a program, to run next to the app on a phone: it takes one connection at the
 * given port for so many seconds, touches the screen and shows its camera on the way, and writes
 * down what it got: `screen.h264`, `cluster.h264` (as a "motorcycle", the fourth word, `screen.h265`, and its description `screen.hvc1`), a `sound-….pcm` (16 bit, low byte first) or `.aac` for each use, and a line for
 * each event. Its microphone hears a tone of 660 Hz for as long as the phone listens.
 */
fun main(args: Array<String>) {
    val (port, seconds, folder) = args
    val out = File(folder).apply { mkdirs() }
    val began = System.nanoTime()
    fun say(line: String) = println("%7.3f %s".format((System.nanoTime() - began) / 1e9, line))
    val car = SessionCar()
    car.enables = listOf("viewAreas", "altScreen")
    car.info = SessionCar.INFO + mapOf("name" to "Made-up car", "manufacturer" to "Audi", "audioFormats" to listOf(
        mapOf("type" to 100, "audioType" to "media", "audioOutputFormats" to (1L shl 15)),
        mapOf("type" to 102, "audioType" to "media", "audioOutputFormats" to (1L shl 23)),
        mapOf("type" to 100, "audioType" to "speechRecognition", "audioOutputFormats" to (1L shl 6), "audioInputFormats" to (1L shl 6)),
        mapOf("type" to 101, "audioType" to "default", "audioOutputFormats" to (1L shl 15))))
    val motorcycle = args.getOrNull(3) == "motorcycle"
    if (motorcycle) {
        car.enables = emptyList()
        car.info = car.info + mapOf("name" to "Motorcycle", "manufacturer" to "Guangzhou Chuangrui", "sourceVersion" to "475.8.2",
            "displays" to listOf(mapOf("uuid" to "main", "widthPixels" to 800, "heightPixels" to 1280)),
            "displayPanels" to listOf(mapOf("widthPixels" to 800, "heightPixels" to 1280, "initialVideoStreams" to listOf(mapOf("uuid" to "main", "originYPixels" to 224)))))
    }
    var unread = 0

    /** Writes one screen's pictures down. */
    class Film(private val name: String, private val to: FileOutputStream, private val box: () -> SealedBox, private val say: (String) -> Unit, private val onUnread: () -> Unit) {
        var frames = 0L
        private val start = byteArrayOf(0, 0, 0, 1)
        private val key by lazy(box)

        fun take(head: ByteArray, body: ByteArray) {
            if (head[4].toInt() == 1 && motorcycle) {
                File(out, "$name.hvc1").writeBytes(body)
                // Past the picture's description and the decoder's, to its three sets.
                val b = ByteBuffer.wrap(body); b.position(86 + 8 + 23)
                repeat(3) { b.get(); b.short; to.write(start + ByteArray(b.short.toInt()).also(b::get)) }
                say("$name described, head ${(4..7).joinToString("") { "%02x".format(head[it]) }}")
            } else if (head[4].toInt() == 1) {
                // The two parameter sets, out of the record a decoder usually gets.
                val b = ByteBuffer.wrap(body); b.position(6)
                val first = ByteArray(b.short.toInt()).also(b::get); b.get()
                val second = ByteArray(b.short.toInt()).also(b::get)
                to.write(start + first + start + second)
                val size = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
                say("$name configuration, ${size.getFloat(16).toInt()}x${size.getFloat(20).toInt()}")
            } else if (head[4].toInt() == 0) {
                val units = key.open(SealedBox.nonce(frames++), body, head) ?: return onUnread()
                val b = ByteBuffer.wrap(units)
                while (b.remaining() > 4) { val unit = ByteArray(b.int).also(b::get); to.write(start + unit) }
                if (frames == 1L) say("first picture on the $name")
                if (head[5].toInt() != 0) say("a picture to start with, of kind ${units[4].toInt() shr 1 and 0x3F}")
            }
        }
    }
    fun film(name: String, type: Int) = Film(name, FileOutputStream(File(out, if (motorcycle) "$name.h265" else "$name.h264")),
        { SealedBox.of(derive(car.pairing.shared, "DataStream-Salt${car.streams[type]}", "DataStream-Output-Encryption-Key")) }, ::say) { unread++ }
    val screen = film("screen", 110)
    val cluster = film("cluster", 111)

    val server = CarServer(car, port.toInt(), onCluster = cluster::take, onScreen = screen::take)
    // As an Audi does: it goes on with the accessory link in the session once the phone is heard there.
    val radio = FakeCar({ car.asks("iAPSendMessage", mapOf("data" to it)) })
    car.onAccessory = { bytes -> if (bytes.contentEquals(Marker.BYTES)) radio.call() else radio.fromPhone(bytes) }
    var heard = 0
    fun hear() = synchronized(car) {
        while (heard < radio.heard.size) radio.heard[heard++].let { m ->
            val song = m.takeIf { it.id == Messages.SONG }?.run { ", \"${group(0)?.string(1)}\" by ${group(0)?.string(12)}, ${group(1)?.u8(0)?.let { if (it == 1) "plays" else "paused" }} in ${group(1)?.string(7)}" }
            say("accessory: $m${song.orEmpty()}")
        }
    }
    say("waiting at port ${server.port}")
    thread(isDaemon = true) {
        var at = 0
        while (true) {
            Thread.sleep(20)
            if (synchronized(car) { car.microphonePort } == null) { at = 0; continue }
            val pcm = ByteBuffer.allocate(960).order(ByteOrder.LITTLE_ENDIAN)
            repeat(480) { pcm.putShort((8000 * sin(2 * PI * 660 * at++ / 24_000)).toInt().toShort()) }
            runCatching { server.speak(pcm.array()) }
        }
    }
    var told = 0
    fun tell() = synchronized(car) { while (told < car.asked.size) car.asked[told++].let { if (it != "POST /feedback" && it != "iAPSendMessage") say("phone: $it") } }
    fun until(second: Double) { while ((System.nanoTime() - began) / 1e9 < second) { Thread.sleep(20); tell(); hear() } }
    while ("RECORD /" !in synchronized(car) { car.asked.toList() }) { until((System.nanoTime() - began) / 1e9 + 0.1); if ((System.nanoTime() - began) / 1e9 > 40) { say("nobody came"); return } }
    val at = (System.nanoTime() - began) / 1e9
    fun touch(down: Boolean, x: Int, y: Int) = server.act {
        asks("hidSendReport", beside = mapOf("uuid" to 1, "hidReport" to byteArrayOf(if (down) 1 else 0, x.toByte(), (x shr 8).toByte(), y.toByte(), (y shr 8).toByte())))
    }
    fun camera(on: Boolean) = server.act { asks("changeModes", mapOf("resources" to listOf(mapOf("resourceID" to 1, "transferType" to if (on) 3 else 4)))) }
    until(at + 3); say("asks for the song and the route")
    server.act {
        radio.say(Messages.ASK_SONG) { group(0) { listOf(0, 1, 4, 6, 12).forEach(::flag) }; group(1) { listOf(0, 1, 7).forEach(::flag) } }
        radio.say(Messages.ASK_ROUTE) { u16(0, 1) }
    }
    until(at + 6); say("touch in the middle"); touch(true, 640, 240); Thread.sleep(80); touch(false, 640, 240)
    until(at + 9); say("camera"); camera(true); val before = screen.frames
    until(at + 12); say("camera off, ${screen.frames - before} pictures meanwhile"); camera(false)
    until(at + 13); say("shows the cluster, which got ${cluster.frames} pictures so far"); server.act { asks("showUI", mapOf("uuid" to "small", "url" to "maps:/car/instrumentcluster")) }
    until(at + 15); say("night"); server.act { asks("setNightMode", mapOf("nightMode" to true)) }
    until(at + seconds.toDouble()); tell()

    val sound = server.sound.toList()
    val keys = car.everyStream.filterValues { it != "screen" }.mapValues { SoundPackets.key(car.pairing.shared, it.key) }
    fun open(p: ByteArray, key: SealedBox) =
        key.open(ByteArray(4) + p.copyOfRange(p.size - 8, p.size), p.copyOfRange(SoundPackets.HEAD, p.size - 8), p.copyOfRange(4, SoundPackets.HEAD))
    // Each packet belongs to the stream whose key opens it; the last one's is the likeliest.
    var last = keys.keys.firstOrNull() ?: 0L
    val read = sound.groupBy({ p -> (listOf(last) + keys.keys).firstOrNull { n -> keys[n]?.let { open(p.bytes, it) } != null }?.also { last = it } }, { it })
    unread += read[null].orEmpty().size
    for ((stream, use) in car.everyStream) {
        val packets = read[stream] ?: continue
        val gaps = packets.zipWithNext { a, b -> (b.at - a.at) / 1e6 }.sorted()
        say("$use: ${packets.size} packets from ${"%.1f".format((packets.first().at - began) / 1e9)} to ${"%.1f s".format((packets.last().at - began) / 1e9)}" +
            if (gaps.isEmpty()) "" else ", between two: median %.1f ms, longest %.1f ms".format(gaps[gaps.size / 2], gaps.last()))
        val type = packets.first().bytes[1].toInt() and 0x7F
        FileOutputStream(File(out, "sound-$type-$use.${if (type == 102) "aac" else "pcm"}"), true).use { to ->
            for (p in packets) open(p.bytes, keys.getValue(stream))!!.let { b -> if (type == 102) to.write(aacHead(b.size) + b) else to.write(ByteArray(b.size) { b[it xor 1] }) }
        }
    }
    say("pictures ${screen.frames}, on the cluster ${cluster.frames}, screen messages ${server.screen.size}, sound packets ${sound.size}, syncs ${server.syncs.size}, signs of life ${server.signs.size}, unreadable $unread")
    server.close()
    System.exit(0)
}

/** What players want in front of a frame of [size] bytes: AAC-LC, 48 kHz, stereo. */
private fun aacHead(size: Int): ByteArray = (size + 7).let { n ->
    byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x4C, (0x80 or (n shr 11)).toByte(), (n shr 3).toByte(), (n and 7 shl 5 or 0x1F).toByte(), 0xFC.toByte())
}
