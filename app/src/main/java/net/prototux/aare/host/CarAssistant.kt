package net.prototux.aare.host

import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.shown
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.settings.AssistantPrefs
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.CarUiState

/** The voice assistant on the car screen, the car's microphone for car apps, and what makes way for a voice input. */
internal class CarAssistant(
    shared: RuntimeShared,
    private val hosted: HostedApps,
    private val panes: CarPanes,
    private val notices: CarNotices,
    private val apps: CarAppList,
) : RuntimePart(shared) {
    var microphone: ((sink: (ByteArray, Int, Int) -> Unit, onStopped: () -> Unit) -> MicHandle?)? = null

    var onAssistant: (() -> Unit)? = null

    /** A phone assistant opened by the voice button, run as a session: music paused, the car's mic, a bar. */
    val phoneAssistant = PhoneAssistantController(context, scope) { ui.phoneAssistant = it }

    fun openMicrophone(app: CarAppConnection, sink: (ByteArray, Int, Int) -> Unit, onStopped: () -> Unit): MicHandle? {
        // Binder thread. Car apps stay bound in the background: only one the driver sees (on screen, on the
        // dashboard's map card, in the assistant bar) or the assistant just asked to listen may open the mic.
        if (!app.shown && ui.assistantAppId?.let { hosted.connections[it] } !== app) {
            Log.w(TAG, "${app.info.packageName}: microphone refused, not on screen")
            return null
        }
        // The rail's mic and the assistant bar show when an app listens.
        val handle = microphone?.invoke(sink) { main.post { ui.listening = false }; onStopped() } ?: return null
        main.post { ui.listening = true }
        return MicHandle { handle.close(); main.post { ui.listening = false } }
    }

    /**
     * Steering-wheel voice button or the rail's mic. An assistant with a car app (Lapin, for example)
     * opens on the car screen and is asked to listen with ACTION_VOICE_COMMAND. Any other assistant
     * opens on the phone, unless [Settings.assistant.assistantOnCarScreen] and the launcher are available: then,
     * while parked (or in passenger mode), its voice UI is shown on the car screen instead (see
     * [CarUiState.assistantStandalonePkg]), parked only like other launched phone apps.
     */
    fun voiceButton() {
        onAssistant?.invoke()
        // Before the assistant's bar or screen: one that isn't a message opens full screen, before the mic.
        makeWayForVoice()
        // A press while the assistant is on stops it, like Back (unless the chosen style is the red
        // stop with the voice button asking again): the assistant opened on the car screen closes, the
        // assistant bar closes and its app loses the car's microphone.
        val stops = settings.assistant.assistantStopStyle != AssistantPrefs.ASSISTANT_STOP_RED_RESTART
        if (stops && ui.assistantStandalonePkg != null) { ui.assistantStandalonePkg = null; return }
        if (stops && ui.assistantAppId != null) { stop(); return }
        // A phone assistant's session: stopped the same way; with the voice button asking again, it opens again.
        if (stops && phoneAssistant.running) { phoneAssistant.stop(); return }
        val pkg = apps.assistantPackage()
        if (pkg == null) {
            notices.notice(context.getString(R.string.notif_assistant_title), context.getString(R.string.notif_assistant_choose_text))
            return
        }
        val entry = ui.apps.firstOrNull { it.packageName == pkg && it.kind != CarAppKind.MEDIA && it.kind != CarAppKind.NAVIGATION }
        val conn = entry?.let { hosted.connection(it.id) }
        // The assistant's own app open full screen and listening: the press stops the listening.
        if (stops && entry != null && conn != null && conn.listening && panes.shows(entry.id)) {
            conn.stopMicrophone()
            return
        }
        if (entry != null && conn != null) {
            // Like Android Auto's assistant: a bar over whatever is on screen, not the app full screen. Set before
            // the intent goes out: the app may open the microphone before the bar is drawn (see openMicrophone).
            if (!panes.shows(entry.id)) ui.assistantAppId = entry.id
            conn.connect(Intent(Intent.ACTION_VOICE_COMMAND).setComponent(conn.info.service))
            return
        }
        if (settings.assistant.assistantOnCarScreen && !ui.drivingRestricted && Privileged.now(context).appLauncher) {
            phoneAssistant.notOpened()
            ui.assistantStandalonePkg = pkg
            return
        }
        openOnPhone(pkg)
    }

    /** The assistant opened on the car screen through the launcher ([ui].assistantStandalonePkg) failed to start. */
    fun standaloneFailed(pkg: String) {
        if (ui.assistantStandalonePkg != pkg) return
        ui.assistantStandalonePkg = null
        openOnPhone(pkg)
    }

    /**
     * Opens the assistant [pkg] on the phone, for one with no car app, as a session
     * ([PhoneAssistantController]): the music pauses and the car's microphone is given before it
     * opens, and its bar on the car screen says it is on the phone. Through the launcher's helper
     * when Shizuku or root allows it, which opens it with AARE in the background too; else (or if
     * that fails) AARE opens it itself. If it can't be opened, the session ends and a notice says why.
     */
    private fun openOnPhone(pkg: String) {
        val label = Assistants.label(context, pkg) ?: pkg
        phoneAssistant.start(pkg, label)
        if (!Privileged.now(context).voiceSession) { openedByAare(pkg, label); return }
        scope.launch {
            val shown = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppLauncher.showVoiceSession(context, pkg) }
            if (!shown) openedByAare(pkg, label)
        }
    }

    /** [openOnPhone] without the helper: Android drops the start while AARE is in the background, and the notice says so. */
    private fun openedByAare(pkg: String, label: String) {
        val text = when (Assistants.phoneNotice(Assistants.startOnPhone(context, pkg), Assistants.startBlocked(context))) {
            // The session's bar says it opened on the phone.
            Assistants.PhoneNotice.OPENED -> return
            Assistants.PhoneNotice.OPEN_AARE_ONCE -> R.string.notif_assistant_open_aare_once
            Assistants.PhoneNotice.CANT_OPEN -> R.string.notif_assistant_cant_open
        }
        phoneAssistant.notOpened()
        notices.notice(context.getString(R.string.notif_assistant_title), context.getString(text, label))
    }

    /**
     * The driver closed the assistant bar (its stop button, the back key, or the voice button again): the assistant gets
     * back, which Lapin takes as "stop" (it stops listening or speaking), then the bar closes.
     * Back goes first, while the app is still started: hiding the bar stops it.
     */
    fun stop() {
        val conn = ui.assistantAppId?.let { hosted.connections[it] }
        if (conn != null && conn.status == CarAppConnection.Status.READY) conn.back()
        // An app that doesn't take back as "stop" still loses the car's microphone.
        conn?.stopMicrophone()
        ui.assistantAppId = null
    }

    private val afterVoice = FullScreenAfterVoice<CarScreen>()

    /** A phone app records for a voice input (CarSession). */
    private var micVoice by mutableStateOf(false)

    /** A voice input starts: the full-screen visualizer makes way, and comes back after (see [FullScreenAfterVoice]). Main thread. */
    private fun makeWayForVoice() {
        afterVoice.begin(if (media.fullScreen) ui.screen else null, android.os.SystemClock.uptimeMillis())
        media.exitFullScreen()
    }

    /** A phone app started recording (the assistant, voice typing). Main thread. */
    fun voiceStarted() { makeWayForVoice(); micVoice = true }

    /** The recording is done. Main thread. */
    fun voiceEnded() { micVoice = false }

    /** A call took over from the voice input: the full screen stays closed. Main thread. */
    fun voiceCancelled() = afterVoice.cancel()

    @Composable
    fun FullScreenAfterVoiceEffect() {
        val playing = media.playback.collectAsState().value?.playing == true
        // A phone app recording, a car app listening on the car's mic, or the assistant's bar up (car app, standalone, or phone session).
        val active = micVoice || ui.listening || ui.assistantAppId != null || ui.assistantStandalonePkg != null || ui.phoneAssistant != null
        LaunchedEffect(ui.screen, playing, active) {
            if (afterVoice.shouldReopen(ui.screen, playing, active, android.os.SystemClock.uptimeMillis())) media.enterFullScreen(ui.drivingRestricted)
        }
    }
}
