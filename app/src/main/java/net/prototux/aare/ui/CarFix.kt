package net.prototux.aare.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.car.QuirkSettings

/** The fixes of one car, the same on each of its [headUnits] (at least one). */
internal class CarFixes(private val known: KnownHeadUnits, private val headUnits: List<String>) {
    var now by mutableStateOf(known.quirks(headUnits.first()))
        private set

    /** How many aren't on Automatic. Wireless isn't counted: it has its own place on the car's page, being a choice, not a repair. */
    val changed: Int
        get() = now.copy(wireless = QuirkChoice.AUTOMATIC).byName().values.count { it != QuirkChoice.AUTOMATIC } +
            if (now.askProjectionSeconds != null) 1 else 0

    /** Changes only what [change] does: two head units of a car keep what else they have apart. */
    fun change(change: (QuirkSettings) -> QuirkSettings) {
        headUnits.forEach { known.setQuirks(it, change(known.quirks(it))) }
        now = known.quirks(headUnits.first())
    }

    /** All back to Automatic, but for wireless. Returns what takes that back. */
    fun reset(): () -> Unit {
        val before = headUnits.associateWith(known::quirks)
        change { QuirkSettings(wireless = it.wireless) }
        return {
            for ((headUnit, quirks) in before) known.setQuirks(headUnit, quirks)
            now = known.quirks(headUnits.first())
        }
    }
}

/** The fixes of the car whose [headUnits] these are; null when it has none yet. */
@Composable
internal fun rememberCarFixes(headUnits: List<String>): CarFixes? {
    val known = KnownHeadUnits(LocalContext.current)
    return remember(headUnits) { if (headUnits.isEmpty()) null else CarFixes(known, headUnits) }
}

/** A fix that *Fix a problem* can turn on for a car. [hint] begins with when to try it; [setting] is the one it changes on the car's page. */
internal enum class CarFix(
    override val title: Int, val hint: Int, private val value: (QuirkSettings) -> QuirkChoice, private val with: (QuirkSettings, QuirkChoice) -> QuirkSettings,
    val setting: Int = title,
) : Step {
    CHANGING_WIFI(R.string.quirks_changing_wifi_title, R.string.quirks_changing_wifi_subtitle, { it.changingWifi }, { q, c -> q.copy(changingWifi = c) }),
    /** The other way round: most cars are pinged, so the fix is to leave that out. */
    NO_WIRELESS_PINGS(R.string.fix_no_wireless_pings, R.string.fix_no_wireless_pings_hint,
        { if (it.wirelessPings == QuirkChoice.OFF) QuirkChoice.ON else QuirkChoice.AUTOMATIC },
        { q, c -> q.copy(wirelessPings = if (c == QuirkChoice.ON) QuirkChoice.OFF else c) },
        setting = R.string.quirks_wireless_pings_title),
    RECONNECT(R.string.quirks_reconnect_title, R.string.quirks_reconnect_subtitle, { it.reconnectAfterGoodbye }, { q, c -> q.copy(reconnectAfterGoodbye = c) }),
    VIDEO_HEADERS_ONCE(R.string.quirks_video_headers_once_title, R.string.quirks_video_headers_once_subtitle,
        { it.videoHeadersOnce }, { q, c -> q.copy(videoHeadersOnce = c) }),
    /** A time to keep asking; the shortest one to begin with. */
    ASK_PROJECTION(R.string.quirks_ask_projection_title, R.string.quirks_ask_projection_subtitle,
        { q -> when (q.askProjectionSeconds) { null -> QuirkChoice.AUTOMATIC; 0 -> QuirkChoice.OFF; else -> QuirkChoice.ON } },
        { q, c -> q.copy(askProjectionSeconds = if (c == QuirkChoice.ON) QuirkSettings.ASK_PROJECTION_CHOICES.first() else null) }),
    /** The other way round: *Start video on focus* is how every car starts, so the fix is to turn it off. */
    VIDEO_AT_ONCE(R.string.fix_video_at_once, R.string.fix_video_at_once_hint,
        { if (it.startVideoOnFocus == QuirkChoice.OFF) QuirkChoice.ON else QuirkChoice.AUTOMATIC },
        { q, c -> q.copy(startVideoOnFocus = if (c == QuirkChoice.ON) QuirkChoice.OFF else c) },
        setting = R.string.quirks_start_video_on_focus_title),
    MUSIC_DURING_DIRECTIONS(R.string.quirks_media_on_gain_transient_title, R.string.quirks_media_on_gain_transient_subtitle,
        { it.mediaOnGainTransient }, { q, c -> q.copy(mediaOnGainTransient = c) }),
    ASK_FOR_SOUND_AGAIN(R.string.quirks_ask_again_when_refused_title, R.string.quirks_ask_again_when_refused_subtitle,
        { it.askAgainWhenRefused }, { q, c -> q.copy(askAgainWhenRefused = c) }),
    SCALE_TOUCHES(R.string.quirks_scale_touches_title, R.string.quirks_scale_touches_subtitle,
        { it.scaleTouches }, { q, c -> q.copy(scaleTouches = c) });

    fun isOn(q: QuirkSettings): Boolean = value(q) == QuirkChoice.ON

    /** [q] with this fix on, or back to Automatic. */
    fun put(q: QuirkSettings, on: Boolean): QuirkSettings = with(q, if (on) QuirkChoice.ON else QuirkChoice.AUTOMATIC)
}
