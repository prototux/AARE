package net.prototux.aare.car

import net.prototux.aare.DiagLog
import net.prototux.aare.audio.CarMicForApps
import net.prototux.aare.audio.MicRouter
import net.prototux.aare.link.CarMic
import net.prototux.aare.link.CarMicListener
import net.prototux.aare.link.running

/** The car's microphone in a [CarSession]: for AARE's own listening, and for the phone's apps. */
internal class SessionMicrophone(shared: SessionShared, private val pauses: MusicPauses) : SessionPart(shared) {

    var mic: CarMic? = null
    val micRouter = MicRouter({ mic }, { active ->
        // Turned off while listening, the chime that ends it still plays.
        if (settings.sound.listenChime || !active) net.prototux.aare.tts.ListenTones.play(start = active)
        if (link.running) link.notices.listening(active)
        main.post { if (!closed) pauses.onCarMic(active) }
    }, phoneAppsSession = { active ->
        if (vehicleOverride?.voiceSessionForPhoneApps == true && link.running) link.notices.listening(active)
    })
    /** The car's mic for the phone's own apps (Settings.sound.carMicForPhoneApps); null when off or the car has none. */
    private var phoneAppsMic: CarMicForApps? = null

    /** A phone assistant's session wants the car's mic for phone apps, whatever the setting (main thread). */
    private var micForPhoneAssistant = false

    /**
     * A phone assistant's session started (true) or ended: its app hears the car's mic for that
     * session only (CarMicForApps, which then serves any voice recording: the platform can't keep
     * it to the assistant's uid), when Shizuku or root allows it (main thread).
     */
    fun phoneAssistantMic(on: Boolean) {
        if (closed || micForPhoneAssistant == on) return
        if (on && CarMicForApps.helper(context) == null) {
            DiagLog.add("phone assistant: no car mic for it (needs Shizuku or root, allowed for AARE)")
            return
        }
        micForPhoneAssistant = on
        applyPhoneAppsMic()
    }

    /** Starts or stops the car's mic for phone apps to match the setting, or a phone assistant's session (main thread). */
    fun applyPhoneAppsMic() {
        if (closed) return
        val on = settings.sound.carMicForPhoneApps || micForPhoneAssistant
        // Once made, the same instance stays for the session: its one thread orders every on/off.
        val existing = phoneAppsMic
        when {
            existing != null -> existing.setEnabled(on)
            on -> mic?.let { m ->
                val format = m.format
                phoneAppsMic = CarMicForApps(context, micRouter, format?.sampleRate ?: 16_000, format?.channels ?: 1).also { it.start() }
            }
        }
    }

    val micListener = object : CarMicListener {
        override fun onMicData(data: ByteArray, offset: Int, length: Int, timestampUs: Long) = micRouter.onCarMic(data, offset, length)
        override fun onMicOpened(ok: Boolean) = micRouter.onCarMicOpened(ok)
    }

    fun stop() {
        phoneAppsMic?.stop(); phoneAppsMic = null
        micRouter.shutdown()
        net.prototux.aare.tts.ListenTones.reset()
    }
}
