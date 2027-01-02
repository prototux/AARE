package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.ui.car.DashLayoutStore

/** The car screen's dashboard: its cards and layouts. */
class DashboardPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * The dashboard's cards in order, ids from `DashCard`. Before it was configurable, two switches
     * set it: "music first" and "next calendar event" (the latest notification came last).
     */
    var dashboardCards: List<String>
        get() = prefs.getString("dashboard_cards", null)?.split(',')?.filter { it.isNotBlank() } ?: buildList {
            if (prefs.getBoolean("dashboard_media_first", false)) addAll(listOf("media", "map")) else addAll(listOf("map", "media"))
            if (prefs.getBoolean("show_calendar", true)) add("calendar")
            add("notification")
        }
        set(v) = prefs.edit { putString("dashboard_cards", v.joinToString(",")) }

    /** The map keeps the big space on the dashboard wherever it is in the order. */
    var dashboardMapBig: Boolean by prefs.boolean("dashboard_map_big", false)

    /**
     * On the automatic dashboard, the cards there is no room for take turns in its last place, with
     * a swipe (and by themselves, [dashboardRotateSeconds]). Off: only those that fit show, as before.
     */
    var dashboardTakeTurns: Boolean by prefs.boolean("dashboard_take_turns", false)

    /** Seconds before the cards taking turns change by themselves; 0: only with a swipe. */
    var dashboardRotateSeconds: Int
        get() = prefs.getInt("dashboard_rotate_seconds", 0).let { if (it <= 0) 0 else it.coerceIn(3, 600) }
        set(v) = prefs.edit { putInt("dashboard_rotate_seconds", v) }

    /**
     * The dashboard's media card hides its buttons after a few seconds while music plays; a touch, the
     * knob or a new track brings them back. Not while driving. Off: they're always there, as before.
     */
    var mediaCardButtonsSink: Boolean by prefs.boolean("media_card_buttons_sink", false)

    /** The clock card's style: [FaceStore.PLAIN_CLOCK] or one of the bundled designs. */
    var clockFace: String by prefs.text("clock_face", FaceStore.PLAIN_CLOCK)

    /** How many upcoming events the calendar card shows (1: today's behaviour, up to 5). */
    var calendarAgendaCount: Int by prefs.int("calendar_agenda_count", 1, 1..5)

    /**
     * The dashboard follows the layouts made in the layout editor (true) or always the automatic one (false).
     * Unset (before this switch existed): custom when a car already has a chosen layout.
     */
    var dashboardCustom: Boolean
        get() = if (prefs.contains("dashboard_custom")) prefs.getBoolean("dashboard_custom", false)
            else DashLayoutStore.fromJson(dashboardLayouts).hasActiveLayout()
        set(v) = prefs.edit { putBoolean("dashboard_custom", v) }

    /**
     * The dashboard layouts made in the layout editor, per remembered head unit (`DashLayoutStore`
     * as JSON). Without one, a head unit gets the automatic layout from [dashboardCards].
     */
    var dashboardLayouts: String? by prefs.textOrNull("dashboard_layouts")

    /**
     * The layout switch shows a shelf of the layouts and tries each one on the dashboard (the default);
     * false switches straight to the next one and names it for a moment.
     */
    var dashboardLayoutPreview: Boolean by prefs.boolean("dashboard_layout_preview", true)

    /**
     * Holding the knob on the dashboard is the layout switch (`DashboardKnobPress`). Off by default: a
     * short press then acts as the knob is let go, and no longer as it goes down.
     */
    var dashboardLayoutHold: Boolean by prefs.boolean("dashboard_layout_hold", false)
}
