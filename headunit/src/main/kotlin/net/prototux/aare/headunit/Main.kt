package net.prototux.aare.headunit

import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.media.shared.message.AudioConfigurationOuterClass.AudioConfiguration
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import aap_protobuf.service.media.video.message.VideoFocusModeOuterClass.VideoFocusMode
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.SocketTransport
import net.prototux.aare.aap.cert.SelfSignedCertificate
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridLayout
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.JSlider
import javax.swing.JToggleButton
import javax.swing.SwingUtilities
import javax.swing.UIManager
import kotlin.concurrent.thread
import kotlin.system.exitProcess

private const val USAGE = """AARE desktop head unit: a car screen on your desktop for a phone running AARE.

  aare-headunit [options]

  --host H --port P      phone to connect to (default 127.0.0.1:5277; use `adb forward tcp:5277 localabstract:aare_hu`)
  --adb-target T         what the adb forward points at on the phone (default localabstract:aare_hu; use tcp:5277
                         for the official Android Auto app's head unit server)
  --res WxH              800x480, 1280x720 (default), 1920x1080
  --portrait             portrait screen, like a tall center display: offers VIDEO_720x1280 (default), or
                         VIDEO_1080x1920 with --res 1080x1920 (a landscape --res is turned upright), in a tall window
  --dpi N                screen density sent to the phone (default 160, or 240 at 1080p and 1080x1920)
  --margins WxH          pixels of the video the car doesn't show, split between both sides (default 0x0)
  --touch-panel WxH      the touch panel size to declare (default: the --res size); touches are still sent
                         in pixels of the visible picture, as Ford does
  --car ford-15.5        a real car's screen, any option above still wins: Ford's 15.5" portrait SYNC 4A
                         (Mustang Mach-E, and presumably F-150 Lightning Lariat/Platinum/Flash), from a Mach-E:
                         1920x1080 video of which 1042x1080 shows, 185 dpi, 1200x1244 touch panel
  --fps60                ask for 60 fps
  --rhd                  right-hand drive
  --cluster              also offer an 800x480 instrument-cluster display (shown in a second window)
  --electric             an electric car: a battery that warms while a fast charger is the route's next stop, and
                         the few sensors of an F-150 Lightning (--car ford-15.5 is one)
  --no-touch             present as a rotary/D-pad-only unit with no touchscreen (like a Mazda commander)
  --route NAME|FILE      simulated drive (default paris-marseille); "none" to disable
  --speed KMH            cruising speed on open road (default 130)
  --time-scale X         drive X times faster than real time (default 1)
  --serial S             adb serial of an emulator, to move its GPS along the route too
  --hu-cert PEM --hu-key PEM   head-unit certificate chain + PKCS#8 key to present (default: one made on first run, kept in ~/.config/aare/headunit)
  --no-sound             don't play the phone's sound here (the log still says how much a driver would hear)
  --headless DIR         no window: save a PNG of the screen to DIR every few seconds (for tests)
  --script "EV@S ..."    scripted input, seconds after connecting ("-": from standard input, an EV per line, at once):
                         tap:X,Y  swipe:X1,Y1,X2,Y2  drag:X1,Y1,X2,Y2,MS
                         replay:FILE,FROM,TO (the touches in a car's own recording, car-*.txt.gz, between those times)
                         pinch:X,Y,FROM,TO (two fingers, FROM pixels apart to TO)
                         key:CODE  rotate:N
                         dpad:up|down|left|right|center  reverse:SECS  night  day  park  drive
                         film:SECS (headless: every frame as film-MS.jpg, by the script's clock, and when each came and its bytes in film.csv)
                         test events: bye  longkey:CODE  plaintext  unknown-channel  unknown-control
                         navfocus  open-ch0  garbage:CH  badctl:CH (CH a channel number or "sensors")
                         phoneinput  uiconfig  audiofocus:gain|loss|loss-transient|loss-transient-can-duck
                         videofocus:native|projected  ackoff  ackon (audio acks)

Testing a phone app (all off by default; channels: 1 video, 2 media, 3 guidance, 4 system, 5 mic,
6 input, 7 sensors, 8 nav, 9 playback, 10 bluetooth, 11 cluster, 12 AAC sink, 13 unknown service,
14 wifi projection, 15 phone status):
  --name S               display name (default "AARE desktop head unit")
  --make S --model S --year S   the car (default AARE, Desktop, 2026)
  --hu-make S --hu-model S --hu-sw S   the head unit (default AARE, desktop head unit, 1.0)
  --vehicle-id S         also send a vehicle id
  --car-bt-address MAC   the Bluetooth service's car address (default SKIP_THIS_BLUETOOTH); then pairing
                         requests are answered: success, already paired
  --fault F[,F...]       close-after-version: hang up after the version response
                         close-mid-tls: hang up on the phone's first TLS handshake message
                         auth-fail[:STATUS]: AUTH_COMPLETE with STATUS (default -3, authentication failure)
  --refuse-channel N[,N...]   answer the channel open request with STATUS_INVALID_SERVICE
  --ignore-channel N[,N...]   never answer the channel open request
  --no-audio-ack         never ack audio data
  --video-ack-delay MS   ack video data MS milliseconds late
  --slow-restart MS      take music at a sixth of its speed when it starts again within MS milliseconds of
                         its end, as a Ford SYNC 4 does (3000 is a good value)
  --mic FILE             a sound file (WAV) as the car's microphone, instead of this computer's own
  --mic-status N         answer microphone requests with status N (default 0)
  --no-audio-focus       never answer audio focus requests
  --no-video-focus       never answer video focus requests, nor give focus at setup
  --unrestricted         say "no driving restrictions" even while driving
  --ping-ms N            the head unit's own ping interval (default 1000)
  --aac-sink             also list an AAC media sink (listed only: its setup is never answered)
  --energy-model FILE    an electric car's own energy model (a VehicleEnergyModelData message), sent as it is
  --battery-after SECS   an electric car that learns its battery's level only after SECS, as a Ford F-150 Lightning
                         does: a nearly full battery at first, then 0% and no level, until it knows; and no temperature
  --record FILE          add every message of the phone but sound, picture and pings to FILE, in hex
  --unknown-service      also list a generic notification service
  --video-codec C        h264 (default), h265 or vp9: the only codec the video sink offers (the offer
                         only: the window still decodes H.264 only)
  --wifi-projection SSID,BSSID   also list a Wi-Fi projection service with that BSSID; for phones that ask
                         for credentials, answer with the SSID and a fixed fake password

Keys: Esc/Backspace back · H home · V voice · arrows/wheel rotary · numpad 8/4/6/2 + 5 D-pad
      Enter select · K play/pause · , . prev/next
      N night/day · P parked/driving · Space pause the drive"""

