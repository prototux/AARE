package net.prototux.aare.carplay.session

/** What the car asks for while the session runs, on the connection for events. */
internal sealed interface CarCommand {
    /** See [Ownership.carAsks], whose state is the answer. */
    class ChangeModes(val params: Dict) : CarCommand
    /** The car needs a whole picture. [display] is null for the main screen, or when the car doesn't say. */
    class KeyFrame(val display: String?) : CarCommand
    class Input(val device: String, val report: ByteArray) : CarCommand
    /** The car's user wants the phone's screen, perhaps a certain app's: "maps:", "nowplaying:". */
    class ShowPhone(val address: String?) : CarCommand
    /** The car shows or hides what the phone draws for [display], which isn't the main screen. */
    class ShowSecond(val display: String?, val on: Boolean) : CarCommand
    class Voice(val action: Int?) : CarCommand
    class Night(val on: Boolean) : CarCommand
    /** No keyboard and short lists: the car is moving. */
    class Limited(val on: Boolean) : CarCommand
    /** For the accessory link, which goes on in here once Bluetooth is gone. */
    class Accessory(val bytes: ByteArray) : CarCommand
    /** Nothing to do for the phone, as far as it knows. Still answered. */
    class Other(val name: String) : CarCommand

    companion object {
        fun of(request: TextMessage): CarCommand {
            val message = PropertyList.decode(request.body) ?: return Other("${request.method} ${request.path}")
            val params = message.dict("params") ?: Dict(emptyMap<String, Any>())
            // Most are in "params", but the reports of the controls, and some cars' other values, are beside it.
            fun text(key: String) = params.string(key) ?: message.string(key)
            fun flag(key: String) = params.bool(key) ?: message.bool(key)
            fun bytes(key: String) = params.bytes(key) ?: message.bytes(key)
            val name = message.string("type").orEmpty()
            return when (name) {
                "changeModes" -> ChangeModes(params)
                "forceKeyFrame" -> KeyFrame(text("uuid"))
                "hidSendReport" -> bytes("hidReport")?.let { Input(text("uuid").orEmpty(), it) }
                "requestUI" -> ShowPhone(text("url")?.ifBlank { null })
                "showUI", "stopUI" -> ShowSecond(text("uuid"), on = name == "showUI")
                "requestSiri" -> Voice(text("siriAction")?.toIntOrNull())
                "setNightMode" -> flag("nightMode")?.let(::Night)
                "setLimitedUI" -> flag("limitedUI")?.let(::Limited)
                "iAPSendMessage" -> bytes("data")?.let(::Accessory)
                else -> null
            } ?: Other(name.ifEmpty { request.path })
        }
    }
}

/** What the phone tells the car while the session runs: the body of a "POST /command". */
internal object PhoneCommand {
    fun modes(ownership: Ownership, reason: String) = command("modesChanged", ownership.state() + ("reasonStr" to reason))
    /** The user wants the car's own screen. The car then takes it. */
    fun showCar() = command("requestUI")
    /** Some cars send nothing of a control before this. On the connection for events, for each of [CarInfo.inputs]. */
    fun listenTo(input: CarInputDevice) = command("hidSetInputMode", mapOf("hidInputMode" to 0, "uuid" to input.id.toString()))
    /** The music makes way for a prompt on its own stream, and comes back. */
    fun lowerMusic() = command("duckAudio", mapOf("durationMs" to FADE_MS, "volume" to -20))
    fun restoreMusic() = command("unduckAudio", mapOf("durationMs" to FADE_MS))
    fun accessory(bytes: ByteArray) = command("iAPSendMessage", mapOf("data" to bytes))

    private const val FADE_MS = 500

    private fun command(type: String, params: Map<String, Any> = emptyMap()): Map<String, Any> = mapOf("type" to type, "params" to params)
}
