package net.prototux.aare.media

/**
 * Media apps offered as the default "what to play" when the user hasn't picked one yet and
 * nothing is already playing, in priority order: the first of these actually installed wins.
 */
val DEFAULT_MEDIA_APP_PACKAGES = listOf(
    "com.spotify.music",
    "com.google.android.apps.youtube.music",
    "com.pandora.android",
    "com.amazon.mp3",
)

/**
 * The media app the car starts with, among those [installed]: the one [playing], else the one the user [picked]
 * last, else a default if they never picked any. An app that plays but isn't a media app here (a paused YouTube
 * video) doesn't count: the bar's music button would have nothing to open.
 */
fun startingMediaApp(installed: Collection<String>, playing: String?, picked: String?): String? =
    playing?.takeIf { it in installed } ?: if (picked != null) picked.takeIf { it in installed } else pickDefaultMediaApp(installed)

/** The first of [DEFAULT_MEDIA_APP_PACKAGES] present in [installedPackages], or null if none are. */
fun pickDefaultMediaApp(installedPackages: Collection<String>): String? =
    DEFAULT_MEDIA_APP_PACKAGES.firstOrNull { it in installedPackages }
