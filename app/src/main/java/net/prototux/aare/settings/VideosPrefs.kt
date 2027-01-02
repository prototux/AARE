package net.prototux.aare.settings

import android.content.SharedPreferences

/** The Videos app, and the Jellyfin server it can play from. */
class VideosPrefs internal constructor(private val prefs: SharedPreferences) {
    /** Show the Videos app on the car screen (the phone's videos, Jellyfin). Off by default; the picture is paused while driving. */
    var videos: Boolean by prefs.boolean("videos", false)

    /**
     * A playing video goes on in a small window over the car screen when it's left for another app.
     * Off: leaving it stops it and keeps its place, as before; the dashboard's Video card, which is put
     * there by hand, still takes it.
     */
    var videoSmallWindow: Boolean by prefs.boolean("video_small_window", false)

    /**
     * Offer "Show video" on the car's media screen: the media app itself is launched on the car screen
     * (as [AppsPrefs.standaloneApps] are, so it needs them on and root or Shizuku), parked only.
     */
    var mediaVideo: Boolean by prefs.boolean("media_video", false)

    /** The Videos player's sound sync, in ms: positive plays the sound later against the picture, negative earlier. */
    var videoSyncMs: Int by prefs.int("video_sync_ms", 0)

    /** How the picture fills the car screen: a [net.prototux.aare.player.VideoFit] id. */
    var videoFit: String by prefs.text("video_fit", "fit")

    /** The Videos zoom, in percent of the fitted picture; 0 for just filling the screen. */
    var videoZoomPct: Int by prefs.int("video_zoom_pct", 0)

    /** Live TV channels watched last, newest first (Jellyfin ids, comma-separated). */
    var liveTvRecent: String by prefs.text("live_tv_recent", "")

    /** Jellyfin videos above this bitrate (kbps) are re-encoded by the server to fit; 0 plays every file as it is. */
    var jellyfinMaxKbps: Int by prefs.int("jellyfin_max_kbps", 4_000)

    /** The Jellyfin server for the Videos app (an http(s) address), and the signed-in account (see JellyfinAccount). */
    var jellyfinServer: String? by prefs.textOrNull("jellyfin_server")

    /** Allow plain http:// for the Jellyfin server on the home network only. Off by default. */
    var jellyfinAllowLanHttp: Boolean by prefs.boolean("jellyfin_allow_lan_http", false)
    var jellyfinUserId: String? by prefs.textOrNull("jellyfin_user_id")
    var jellyfinUserName: String? by prefs.textOrNull("jellyfin_user_name")

    /** The access token Jellyfin gave at sign-in: never logged. */
    var jellyfinToken: String? by prefs.textOrNull("jellyfin_token")
}
