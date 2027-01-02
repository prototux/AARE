package net.prototux.aare.service

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.update
import net.prototux.aare.R
import net.prototux.aare.audio.CaptureConsentActivity
import net.prototux.aare.car.CarConnector
import net.prototux.aare.car.CarSession
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.media.MediaHub
import net.prototux.aare.privileged.Privileged

/**
 * The one [CarSession] there is at a time: starts it over whatever link was made, in whatever
 * protocol, and shows how it is doing. What follows its end is [AfterSession]'s.
 */
internal class CurrentSession(
    shared: ServiceShared,
    private val media: MediaHub,
    private val consent: CaptureConsent,
    private val awake: ServiceWakeLocks,
    /** One is about to start: over what, and the head unit's peer key. */
    private val onStarting: (LinkKind, String) -> Unit,
    /** It ended by itself or was asked to, and isn't the current one any more. Not for one that made room ([dropSilent]). */
    private val onEnded: (CarSession, LinkEnd) -> Unit,
) : ServicePart(shared) {
    var session: CarSession? = null
        private set
    /**
     * The running session, or the last one once it ended: its kind, so a certificate download can
     * reconnect wireless (not USB, not the head unit server), and when it started, so a link that
     * worked for a while gets a fresh retry budget.
     */
    var info: SessionInfo? = null
        private set

    val running: Boolean get() = session != null
    /** A session runs that a wireless link can't take the place of ([SessionInfo.givesWay]). */
    val occupied: Boolean get() = session?.let { info?.givesWay(it.reachedHeadUnit, it.onlyChecked) != true } ?: false
    /** When the running or last session started (elapsedRealtime); 0 before the first. */
    val startedAt: Long get() = info?.startedAt ?: 0L
    /** The running session came in over the head unit server's LAN listener, which turns off after it. */
    val lanOneShot: Boolean get() = info?.lanOneShot == true

    /**
     * All that the head unit on the cable did so far was check whether the phone can project ([CarSession.onlyChecked]):
     * the links from then on are its real connection, or a wait for it.
     */
    var cableOnlyChecked = false
        private set

    private fun noteCheck(ended: CarSession) {
        if (info?.kind == LinkKind.USB) cableOnlyChecked = ended.onlyChecked
    }

    /** Nothing waits for the head unit on the cable any more. */
    fun forgetCheck() {
        cableOnlyChecked = false
    }

    /** What the running session's connection still has to hear: the car said what it has. Once, then null. */
    private var onIntroduced: (() -> Unit)? = null

    /** What follows the LAN session is decided: nothing later (a session's end, the service's) decides it again. */
    fun lanSettled() {
        info = info?.settled()
    }

    /** Whether the running session's USB link may be a lost one that Android still lists: see [SessionInfo.maybeGone]. */
    fun linkMaybeGone(maybe: Boolean) {
        info = info?.copy(maybeGone = maybe)
    }

    /**
     * Starts a session over [connector]. False when there can't be one now: then it's the caller's to close.
     * [kind] says what follows from the link: see [LinkKind].
     * [mirror]: whether the car may be offered the phone screen (the developer TCP server only if opted in).
     * [lanOneShot]: see [SessionInfo.lanOneShot].
     * [onIntroduced]: the car said what it has, so the way this connection was made works.
     */
    fun start(
        connector: CarConnector, /** Empty where the protocol has none. */ certificateName: String, kind: LinkKind, peerKey: String,
        mirror: Boolean = true, lanOneShot: Boolean = false, onIntroduced: (() -> Unit)? = null,
    ): Boolean {
        if (destroyed) return false
        session?.takeIf { kind == LinkKind.WIRELESS && !occupied }?.let { silent ->
            log("${if (silent.onlyChecked) "the head unit only checked the phone so far" else "USB: no word from the head unit on a link that may be gone"}; ${connector.name} takes over")
            dropSilent(silent)
        }
        if (running) {
            log("already connected; refusing ${connector.name}")
            return false
        }
        onStarting(kind, peerKey)
        this.onIntroduced = onIntroduced
        log("connecting ${connector.name}" + if (certificateName.isEmpty()) "" else " with certificate \"$certificateName\"")
        awake.acquireForSession()
        info = SessionInfo(kind, peerKey, startedAt = SystemClock.elapsedRealtime(), certificateName = certificateName, lanOneShot = lanOneShot)
        val s = CarSession(
            context = context, connector = connector, settings = settings, media = media, projection = { consent.projection },
            wireless = kind.notUsb, peerKey = peerKey, listener = listener, mirror = mirror,
        )
        session = s
        state.update { it.copy(connected = true, transport = connector.name, certificate = certificateName, lastError = null, joinByHand = null) }
        notifications.clearJoinByHand()
        s.start()
        startLocationBridge()
        // An update or a restart took the screen-capture consent with the service: take it back now if
        // Android gives it without asking. Android may refuse the start from the background (a car
        // that isn't associated as a companion device, USB): then opening AARE takes it back.
        CaptureConsentActivity.takeBackIfSilent(context, consent.held, "car connected")
        return true
    }

    /** Has it end; [onEnded] follows, once it said goodbye. */
    fun stop() {
        session?.stop()
    }

    /** Ends [old], which the head unit never answered, to make room for a new link; its end is ignored. */
    fun dropSilent(old: CarSession) {
        session = null
        noteCheck(old)
        old.stop()
        awake.releaseSession()
        // The new link may still have to ask for the USB permission, or fail to open.
        state.update { it.copy(connected = false, status = context.getString(R.string.notif_status_not_connected)) }
        notifications.showOngoing(context.getString(R.string.notif_status_not_connected))
    }

    /** The user turned wireless off: USB and head unit server sessions stay. */
    fun wirelessTurnedOff() {
        val s = session?.takeIf { info?.kind?.endedByWirelessOff == true } ?: return
        log("wireless: turned off, ending the wireless session")
        s.stopWirelessDisabled()
    }

    fun close() {
        // The session closes a moment later (after its bye-bye); forget it first so its onEnded is ignored.
        val s = session
        session = null
        s?.stop()
        // Its teardown would pause the music too, but only after the hub is gone.
        s?.pauseMediaBeforeRelease()
    }

    private val listener = object : CarSession.Listener {
        override fun onStatus(session: CarSession, status: String) {
            log(status)
            // One that made room for another, or that closes after the service: what it says isn't how things are any more.
            if (destroyed || this@CurrentSession.session !== session) return
            onIntroduced?.takeIf { session.reachedServiceDiscovery }?.let { tell ->
                onIntroduced = null
                tell()
            }
            // A head unit name comes with service discovery, after the phone accepted the head unit's
            // certificate: nothing is left to trust, but for a certificate refused before this session.
            state.update { it.copy(status = status, headUnit = session.headUnitName, video = session.videoDescription,
                pendingTrust = it.pendingTrust.takeIf { p -> session.headUnitName.isBlank() || p?.refusedDuringSetup == true },
                replug = it.replug.takeIf { !session.reachedServiceDiscovery }) }
            notifications.showOngoing(status)
        }

        override fun onEnded(session: CarSession, end: LinkEnd) {
            if (destroyed || this@CurrentSession.session !== session) return
            this@CurrentSession.session = null
            noteCheck(session)
            this@CurrentSession.onEnded(session, end)
        }
    }

    /**
     * Has Shizuku or root start [LocationBridgeService] (#424): a drive started from the background
     * has no while-in-use location for car apps to inherit. It ends itself with the session. One
     * line in the log either way.
     */
    private fun startLocationBridge() {
        thread(name = "location-bridge", isDaemon = true) {
            val permission = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val decision = bridgeStart(settings.driving.locationForCarApps, Privileged.now(context).locationBridge, permission)
            val line = when {
                decision != BridgeStart.START -> "location for car apps: not started, ${decision.why}"
                AppLauncher.startLocationBridge(context) -> "location for car apps: started through Shizuku or root"
                else -> "location for car apps: Shizuku or root couldn't start it"
            }
            main.post { log(line) }
        }
    }
}
