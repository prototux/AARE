package net.prototux.aare.carplay.session

import net.prototux.aare.carplay.pairing.CarFrames
import net.prototux.aare.carplay.pairing.Items
import net.prototux.aare.carplay.pairing.PairingCar

/** A made-up car's receiver: its side of both connections, and what was asked of it. */
internal class SessionCar(val pairing: PairingCar = PairingCar()) {
    /** As "SETUP /", and a command by its name. */
    val asked = ArrayList<String>()
    val bodies = HashMap<String, Dict>()
    /** What the phone hears next, on each connection. */
    val control = ArrayDeque<ByteArray>()
    val events = ArrayDeque<ByteArray>()

    /** How often "/info" comes without a screen first. */
    var shy = 0
    var info: Map<String, Any> = INFO
    /** Answers with this status instead, by what is asked. */
    val refuses = HashMap<String, Int>()
    /** Says nothing at all to these. */
    val ignores = HashSet<String>()
    var eventPort = 5001
    var keepAlivePort = 5002
    var screenPort = 7110
    var soundPort = 7100
    var syncPort = 7200
    /** The number of each stream the phone set up, by its type: its key is made with it. */
    val streams = HashMap<Int, Long>()
    /** The phone's answers to what the car asked. */
    val answers = ArrayList<TextMessage>()

    private val controlText = TextReader()
    private val eventText = TextReader()
    private var controlIn: CarFrames? = null
    private lateinit var controlOut: CarFrames
    private lateinit var eventIn: CarFrames
    private lateinit var eventOut: CarFrames
    private var number = 100

    fun hearsControl(bytes: ByteArray) {
        for (m in controlText.read(controlIn?.read(bytes) ?: bytes)) {
            if (m.isAnswer) { answers += m; continue }
            val body = PropertyList.decode(m.body)
            val name = body?.string("type") ?: "${m.method} ${m.path}"
            asked += name
            body?.let { bodies[name] = it }
            if (name in ignores) continue
            val status = refuses[name]
            if (status != null) { say("RTSP/1.0 $status No", m, ByteArray(0)); continue }
            val content = answer(name, m, body)
            say("RTSP/1.0 200 OK", m, content)
            // From the last step on, if it accepted the phone.
            if (m.path == "/pair-verify") Items.decode(content)!!.let { if (it.number(Items.STEP) == 4 && it.number(Items.ERROR) == null) secure() }
        }
    }

    fun hearsEvents(bytes: ByteArray) {
        for (m in eventText.read(eventIn.read(bytes))) {
            if (m.isAnswer) { answers += m; continue }
            asked += "events: " + PropertyList.decode(m.body)!!.string("type")
            if ("events" !in ignores) events += eventOut.write(TextMessage("RTSP/1.0 200 OK", listOf("CSeq" to m.header("CSeq")!!)).encode())
        }
    }

    fun asks(type: String, params: Map<String, Any> = emptyMap(), beside: Map<String, Any> = emptyMap()) =
        request("POST /command", PropertyList.encode(mapOf("type" to type, "params" to params) + beside))

    fun request(what: String, body: ByteArray = ByteArray(0)) { events += eventOut.write(TextMessage("$what RTSP/1.0", listOf("CSeq" to (number++).toString()), body).encode()) }

    private fun say(line: String, to: TextMessage, body: ByteArray) {
        val text = TextMessage(line, listOf("CSeq" to to.header("CSeq")!!), body).encode()
        control += if (controlIn == null) text else controlOut.write(text)
    }

    private fun secure() {
        val secret = pairing.shared
        controlIn = CarFrames(secret, "Control-Salt", "Control-Write-Encryption-Key")
        controlOut = CarFrames(secret, "Control-Salt", "Control-Read-Encryption-Key")
        eventIn = CarFrames(secret, "Events-Salt", "Events-Read-Encryption-Key")
        eventOut = CarFrames(secret, "Events-Salt", "Events-Write-Encryption-Key")
    }

    private fun answer(name: String, m: TextMessage, body: Dict?): ByteArray = when (name) {
        "POST /pair-setup" -> pairing.setup(m.body)
        "POST /pair-verify" -> pairing.verify(m.body)
        "SETUP /setup" -> PropertyList.encode(mapOf("eventPort" to eventPort, "keepAlivePort" to keepAlivePort, "enabledFeatures" to listOf("viewAreas")))
        "GET /info" -> PropertyList.encode(if (shy-- > 0) mapOf("name" to "Car") else info)
        "SETUP /" -> body!!.dicts("streams").single().let { s ->
            streams[s.int("type")!!] = s.long("streamConnectionID")!!
            PropertyList.encode(mapOf("streams" to listOf(mapOf("type" to s.int("type")!!, "dataPort" to if (s.int("type") == 110) screenPort else soundPort, "controlPort" to syncPort))))
        }
        else -> ByteArray(0)
    }

    companion object {
        /** One finger, 16 bits each way, to 1279 and 479. */
        private val TOUCH = "050D0904A1010922A1020942150025017501950181027507810305010930" + "26FF0475108102093126DF018102C0C0"
        val INFO: Map<String, Any> = mapOf(
            "displays" to listOf(mapOf("uuid" to "main", "widthPixels" to 1280, "heightPixels" to 480), mapOf("uuid" to "small", "type" to 111, "widthPixels" to 400, "heightPixels" to 400)),
            "hidDevices" to listOf(mapOf("uuid" to 1, "name" to "Touch", "hidDescriptor" to TOUCH.chunked(2).map { it.toInt(16).toByte() }.toByteArray())),
            "audioFormats" to listOf(mapOf("type" to 100, "audioType" to "media", "audioOutputFormats" to (1L shl 15))),
        )
    }
}