fun main(args: Array<String>) {
    if ("--help" in args || "-h" in args) { println(USAGE); return }
    val opts = try {
        CarPresets.apply(parseArgs(args))
    } catch (e: IllegalArgumentException) {
        System.err.println(e.message)
        exitProcess(2)
    }
    if (opts.containsKey("hu-cert") != opts.containsKey("hu-key")) {
        System.err.println("--hu-cert and --hu-key go together")
        exitProcess(2)
    }
    // Finite too: NaN passes a `<= 0` test, and Infinity would make the speed slider unbounded.
    if (opts["speed"]?.let { s -> s.toDoubleOrNull()?.let { it.isFinite() && it > 0 } != true } == true) {
        System.err.println("--speed needs a positive number of km/h")
        exitProcess(2)
    }
    if (opts.containsKey("gps-only")) return gpsOnly(opts)
    val sim = try {
        Sim.parse(opts)
    } catch (e: IllegalArgumentException) {
        System.err.println(e.message)
        exitProcess(2)
    }
    if (sim != Sim()) println("test options: $sim")
    if (!VideoDecoder.available()) {
        System.err.println("ffmpeg not found: install it (it decodes the car screen).")
        return
    }
    if (opts.containsKey("headless")) System.setProperty("java.awt.headless", "true")
    else runCatching { UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()) }
    SwingUtilities.invokeLater { DesktopHeadUnit(opts, sim).show() }
}

/**
 * No window: only moves an emulator's GPS along the route (used with Google's DHU, where the
 * official app reads the phone's location).
 */
private fun gpsOnly(opts: Map<String, String>) {
    val route = RouteDrive.load(opts["route"] ?: "paris-marseille")
    val gps = EmulatorGps(opts["serial"])
    if (!gps.enabled) { System.err.println("--gps-only needs --serial emulator-NNNN"); return }
    val cruise = (opts["speed"]?.toDouble() ?: 130.0) / 3.6
    val scale = opts["time-scale"]?.toDouble() ?: 1.0
    var travelled = 0.0
    while (travelled < route.totalMeters) {
        val speed = route.speedAt(travelled, cruise)
        val fix = route.at(travelled, speed * scale)
        gps.fix(fix)
        print("\r%.0f / %.0f km   ".format(fix.travelledMeters / 1000, fix.totalMeters / 1000))
        Thread.sleep(1000)
        travelled += speed * scale
    }
    println("\narrived in Marseille")
}

private fun parseArgs(args: Array<String>): Map<String, String> {
    val m = HashMap<String, String>()
    var i = 0
    while (i < args.size) {
        val a = args[i]
        if (a.startsWith("--")) {
            val next = args.getOrNull(i + 1)
            if (next != null && !next.startsWith("--")) { m[a.removePrefix("--")] = next; i += 2 } else { m[a.removePrefix("--")] = "true"; i++ }
        } else i++
    }
    return m
}

/**
 * The DER of the first PKCS#8 key in [pem]. Only the lines between its BEGIN and END markers count,
 * so a bundle with the certificate in it, or openssl's "Bag Attributes" headers, still works.
 */
internal fun pkcs8KeyDer(pem: String): ByteArray {
    val body = pem.lineSequence().map { it.trim() }
        .dropWhile { it != "-----BEGIN PRIVATE KEY-----" }.drop(1)
        .takeWhile { it != "-----END PRIVATE KEY-----" }.joinToString("")
    require(body.isNotEmpty()) { "no PKCS#8 key (-----BEGIN PRIVATE KEY-----) found" }
    return Base64.getMimeDecoder().decode(body)
}

