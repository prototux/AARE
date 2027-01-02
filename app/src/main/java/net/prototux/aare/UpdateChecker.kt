package net.prototux.aare

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.prototux.aare.service.ProjectionService
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Looks on GitHub for a newer AARE release and, if there is one, surfaces it as a warning on the
 * home screen (no popup). On by default; switched off in Connection settings it never touches the
 * network. The check is one unauthenticated HTTPS request to the public releases API, each time the
 * app comes to the front but at most every [CHECK_EVERY_MS], never while a car is connected, and
 * silent on any failure. The result is cached so the warning shows at once on the next start
 * without asking again. [checkNow] asks at once and says what it found.
 */
object UpdateChecker {
    private const val TAG = "AareUpdate"
    private const val LATEST = "https://api.github.com/repos/prototux/AARE/releases/latest"
    private const val RELEASES = "https://github.com/prototux/AARE/releases/latest"
    /** A release published in the morning shows the same day, not up to a day later (once a day did). */
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L

    /** A release newer than the installed one. [version] has no leading "v". */
    data class Update(val version: String, val url: String)

    /** What [checkNow] found: the latest release's [version] (null when GitHub couldn't be asked), and whether it is newer. */
    data class CheckResult(val version: String?, val newer: Boolean)

    private val _available = MutableStateFlow<Update?>(null)
    val available: StateFlow<Update?> = _available.asStateFlow()

    @Volatile private var checking = false

    /**
     * Refreshes the home-screen warning. Returns at once: it shows any cached result and, if due
     * (or [force]d, when the setting is switched on), asks GitHub on a background thread. Safe to
     * call each time the app comes to the front.
     */
    fun refresh(context: Context, force: Boolean = false) {
        val settings = Settings(context.applicationContext)
        if (!BuildConfig.UPDATE_CHECK || !settings.app.checkUpdates || BuildConfig.DEBUG) { _available.value = null; return }
        _available.value = cached(settings)
        // Don't add traffic while a car session is up; the cached warning is enough.
        if (ProjectionService.state.value.connected) return
        if (checking || (!force && !due(System.currentTimeMillis(), settings.app.updateLastCheckMs))) return
        checking = true
        thread(isDaemon = true, name = "aare-update-check") {
            try {
                fetchLatest()?.let { remember(settings, it) }
            } finally {
                checking = false
            }
        }
    }

    /**
     * Asks GitHub now, whatever the time since the last check, and hands [done] what it found (on a
     * background thread). An update the user dismissed shows again: they asked.
     */
    fun checkNow(context: Context, done: (CheckResult) -> Unit) {
        val settings = Settings(context.applicationContext)
        if (!BuildConfig.UPDATE_CHECK || !settings.app.checkUpdates) return
        thread(isDaemon = true, name = "aare-update-check-now") {
            val latest = fetchLatest()
            if (latest != null) {
                settings.app.updateDismissedVersion = null
                remember(settings, latest)
            }
            done(CheckResult(latest?.version, latest != null && isNewer(latest.version, BuildConfig.VERSION_NAME)))
        }
    }

    /** Whether the automatic check is due, [CHECK_EVERY_MS] after the last one (or the clock went back). */
    internal fun due(nowMs: Long, lastCheckMs: Long): Boolean = nowMs - lastCheckMs !in 0 until CHECK_EVERY_MS

    private fun remember(settings: Settings, latest: Update) {
        settings.app.updateLastCheckMs = System.currentTimeMillis()
        settings.app.updateLatestVersion = latest.version
        settings.app.updateLatestUrl = latest.url
        _available.value = cached(settings)
    }

    /** Stops showing the current update; it comes back only for a version newer than this one. */
    fun dismiss(context: Context) {
        val settings = Settings(context.applicationContext)
        settings.app.updateLatestVersion?.let { settings.app.updateDismissedVersion = it }
        _available.value = null
    }

    /** The warning to show now, from the cache, the installed version and what the user dismissed. */
    private fun cached(settings: Settings): Update? {
        val latest = settings.app.updateLatestVersion ?: return null
        if (!isNewer(latest, BuildConfig.VERSION_NAME)) return null
        if (latest == settings.app.updateDismissedVersion) return null
        return Update(latest, settings.app.updateLatestUrl ?: RELEASES)
    }

    private fun fetchLatest(): Update? = runCatching {
        val c = URL(LATEST).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 8_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "AARE")
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) return null
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name").removePrefix("v").ifBlank { return null }
            // Nothing newer for this phone then: the one it has is the latest it can install.
            if (BuildConfig.LEGACY && !hasLegacyApk(json)) return Update(BuildConfig.VERSION_NAME, RELEASES)
            Update(tag, json.optString("html_url").ifBlank { RELEASES })
        } finally {
            c.disconnect()
        }
    }.onFailure { Log.i(TAG, "update check: ${it.message}") }.getOrNull()

    /** Whether a [release] (GitHub's answer) comes with the legacy version: not promised for every one. */
    internal fun hasLegacyApk(release: JSONObject): Boolean {
        val files = release.optJSONArray("assets") ?: return false
        return (0 until files.length()).any { files.optJSONObject(it)?.optString("name").orEmpty().endsWith("-legacy.apk") }
    }

    /**
     * True when [latest] is a strictly higher semantic version than [installed], comparing numbers
     * so "1.10.0" beats "1.9.0". A missing part counts as 0 ("1.2" == "1.2.0").
     */
    internal fun isNewer(latest: String, installed: String): Boolean {
        val a = parts(latest)
        val b = parts(installed)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").takeWhile { it.isDigit() || it == '.' }
            .split('.').mapNotNull { it.toIntOrNull() }
}
