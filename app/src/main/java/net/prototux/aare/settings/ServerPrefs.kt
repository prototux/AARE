package net.prototux.aare.settings

import android.content.SharedPreferences

/** The developer's head unit server, which accepts cars and car simulators over adb or the network. */
class ServerPrefs internal constructor(private val prefs: SharedPreferences) {
    /** Serve the developer "head unit server" like Android Auto does, through adb (for DHU/openauto/headunit-revived). */
    var headUnitServer: Boolean by prefs.boolean("hu_server", false)

    /** Also accept head units from the network (TCP 5277, no authentication). Switched off again after one session if [headUnitServerLanOnce]. */
    var headUnitServerLan: Boolean by prefs.boolean("hu_server_lan", false)

    /** Switch [headUnitServerLan] off once a network session starts. Off keeps it on, for openauto/Headunit Revived. */
    var headUnitServerLanOnce: Boolean by prefs.boolean("hu_server_lan_once", true)

    /** Offer "Phone screen" on head unit server sessions too: the server's peer is unauthenticated, so off by default. */
    var headUnitServerMirror: Boolean by prefs.boolean("head_unit_server_mirror", false)

    /**
     * Accept head-unit connections over loopback TCP ([TcpServer.PORT]) from an Android-Auto-in-the-
     * browser bridge on this phone (webaa, paath — for cars without Android Auto, like Tesla). Any app
     * on the phone can then reach the server, so it is off by default.
     */
    var headUnitServerLocalhost: Boolean by prefs.boolean("hu_server_localhost", false)
}