/** The window, the connection loop and the simulated drive. */
private class DesktopHeadUnit(val opts: Map<String, String>, sim: Sim) {
    val portrait = opts.containsKey("portrait")
    val res = (opts["res"] ?: if (portrait) "720x1280" else "1280x720").split("x").map { it.toInt() }
        .let { if (portrait && it[0] > it[1]) it.reversed() else it }
    val margins = opts["margins"]?.let(CarPresets::size) ?: (0 to 0)
    /** What the car shows: the video frame without its margins. */
    val width = res[0] - margins.first
    val height = res[1] - margins.second
    val config = HeadUnit.Options(
        width = res[0], height = res[1],
        dpi = opts["dpi"]?.toInt() ?: if (minOf(res[0], res[1]) >= 1080) 240 else 160,
        widthMargin = margins.first, heightMargin = margins.second,
        touchPanel = opts["touch-panel"]?.let(CarPresets::size),
        fps60 = opts.containsKey("fps60"),
        rightHandDrive = opts.containsKey("rhd"),
        cluster = opts.containsKey("cluster"),
        noTouch = opts.containsKey("no-touch"),
        electric = opts.containsKey("electric"),
        name = opts["name"] ?: HeadUnit.Options().name,
        sim = sim,
    )
    val identity: PhoneIdentity = loadIdentity()
    val route: RouteDrive? = opts["route"].let { r -> if (r == "none") null else runCatching { RouteDrive.load(r ?: "paris-marseille") }.getOrNull() }
    val gps = EmulatorGps(opts["serial"])

    val frame by lazy { JFrame("AARE head unit") }
    val clusterFrame by lazy { JFrame("AARE head unit: instrument cluster") }
    val screen by lazy { ScreenPanel() }
    val status = label("Waiting for the phone…", 15f, bold = true)
    val phone = label("", 13f)
    val nav = label("—", 14f)
    val playing = label("—", 13f)
    val phoneState = label("—", 13f)
    val drivePos = label("", 12f)
    val progress = JProgressBar(0, 1000)
    val audio = AudioOutputs()
    @Volatile var hu: HeadUnit? = null
    @Volatile var decoder: VideoDecoder? = null
    /** The last SPS/PPS from the phone, replayed to each new decoder. */
    @Volatile var codecConfig: ByteArray? = null
    /** The size the phone encodes at (a standard size, not necessarily the window's). */
    @Volatile var videoSize = res[0] to res[1]

    /** The instrument cluster's picture (--cluster): its own window and decoder. */
    @Volatile var clusterDecoder: VideoDecoder? = null
    @Volatile var clusterConfig: ByteArray? = null
    val clusterPanel by lazy { ClusterPanel() }

    class ClusterPanel : JPanel() {
        @Volatile var image: java.awt.image.BufferedImage? = null

