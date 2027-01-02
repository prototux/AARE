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
     * The dashboard every car shares follows the layouts made for it in the layout editor (true) or is the automatic
     * one (false). A car with a dashboard of its own doesn't ask.
     */
    var dashboardCustom: Boolean by prefs.boolean(CUSTOM_KEY, false)

    /**
     * The dashboard layouts made in the layout editor: the ones every car shares, and each remembered head unit's own
     * (`DashLayoutStore` as JSON). Without one, a head unit gets the automatic layout from [dashboardCards].
     */
    var dashboardLayouts: String? by prefs.textOrNull(LAYOUTS_KEY)

    /**
     * Once after an update, and for a backup from before: gives each car with layouts a dashboard of its own, where
     * [dashboardCustom] used to decide for all of them (`DashLayoutStore.withOwnDashboards`).
     */
    fun settleOwnDashboards() {
        val custom = if (prefs.contains(CUSTOM_KEY)) dashboardCustom else null
        val settled = DashLayoutStore.withOwnDashboards(dashboardLayouts, custom) ?: return
        prefs.edit { putString(LAYOUTS_KEY, settled.toJson()); remove(CUSTOM_KEY) }
    }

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

    private companion object {
        const val CUSTOM_KEY = "dashboard_custom"
        const val LAYOUTS_KEY = "dashboard_layouts"
    }
}
