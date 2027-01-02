package net.prototux.aare.service

import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import net.prototux.aare.transport.LocalSocketTransport
import net.prototux.aare.transport.TcpServer

/** Listens for head units that connect by themselves, over adb, on this phone or on the network: simulators mostly. */
internal class HeadUnitServer(shared: ServiceShared, private val current: CurrentSession, private val aap: AapStarter) : ServicePart(shared) {
    private var tcp: TcpServer? = null
    private var onLan = false
    private var onLocalhost = false
    /** Consecutive LAN sessions closed before the version exchange (the head unit's own dropped first try). */
    private var lanVersionDrops = 0

    val listening: Boolean get() = tcp != null

    /** Starts or stops listening according to the settings. */
    fun applySettings() {
        val lan = settings.server.headUnitServer && settings.server.headUnitServerLan
        val localhost = settings.server.headUnitServer && settings.server.headUnitServerLocalhost
        // A scope option changed (or LAN switched itself off after a session): listen again with it.
        if (tcp != null && (onLan != lan || onLocalhost != localhost)) stop()
        if (settings.server.headUnitServer && tcp == null) {
            onLan = lan
            onLocalhost = localhost
            tcp = runCatching {
                // Unless the user keeps network mode on, a LAN session clears the stored LAN option right away,
                // so a service killed mid-session does not come back listening on the network.
                TcpServer(lan = lan, localhost = localhost) { t ->
                    main.post {
                        // Accepted while onDestroy ran: a session here would hold a wake lock nothing releases.
                        if (destroyed) { t.close(); return@post }
                        // Only asked when this session will start: a refused one must not change the running one's.
                        val lanOneShot = !current.running && lan && t !is LocalSocketTransport && settings.server.headUnitServerLanOnce
                        if (lanOneShot) settings.server.headUnitServerLan = false
                        aap.start(t, LinkKind.HEAD_UNIT_SERVER, peerKey = "tcp", mirror = settings.server.headUnitServerMirror, lanOneShot = lanOneShot)
                    }
                }.also { it.start() }
            }.onFailure { log("can't listen for the head unit server: ${it.message}") }.getOrNull()
            if (tcp != null) log("head unit server listening on @${TcpServer.LOCAL_NAME} (adb)" +
                (if (lan) " and TCP ${TcpServer.PORT} (LAN)" else if (localhost) " and TCP ${TcpServer.PORT} (localhost)" else ""))
        } else if (!settings.server.headUnitServer && tcp != null) {
            stop()
        }
    }

    fun stop() {
        tcp?.stop()
        tcp = null
    }

    /** After a session, whatever it ran over: one over the LAN listener decides whether that stays on ([afterLanSession]). */
    fun onSessionEnded(end: LinkEnd) {
        if (!current.lanOneShot) return
        when (afterLanSession(stillOnLan = onLan, untrusted = end.untrusted != null, during = end.during, drops = lanVersionDrops)) {
            AfterLanSession.KEEP_FOR_TRUST -> {
                lanVersionDrops = 0
                current.lanSettled()
                settings.server.headUnitServerLan = true
            }
            AfterLanSession.KEEP_AFTER_DROP -> {
                lanVersionDrops++
                current.lanSettled()
                settings.server.headUnitServerLan = true
                log("head unit server: LAN session closed before the version exchange ($lanVersionDrops/$LAN_VERSION_DROP_RETRIES); keeping LAN access on")
            }
            AfterLanSession.SWITCH_OFF -> {
                lanVersionDrops = 0
                current.lanSettled()
                settings.server.headUnitServerLan = false
                log("head unit server: LAN access switched off after the session")
                applySettings()
            }
        }
    }

    fun close() {
        // No session's end is heard from here on: a LAN session must not leave the network listener on.
        if (current.lanOneShot) { current.lanSettled(); settings.server.headUnitServerLan = false }
        tcp?.stop()
    }
}

/** What becomes of the LAN listener, which is for one session at a time, after that session. */
internal enum class AfterLanSession {
    /** Refused at the handshake, before any car screen: keep listening so it can reconnect after Trust. */
    KEEP_FOR_TRUST,
    /**
     * The head unit's own first try often drops before it even sends a version request (its
     * screen wasn't ready yet): nothing about this attempt was actually tried, so the real
     * attempt is still ahead. Keep listening instead of spending the one-shot listener on a
     * connection the head unit itself abandoned. Bounded: a head unit that keeps dropping
     * before the version exchange still loses the listener eventually.
     */
    KEEP_AFTER_DROP,
    /** Listening on the network is for one session at a time: switch it off again. */
    SWITCH_OFF,
}

/** [drops]: how many LAN sessions in a row were dropped like that before this one. */
internal fun afterLanSession(stillOnLan: Boolean, untrusted: Boolean, during: LinkStage, drops: Int): AfterLanSession = when {
    stillOnLan && untrusted -> AfterLanSession.KEEP_FOR_TRUST
    stillOnLan && during == LinkStage.ANSWERING && drops < LAN_VERSION_DROP_RETRIES -> AfterLanSession.KEEP_AFTER_DROP
    else -> AfterLanSession.SWITCH_OFF
}

/** LAN sessions kept listening after dropping before the version exchange, before giving up on it. */
internal const val LAN_VERSION_DROP_RETRIES = 2