        init {
            background = Color.BLACK
            preferredSize = Dimension(800, 480)
        }

        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            image?.let { g.drawImage(it, 0, 0, width, height, null) }
        }
    }

    fun startClusterDecoder() {
        clusterDecoder?.close()
        clusterDecoder = VideoDecoder(800, 480) { img ->
            clusterPanel.image = img; clusterPanel.repaint()
            headlessDir?.let { dir -> if (clusterDecoder?.frames?.rem(90) == 1) javax.imageio.ImageIO.write(img, "png", File(dir, "cluster-latest.png")) }
        }.also { d -> clusterConfig?.let { d.feed(it, 0, it.size) } }
    }

    /** A fresh ffmpeg, primed with the stream's SPS/PPS so it can decode from the next frame. */
    fun startDecoder(width: Int, height: Int) {
        videoSize = width to height
        decoder?.close()
        decoder = VideoDecoder(width, height) { full ->
            val img = visible(full)
            screen.image = img; screen.repaint(); snapshot(img)
        }
            .also { d -> codecConfig?.let { d.feed(it, 0, it.size) } }
    }

    /** The part of a frame the car shows: without the margins, which are split between both sides. */
    private fun visible(full: BufferedImage): BufferedImage =
        if (margins == 0 to 0) full else full.getSubimage(margins.first / 2, margins.second / 2, this.width, this.height)

    var mic: Microphone? = null

    // drive state
    var travelled = 0.0
    var cruiseKmh = opts["speed"]?.toDouble() ?: 130.0
    var timeScale = opts["time-scale"]?.toDouble() ?: 1.0
    var paused = false
    var night = false
    var driving = true

    val headlessDir: File? = opts["headless"]?.let { File(it).apply { mkdirs() } }
    var lastSnapshot = 0L
    var snapshots = 0

    fun show() {
        if (headlessDir != null) {
            println("headless: snapshots in $headlessDir")
            // Not a daemon: with no window, nothing else keeps the JVM running.
            thread(name = "connect") { connectLoop() }
            startDrive()
            return
        }
        frame.defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
        frame.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) { hu?.byeBye(); Thread.sleep(300); System.exit(0) }
        })
        frame.contentPane.background = BG
        frame.layout = BorderLayout()
        frame.add(screen, BorderLayout.CENTER)
        frame.add(sidePanel(), BorderLayout.EAST)
        screen.preferredSize = if (height > width) {
            // portrait: fit a laptop screen's height
            Dimension(height.coerceAtMost(960) * width / height, height.coerceAtMost(960))
        } else Dimension(width.coerceAtMost(1280), (width.coerceAtMost(1280) * height / width))
        frame.pack()
        frame.setLocationRelativeTo(null)
        frame.isVisible = true
        installKeys()
        thread(isDaemon = true, name = "connect") { connectLoop() }
        startDrive()
    }

    // ------------------------------------------------------------------ connection

    /** `adb forward tcp:[port] <--adb-target>` (default localabstract:aare_hu) to the phone (quietly: the phone may not be there yet). */
    private fun adbForward(port: Int) {
        val cmd = listOfNotNull("adb", opts["serial"]?.let { "-s" }, opts["serial"], "forward", "tcp:$port", opts["adb-target"] ?: "localabstract:aare_hu")
        runCatching {
            val p = ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
        }
    }

    fun connectLoop() {
        val host = opts["host"] ?: "127.0.0.1"
        val port = opts["port"]?.toInt() ?: 5277
        while (true) {
            // adb drops its port forward when the phone is unplugged: set it up again before each try.
            if (opts["host"] == null) adbForward(port)
            val socket = runCatching { Socket().apply { connect(InetSocketAddress(host, port), 3000) } }.getOrNull()
            if (socket == null) {
                ui { status.text = "Waiting for the phone on $host:$port…" }
                Thread.sleep(2000)
                continue
            }
            val done = java.util.concurrent.CountDownLatch(1)
            val unit = HeadUnit(SocketTransport(socket), identity, config, object : HeadUnit.Listener {
                override fun status(text: String) {
                    println("status: $text")
                    ui { status.text = text; phone.text = hu?.phoneName ?: "" }
                }
                override fun videoStarted(width: Int, height: Int) {
                    println("video started ${width}x$height")
                    startDecoder(width, height)
                }
                override fun clusterStarted(width: Int, height: Int) {
                    println("cluster video started ${width}x$height")
                    startClusterDecoder()
                    if (headlessDir == null) ui {
                        if (clusterFrame.contentPane.componentCount == 0) { clusterFrame.add(clusterPanel); clusterFrame.pack() }
                        clusterFrame.isVisible = true
                    }
                }
                override fun clusterVideo(data: ByteArray, offset: Int, length: Int, config: Boolean) {
                    if (config) clusterConfig = data.copyOfRange(offset, offset + length)
                    val d = clusterDecoder
                    if (d == null || !d.alive) startClusterDecoder()
                    runCatching { clusterDecoder?.feed(data, offset, length) }
                }
                override fun videoCodecConfig(data: ByteArray, offset: Int, length: Int) {
                    codecConfig = data.copyOfRange(offset, offset + length)
                    video(data, offset, length)
                }
                override fun video(data: ByteArray, offset: Int, length: Int) {
                    rate.frame(length)?.let(::println)
                    val now = System.currentTimeMillis()
                    // A key frame may come with its SPS (7) before it.
                    if (now < filmUntil) headlessDir?.let { File(it, "film.csv").appendText("${now - scriptFrom},$length,${if (data[offset + 4].toInt() and 31 in 5..8) "key" else ""}\n") }
                    val d = decoder
                    if (d == null || !d.alive) {
                        if (d != null) println("video decoder (ffmpeg) exited after ${d.frames} frames, restarting it")
                        startDecoder(videoSize.first, videoSize.second)
                    }
                    // Never let a decoder problem take the connection down.
                    runCatching { decoder?.feed(data, offset, length) }.onFailure { println("video: ${it.message}") }
                }
                override fun audioStart(stream: AudioStreamType, config: AudioConfiguration) { if (!opts.containsKey("no-sound")) audio.start(stream, config) }
                override fun audio(stream: AudioStreamType, data: ByteArray, offset: Int, length: Int) = audio.write(stream, data, offset, length)
                override fun audioStop(stream: AudioStreamType) = audio.stop(stream)
                override fun micOpened() {
                    mic = Microphone(opts["mic"]?.let(::File)) { b, n -> hu?.micData(b, n) }.also { it.open() }
                    ui { status.text = "🎤 Listening (${if ("mic" in opts) "the sound file" else "your microphone"} is the car's)" }
                }
                override fun micClosed() { mic?.close(); mic = null; ui { status.text = "Connected to ${hu?.phoneName}" } }
                override fun navigation(text: String) = ui { nav.text = html(text) }
                override fun nowPlaying(text: String) = ui { playing.text = html(text) }
                override fun phone(text: String) { println("phone: $text"); ui { phoneState.text = html(text) } }
                override fun closed(reason: String) {
                    println("closed: $reason")
                    ui { status.text = "Disconnected: $reason"; screen.image = null; screen.repaint() }
                    decoder?.close(); decoder = null; codecConfig = null
                    clusterDecoder?.close(); clusterDecoder = null; clusterConfig = null
                    audio.close(); mic?.close()
                    done.countDown()
                }
            })
            hu = unit
            scheduleScript(unit)
            unit.setNight(night)
            unit.setDriving(driving)
            unit.start()
            done.await()
            hu = null
            Thread.sleep(2000)
        }
    }

    private val rate = VideoRate()
    @Volatile private var scriptFrom = 0L
    @Volatile private var filmUntil = 0L

    /** Headless mode: keep a PNG of the screen every 3 s (and the latest one as latest.png). */
    fun snapshot(img: BufferedImage) {
        val dir = headlessDir ?: return
        val now = System.currentTimeMillis()
        if (now < filmUntil) javax.imageio.ImageIO.write(img, "jpg", File(dir, "film-%06d.jpg".format(now - scriptFrom)))
        if (now - lastSnapshot < 3000) return
        lastSnapshot = now
        val name = "screen-%03d.png".format(snapshots++)
        javax.imageio.ImageIO.write(img, "png", File(dir, name))
        javax.imageio.ImageIO.write(img, "png", File(dir, "latest.png"))
        println("snapshot $name  status=${status.text}  nav=${nav.text}  playing=${playing.text}")
    }

    /** --script "tap:640,360@10 key:4@15": input relative to the connection; "-" takes it from the keyboard, a line per event, at once. */
    fun scheduleScript(unit: HeadUnit) {
        val script = opts["script"] ?: return
        scriptFrom = System.currentTimeMillis()
        if (script == "-") {
            typed
            return
        }
        for (ev in script.split(' ').filter { it.contains('@') }) {
            val (what, at) = ev.split('@')
            thread(isDaemon = true) {
                Thread.sleep((at.toDouble() * 1000).toLong())
                if (hu === unit) runEvent(unit, what)
            }
        }
    }

    /** Reads the events of "--script -", one reader for all connections. */
    private val typed: Thread by lazy {
        thread(isDaemon = true) {
            generateSequence(::readlnOrNull).map { it.trim() }.filter { it.isNotEmpty() }.forEach { what ->
                val unit = hu ?: return@forEach println("script: no phone connected, $what is dropped")
                runCatching { runEvent(unit, what) }.onFailure { println("script: bad $what") }
            }
        }
    }

    private fun runEvent(unit: HeadUnit, what: String) {
        println("script: $what")
        when {
            what.startsWith("tap:") -> what.removePrefix("tap:").split(',').let { (x, y) ->
                unit.touch(PointerAction.ACTION_DOWN, x.toInt(), y.toInt()); Thread.sleep(60)
                unit.touch(PointerAction.ACTION_UP, x.toInt(), y.toInt())
            }
            // hold:x,y,ms: a finger that stays so long
            what.startsWith("hold:") -> what.removePrefix("hold:").split(',').map { it.toInt() }.let { (x, y, ms) ->
                unit.touch(PointerAction.ACTION_DOWN, x, y); Thread.sleep(ms.toLong())
                unit.touch(PointerAction.ACTION_UP, x, y)
            }
            // swipe:x1,y1,x2,y2: a finger over 300 ms
            what.startsWith("swipe:") -> what.removePrefix("swipe:").split(',').map { it.toInt() }.let { (x1, y1, x2, y2) ->
                unit.touch(PointerAction.ACTION_DOWN, x1, y1)
                for (i in 1..15) { Thread.sleep(20); unit.touch(PointerAction.ACTION_MOVED, x1 + (x2 - x1) * i / 15, y1 + (y2 - y1) * i / 15) }
                unit.touch(PointerAction.ACTION_UP, x2, y2)
            }
            // drag:x1,y1,x2,y2,ms: a finger that takes so long, reported as often as an F-150 Lightning does, every 7 ms
            what.startsWith("drag:") -> what.removePrefix("drag:").split(',').map { it.toInt() }.let { (x1, y1, x2, y2, ms) ->
                unit.touch(PointerAction.ACTION_DOWN, x1, y1)
                val from = System.nanoTime()
                val n = (ms / 7).coerceAtLeast(1)
                for (i in 1..n) {
                    java.util.concurrent.locks.LockSupport.parkNanos(from + i * 7_000_000L - System.nanoTime())
                    unit.touch(PointerAction.ACTION_MOVED, x1 + (x2 - x1) * i / n, y1 + (y2 - y1) * i / n)
                }
                unit.touch(PointerAction.ACTION_UP, x2, y2)
            }
            // replay:file,from,to: the touches of a car's own recording (car-*.txt.gz), as they came between those times (HH:MM:SS)
            what.startsWith("replay:") -> what.removePrefix("replay:").split(',').let { (file, from, to) ->
                val touches = CarRecording.touches(File(file), from, to)
                val start = System.nanoTime()
                for ((ms, report) in touches) {
                    java.util.concurrent.locks.LockSupport.parkNanos(start + (ms - touches.first().first) * 1_000_000 - System.nanoTime())
                    unit.touch(report.touchEvent)
                }
            }
            // pinch:x,y,from,to: two fingers side by side around a point, that far apart at first and at last, over 500 ms
            what.startsWith("pinch:") -> what.removePrefix("pinch:").split(',').map { it.toInt() }.let { (x, y, from, to) ->
                fun apart(d: Int) = listOf(x - d / 2 to y, x + d / 2 to y)
                unit.touch(PointerAction.ACTION_DOWN, 0, apart(from).take(1))
                unit.touch(PointerAction.ACTION_POINTER_DOWN, 1, apart(from))
                for (i in 1..25) { Thread.sleep(20); unit.touch(PointerAction.ACTION_MOVED, 0, apart(from + (to - from) * i / 25)) }
                unit.touch(PointerAction.ACTION_POINTER_UP, 1, apart(to))
                unit.touch(PointerAction.ACTION_UP, 0, apart(to).take(1))
            }
            what.startsWith("key:") -> unit.pressKey(what.removePrefix("key:").toInt())
            what.startsWith("rotate:") -> unit.rotate(what.removePrefix("rotate:").toInt())
            what.startsWith("dpad:") -> unit.pressKey(when (what.removePrefix("dpad:")) {
                "up" -> 19; "down" -> 20; "left" -> 21; "right" -> 22; "center", "centre", "ok" -> 23
                else -> return
            })
            what.startsWith("film:") -> filmUntil = System.currentTimeMillis() + (what.removePrefix("film:").toDouble() * 1000).toLong()
            what == "night" -> unit.setNight(true).also { night = true }
            what == "day" -> unit.setNight(false).also { night = false }
            what == "park" -> unit.setDriving(false).also { driving = false }
            what == "drive" -> unit.setDriving(true).also { driving = true }
            what.startsWith("reverse:") -> unit.reverse(what.removePrefix("reverse:").toDouble())
            what == "bye" -> unit.byeBye()
            what.startsWith("longkey:") -> what.removePrefix("longkey:").toIntOrNull()?.let {
                unit.key(it, true, longPress = true); unit.key(it, false, longPress = true)
            } ?: println("script: bad key in $what")
            what == "plaintext" -> unit.plaintextFrame()
            what == "unknown-channel" -> unit.unknownChannelFrame()
            what == "unknown-control" -> unit.unknownControl()
            what == "navfocus" -> unit.navFocus()
            what == "open-ch0" -> unit.openResponseOnControl()
            what.startsWith("garbage:") -> unit.channelId(what.removePrefix("garbage:"))?.let(unit::garbage) ?: println("script: bad channel in $what")
            what.startsWith("badctl:") -> unit.channelId(what.removePrefix("badctl:"))?.let(unit::badControl) ?: println("script: bad channel in $what")
            what == "phoneinput" -> unit.phoneInput()
            what == "uiconfig" -> unit.uiConfig()
            what.startsWith("audiofocus:") -> Sim.AUDIO_FOCUS_STATES[what.removePrefix("audiofocus:")]?.let(unit::audioFocus)
                ?: println("script: bad focus state in $what")
            what.startsWith("videofocus:") -> when (what.removePrefix("videofocus:")) {
                "native" -> unit.videoFocus(VideoFocusMode.VIDEO_FOCUS_NATIVE)
                "projected" -> unit.videoFocus(VideoFocusMode.VIDEO_FOCUS_PROJECTED)
                else -> println("script: bad focus in $what")
            }
            what == "ackoff" -> unit.noAudioAck = true
            what == "ackon" -> unit.noAudioAck = false
        }
    }

    fun loadIdentity(): PhoneIdentity {
        val certPath = opts["hu-cert"]
        val keyPath = opts["hu-key"]
        if (certPath != null && keyPath != null) {
            // the user's own certificate: a bad one is an error, not something to replace quietly
            return try {
                readIdentity(File(certPath), File(keyPath))
            } catch (e: Exception) {
                val text = runCatching { File(keyPath).readText() }.getOrDefault("")
                val hint = when {
                    "BEGIN RSA PRIVATE KEY" in text -> " (PKCS#1 key: convert it with `openssl pkcs8 -topk8 -nocrypt`)"
                    "BEGIN EC PRIVATE KEY" in text -> " (an EC key: the head unit needs an RSA key)"
                    else -> ""
                }
                System.err.println("can't use --hu-cert $certPath / --hu-key $keyPath: ${e.message}$hint")
                exitProcess(1)
            }
        }
        // no certificate given: keep one per user, so the phone's Trust sticks across runs
        val dir = File(configHome(), "aare/headunit")
        val certFile = File(dir, "cert.pem")
        val keyFile = File(dir, "key.pem")
        if (certFile.isFile && keyFile.isFile) {
            try {
                val saved = readIdentity(certFile, keyFile)
                // a crash between saving the two files can leave a certificate and a key that don't belong together
                check((saved.certificate.publicKey as java.security.interfaces.RSAPublicKey).modulus == (saved.privateKey as java.security.interfaces.RSAPrivateCrtKey).modulus) { "the key doesn't match the certificate" }
                return saved.also { println("head unit certificate: ${certFile.path}") }
            } catch (e: Exception) {
                System.err.println("can't use ${certFile.path} / ${keyFile.path} (${e.message}); making a new certificate")
            }
        }
        val g = SelfSignedCertificate.generate("AARE desktop head unit")
        try {
            if (posix()) java.nio.file.Files.createDirectories(dir.toPath(), ownerOnlyAttr("rwx------")) else dir.mkdirs()
            writePem(certFile, "CERTIFICATE", g.certificate.encoded)
            writePem(keyFile, "PRIVATE KEY", g.keyPair.private.encoded, ownerOnly = true)
            println("head unit certificate: new, saved to ${certFile.path}")
        } catch (e: Exception) {
            System.err.println("can't save the head unit certificate to ${dir.path} (${e.message}); it is only good for this run")
        }
        return PhoneIdentity(g.certificate, g.keyPair.private)
    }

    fun readIdentity(certFile: File, keyFile: File): PhoneIdentity {
        val certs = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificates(it) }.map { it as X509Certificate }
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8KeyDer(keyFile.readText())))
        return PhoneIdentity(certs.firstOrNull() ?: error("no certificate in ${certFile.path}"), key, certs.drop(1))
    }

    /** $XDG_CONFIG_HOME or ~/.config; %APPDATA% on Windows. */
    fun configHome(): File {
        System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        if (System.getProperty("os.name").startsWith("Windows")) System.getenv("APPDATA")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        return File(System.getProperty("user.home"), ".config")
    }

    fun posix() = "posix" in java.nio.file.FileSystems.getDefault().supportedFileAttributeViews()

    fun ownerOnlyAttr(perms: String) =
        java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString(perms))

    fun writePem(file: File, type: String, der: ByteArray, ownerOnly: Boolean = false) {
        val tmp = File(file.path + ".tmp")
        tmp.delete()
        if (ownerOnly && posix()) {
            // created owner-only, so no one else can open it, even before the key goes in
            java.nio.file.Files.createFile(tmp.toPath(), ownerOnlyAttr("rw-------"))
        } else {
            // Windows: the file system can't take read access away, and %APPDATA% is per user anyway
            tmp.createNewFile()
        }
        tmp.writeText("-----BEGIN $type-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der) + "\n-----END $type-----\n")
        java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    // ------------------------------------------------------------------ simulated drive

    fun startDrive() {
        val r = route ?: run { drivePos.text = "No route"; return }
        var last = System.nanoTime()
        var lastGps = 0L
        val tick = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { Thread(it, "drive").apply { isDaemon = true } }
        tick.scheduleAtFixedRate({
            val now = System.nanoTime()
            val dt = (now - last) / 1e9
            last = now
            val speed = if (paused || !driving) 0.0 else r.speedAt(travelled, cruiseKmh / 3.6)
            travelled = (travelled + speed * dt * timeScale).coerceAtMost(r.totalMeters)
            val fix = r.at(travelled, speed * timeScale)
            hu?.location(fix)
            // the emulator's GPS at 1 Hz is plenty, and adb calls aren't free
            if (now - lastGps > 1_000_000_000L) { lastGps = now; thread(isDaemon = true) { gps.fix(fix) } }
            val text = html("%.4f, %.4f<br>%.0f / %.0f km · %.0f km/h%s".format(fix.lat, fix.lon, fix.travelledMeters / 1000,
                fix.totalMeters / 1000, speed * 3.6, if (timeScale != 1.0) " ×%.0f".format(timeScale) else ""))
            ui { progress.value = (fix.progress * 1000).toInt(); drivePos.text = text }
        }, 0, 250, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    // ------------------------------------------------------------------ UI

    fun sidePanel(): JComponent {
        val p = JPanel()
        p.layout = BoxLayout(p, BoxLayout.Y_AXIS)
        p.background = PANEL
        p.border = BorderFactory.createEmptyBorder(16, 16, 16, 16)
        p.preferredSize = Dimension(300, 0)
        fun section(title: String) { p.add(gap(14)); p.add(label(title.uppercase(), 11f, color = MUTED)); p.add(gap(4)) }

        p.add(label("AARE head unit", 18f, bold = true, color = ACCENT))
        p.add(gap(6)); p.add(status); p.add(phone)
        section("Navigation"); p.add(nav)
        section("Now playing"); p.add(playing)
        section("Phone"); p.add(phoneState)
        section("Drive: ${route?.let { "Paris → Marseille" } ?: "off"}")
        progress.foreground = ACCENT; progress.background = BG; progress.border = null
        p.add(progress); p.add(gap(4)); p.add(drivePos)
        p.add(gap(6))
        p.add(row(
            toggle("Pause", false) { paused = it },
            JComboBox(arrayOf("×1", "×10", "×60", "×300")).apply {
                selectedItem = "×${timeScale.toInt()}".takeIf { s -> (0 until itemCount).any { getItemAt(it) == s } } ?: "×1"
                addActionListener { timeScale = (selectedItem as String).drop(1).toDouble() }
                isFocusable = false
            },
        ))
        p.add(gap(6))
        p.add(label("Cruise speed", 11f, color = MUTED))
        // widened to take a --speed outside the usual range: JSlider throws on a value outside min..max
        val kmh = cruiseKmh.toInt()
        p.add(JSlider(minOf(50, kmh), maxOf(160, kmh), kmh).apply {
            background = PANEL; isFocusable = false
            addChangeListener { cruiseKmh = value.toDouble() }
        })
        section("Car")
        p.add(row(toggle("Night", night) { night = it; hu?.setNight(it) }, toggle("Parked", !driving) { driving = !it; hu?.setDriving(driving) }))
        p.add(gap(6))
        p.add(row(button("Back") { hu?.pressKey(4) }, button("Home") { hu?.pressKey(3) }, button("🎤 Voice") { hu?.pressKey(84) }))
        p.add(gap(6))
        p.add(row(button("⏮") { hu?.pressKey(88) }, button("⏯") { hu?.pressKey(85) }, button("⏭") { hu?.pressKey(87) }))

        // Rotary knob and D-pad, for testing focus navigation on units with no touchscreen (#42).
        section("Rotary / D-pad" + if (config.noTouch) " (no touchscreen)" else "")
        p.add(row(button("⟲ rotate") { hu?.rotate(-1) }, button("rotate ⟳") { hu?.rotate(1) }))
        p.add(gap(6))
        p.add(dpad())

        p.add(gap(14))
        p.add(label(html("Mouse = touch · Esc back · H home · V voice · wheel/arrows rotary · numpad D-pad · N night · P parked · Space pause drive"), 11f, color = MUTED))
        return p
    }

    /** A 3×3 grid of D-pad buttons sending the real D-pad keycodes (19-22) and centre (23). */
    private fun dpad(): JComponent {
        fun key(text: String, code: Int) = button(text) { hu?.pressKey(code) }
        return JPanel(GridLayout(3, 3, 6, 6)).apply {
            isOpaque = false; alignmentX = 0f
            maximumSize = Dimension(Int.MAX_VALUE, 120)
            add(JLabel()); add(key("▲", 19)); add(JLabel())
            add(key("◀", 21)); add(key("OK", 23)); add(key("▶", 22))
            add(JLabel()); add(key("▼", 20)); add(JLabel())
        }
    }

    fun installKeys() {
        val keys = object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                val h = hu
                when (e.keyCode) {
                    KeyEvent.VK_ESCAPE, KeyEvent.VK_BACK_SPACE -> h?.pressKey(4)
                    KeyEvent.VK_H -> h?.pressKey(3)
                    KeyEvent.VK_V -> h?.pressKey(84)
                    KeyEvent.VK_K -> h?.pressKey(85)
                    KeyEvent.VK_COMMA -> h?.pressKey(88)
                    KeyEvent.VK_PERIOD -> h?.pressKey(87)
                    KeyEvent.VK_ENTER -> h?.pressKey(23)
                    KeyEvent.VK_UP, KeyEvent.VK_LEFT -> h?.rotate(-1)
                    KeyEvent.VK_DOWN, KeyEvent.VK_RIGHT -> h?.rotate(1)
                    // Numpad: a real D-pad (keycodes 19-22 + centre 23), distinct from the rotary.
                    KeyEvent.VK_NUMPAD8 -> h?.pressKey(19)
                    KeyEvent.VK_NUMPAD2 -> h?.pressKey(20)
                    KeyEvent.VK_NUMPAD4 -> h?.pressKey(21)
                    KeyEvent.VK_NUMPAD6 -> h?.pressKey(22)
                    KeyEvent.VK_NUMPAD5 -> h?.pressKey(23)
                    KeyEvent.VK_N -> { night = !night; h?.setNight(night) }
                    KeyEvent.VK_P -> { driving = !driving; h?.setDriving(driving) }
                    KeyEvent.VK_SPACE -> paused = !paused
                }
            }
        }
        frame.addKeyListener(keys)
        screen.addKeyListener(keys)
        screen.isFocusable = true
        screen.requestFocusInWindow()
    }

    /** Draws the projection letterboxed and turns mouse input into touches in video coordinates. */
    inner class ScreenPanel : JPanel() {
        @Volatile var image: BufferedImage? = null
        private var pressed = false

        init {
            background = Color.BLACK
            val mouse = object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) { requestFocusInWindow(); toVideo(e)?.let { pressed = true; hu?.touch(PointerAction.ACTION_DOWN, it.first, it.second) } }
                override fun mouseDragged(e: MouseEvent) { if (pressed) toVideo(e, clamp = true)?.let { hu?.touch(PointerAction.ACTION_MOVED, it.first, it.second) } }
                override fun mouseReleased(e: MouseEvent) { if (pressed) { pressed = false; toVideo(e, clamp = true)?.let { hu?.touch(PointerAction.ACTION_UP, it.first, it.second) } } }
                override fun mouseWheelMoved(e: MouseWheelEvent) { hu?.rotate(e.wheelRotation) }
            }
            addMouseListener(mouse); addMouseMotionListener(mouse); addMouseWheelListener(mouse)
        }

        private fun viewport(): IntArray {
            val s = minOf(getWidth().toDouble() / this@DesktopHeadUnit.width, getHeight().toDouble() / this@DesktopHeadUnit.height)
            val w = (this@DesktopHeadUnit.width * s).toInt(); val h = (this@DesktopHeadUnit.height * s).toInt()
            return intArrayOf((getWidth() - w) / 2, (getHeight() - h) / 2, w, h)
        }

        private fun toVideo(e: MouseEvent, clamp: Boolean = false): Pair<Int, Int>? {
            val (x0, y0, w, h) = viewport().let { listOf(it[0], it[1], it[2], it[3]) }
            var x = (e.x - x0) * this@DesktopHeadUnit.width / w
            var y = (e.y - y0) * this@DesktopHeadUnit.height / h
            if (clamp) { x = x.coerceIn(0, this@DesktopHeadUnit.width - 1); y = y.coerceIn(0, this@DesktopHeadUnit.height - 1) }
            return if (x in 0 until this@DesktopHeadUnit.width && y in 0 until this@DesktopHeadUnit.height) x to y else null
        }

        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            val g2 = g as Graphics2D
            val img = image
            val v = viewport()
            if (img != null) {
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g2.drawImage(img, v[0], v[1], v[2], v[3], null)
            } else {
                g2.color = MUTED
                g2.font = Font(Font.SANS_SERIF, Font.PLAIN, 18)
                val msg = "Connect a phone running AARE (head unit server on), or the official app's head unit server"
                val fm = g2.fontMetrics
                g2.drawString(msg, (getWidth() - fm.stringWidth(msg)) / 2, getHeight() / 2)
            }
        }
    }

    fun ui(block: () -> Unit) = SwingUtilities.invokeLater(block)
}

// ---------------------------------------------------------------- small Swing helpers

private val BG = Color(0x0B, 0x0F, 0x0F)
private val PANEL = Color(0x16, 0x1D, 0x1C)
private val TEXT = Color(0xE3, 0xE9, 0xE7)
private val MUTED = Color(0x9A, 0xA8, 0xA5)
private val ACCENT = Color(0x3D, 0xDB, 0xC6)

private fun html(s: String) = "<html>${s.replace("\n", "<br>")}</html>"

private fun label(text: String, size: Float, bold: Boolean = false, color: Color = TEXT) = JLabel(text).apply {
    font = font.deriveFont(if (bold) Font.BOLD else Font.PLAIN, size)
    foreground = color
    alignmentX = 0f
}

private fun gap(h: Int) = javax.swing.Box.createVerticalStrut(h)

private fun row(vararg c: JComponent) = JPanel(GridLayout(1, c.size, 6, 0)).apply {
    isOpaque = false; alignmentX = 0f
    maximumSize = Dimension(Int.MAX_VALUE, 34)
    c.forEach { add(it) }
}

private fun button(text: String, onClick: () -> Unit) = JButton(text).apply {
    isFocusable = false
    background = Color(0x26, 0x30, 0x2E); foreground = TEXT
    border = BorderFactory.createEmptyBorder(6, 8, 6, 8)
    addActionListener { onClick() }
}

private fun toggle(text: String, on: Boolean, onChange: (Boolean) -> Unit) = JToggleButton(text, on).apply {
    isFocusable = false
    background = Color(0x26, 0x30, 0x2E); foreground = TEXT
    border = BorderFactory.createEmptyBorder(6, 8, 6, 8)
    addActionListener { onChange(isSelected) }
}
