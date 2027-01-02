package net.prototux.aare

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.audio.CaptureMethod
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.launch.StandaloneDrivingRule
import net.prototux.aare.launch.formatDrivingRules
import net.prototux.aare.launch.parseDrivingRules
import net.prototux.aare.aap.wireless.WirelessHandshake
import net.prototux.aare.transport.wireless.HandshakeChoice
import java.util.UUID
import net.prototux.aare.car.CarKeyMapCodec
import net.prototux.aare.car.CarProtocol

/** User settings, in one SharedPreferences file. */
class Settings(context: Context) {
    /** Not the Activity [Settings] may be made with, so an instance kept around does not leak it. */
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Serve the developer "head unit server" like Android Auto does, through adb (for DHU/openauto/headunit-revived). */
    var headUnitServer: Boolean
        get() = prefs.getBoolean("hu_server", false)
        set(v) = prefs.edit { putBoolean("hu_server", v) }

    /** Write the protocol frame trace to the in-app connection log too, to capture it without adb. */
    var verboseProtocolLog: Boolean
        get() = prefs.getBoolean("verbose_protocol_log", false)
        set(v) = prefs.edit { putBoolean("verbose_protocol_log", v) }

    /** Copy everything AARE logs to text files (see [net.prototux.aare.devlog.DevLog]); off deletes them. */
    var developerMode: Boolean
        get() = prefs.getBoolean("developer_mode", false)
        set(v) = prefs.edit { putBoolean("developer_mode", v) }

    /** Mask personal data in the developer log's files. */
    var developerLogPrivacy: Boolean
        get() = prefs.getBoolean("developer_log_privacy", true)
        set(v) = prefs.edit { putBoolean("developer_log_privacy", v) }

    /** Also accept head units from the network (TCP 5277, no authentication). Switched off again after one session if [headUnitServerLanOnce]. */
    var headUnitServerLan: Boolean
        get() = prefs.getBoolean("hu_server_lan", false)
        set(v) = prefs.edit { putBoolean("hu_server_lan", v) }

    /** Switch [headUnitServerLan] off once a network session starts. Off keeps it on, for openauto/Headunit Revived. */
    var headUnitServerLanOnce: Boolean
        get() = prefs.getBoolean("hu_server_lan_once", true)
        set(v) = prefs.edit { putBoolean("hu_server_lan_once", v) }

    /** Offer "Phone screen" on head unit server sessions too: the server's peer is unauthenticated, so off by default. */
    var headUnitServerMirror: Boolean
        get() = prefs.getBoolean("head_unit_server_mirror", false)
        set(v) = prefs.edit { putBoolean("head_unit_server_mirror", v) }

    /**
     * Accept head-unit connections over loopback TCP ([TcpServer.PORT]) from an Android-Auto-in-the-
     * browser bridge on this phone (webaa, paath — for cars without Android Auto, like Tesla). Any app
     * on the phone can then reach the server, so it is off by default.
     */
    var headUnitServerLocalhost: Boolean
        get() = prefs.getBoolean("hu_server_localhost", false)
        set(v) = prefs.edit { putBoolean("hu_server_localhost", v) }

    /** Connect wirelessly to bonded head units that advertise wireless Android Auto. */
    var wireless: Boolean
        get() = prefs.getBoolean(WIRELESS_KEY, true)
        set(v) = prefs.edit { putBoolean(WIRELESS_KEY, v) }

    /**
     * For cars associated as companion devices (CarCompanion): have Shizuku approve the car's Wi-Fi
     * network request, so Android's "connect to device" dialog doesn't come back (WifiApproval).
     * The network stays AARE's own app-only one. Off by default.
     */
    var companionWifiShizuku: Boolean
        get() = prefs.getBoolean("companion_wifi_shizuku", false)
        set(v) = prefs.edit { putBoolean("companion_wifi_shizuku", v) }

    /**
     * The wireless bootstrap's order of answers (HandshakeChoice): [HandshakeChoice.AUTO] (the
     * standard order, or the one that last worked with that car), [HandshakeChoice.BUILT_IN] (what
     * AARE always did) or [HandshakeChoice.ADAPTER]. The adapter order is never guessed.
     */
    var wirelessCompatibility: String
        get() = prefs.getString("wireless_compatibility", null) ?: HandshakeChoice.AUTO
        set(v) = prefs.edit { putString("wireless_compatibility", v) }

    /**
     * The handshake that last reached service discovery, per head unit Bluetooth address (for Auto).
     * TODO: move into KnownHeadUnits once #233 is merged.
     */
    val wirelessHandshakes: Map<String, WirelessHandshake>
        get() = HandshakeChoice.parse(wirelessHandshakeEntries)

    fun rememberWirelessHandshake(address: String, handshake: WirelessHandshake) {
        val entries = HandshakeChoice.remember(wirelessHandshakeEntries, address, handshake)
        prefs.edit { putString("wireless_handshakes", entries.joinToString("\n")) }
    }

    private val wirelessHandshakeEntries: List<String>
        get() = prefs.getString("wireless_handshakes", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    /**
     * Reconnect to cars that offer it with WPP over TCP: the Wi-Fi setup over the car's network
     * instead of Bluetooth (WirelessConnector). Off: Bluetooth every time, nothing stored.
     */
    var wppOverTcp: Boolean
        get() = prefs.getBoolean("wpp_over_tcp", false)
        set(v) = prefs.edit { putBoolean("wpp_over_tcp", v) }

    /** Check GitHub for a newer release and warn on the home screen. Off never touches the network. */
    var checkUpdates: Boolean
        get() = prefs.getBoolean("check_updates", true)
        set(v) = prefs.edit { putBoolean("check_updates", v) }

    // Update-check cache (see UpdateChecker): the latest release seen and its page, when we last
    // asked, and the version the user dismissed. Versions are stored without a leading "v".
    var updateLatestVersion: String?
        get() = prefs.getString("update_latest_version", null)
        set(v) = prefs.edit { putString("update_latest_version", v) }
    var updateLatestUrl: String?
        get() = prefs.getString("update_latest_url", null)
        set(v) = prefs.edit { putString("update_latest_url", v) }
    var updateLastCheckMs: Long
        get() = prefs.getLong("update_last_check_ms", 0)
        set(v) = prefs.edit { putLong("update_last_check_ms", v) }
    var updateDismissedVersion: String?
        get() = prefs.getString("update_dismissed_version", null)
        set(v) = prefs.edit { putString("update_dismissed_version", v) }

    /** Largest video height we accept from the head unit's offers (480, 720, 1080, 1440, 2160). */
    var maxVideoHeight: Int
        get() = prefs.getInt("max_video_height", 1080)
        set(v) = prefs.edit { putInt("max_video_height", v) }

    /** Prefer 60 fps configurations when the head unit offers them. */
    var prefer60fps: Boolean
        get() = prefs.getBoolean("prefer_60fps", true)
        set(v) = prefs.edit { putBoolean("prefer_60fps", v) }

    /**
     * Force H.264 video even when the head unit and phone could both do a newer codec (H.265...).
     * The newer codec is used automatically otherwise; this is the escape hatch for head units that
     * advertise one but decode it poorly.
     */
    var forceH264: Boolean
        get() = prefs.getBoolean("force_h264", false)
        set(v) = prefs.edit { putBoolean("force_h264", v) }

    /**
     * With [forceH264]: encode with the phone's software H.264 encoder (VideoEncoder.softwareH264),
     * for head units that play the default encoder's stream as a slideshow. Off by default.
     */
    var softwareH264Encoder: Boolean
        get() = prefs.getBoolean("software_h264_encoder", false)
        set(v) = prefs.edit { putBoolean("software_h264_encoder", v) }

    /**
     * Encode the car screen at a constant bitrate (VideoEncoder.constantBitrate): for head units
     * that drop the link when the whole picture changes, as with the phone screen. Off: variable.
     */
    var constantBitrateVideo: Boolean
        get() = prefs.getBoolean("constant_bitrate_video", false)
        set(v) = prefs.edit { putBoolean("constant_bitrate_video", v) }

    /** Save the car screen's video to an MP4 while connected (CarScreenRecorder), in AARE's folder or the one picked (CaptureFolder). Switched off when the car disconnects. */
    var recordCarScreen: Boolean
        get() = prefs.getBoolean("record_car_screen", false)
        set(v) = prefs.edit { putBoolean("record_car_screen", v) }

    /** Document-tree URI the user picked for car screenshots and recordings (CaptureFolder), or null for AARE's folder. */
    var captureFolder: String?
        get() = prefs.getString("capture_folder", null)
        set(v) = prefs.edit { if (v == null) remove("capture_folder") else putString("capture_folder", v) }

    /**
     * Apply the fixes AARE ships for specific head units (the built-in vehicles.json rules marked
     * `optIn`: no wireless, video size, mixed navigation voice, EV fuel type, pixel aspect, "Exit to
     * car" naming). Off: every car behaves as it did before they were shipped, unless the user's
     * own vehicles.json turns them on for it.
     */
    var builtInCarFixes: Boolean
        get() = prefs.getBoolean("builtin_car_fixes", false)
        set(v) = prefs.edit { putBoolean("builtin_car_fixes", v) }

    /**
     * Put calls on the phone's loudspeaker and microphone while connected to a car (CallSpeaker),
     * for setups whose hands-free microphone doesn't work. Off: calls go where Android routes them.
     */
    var callsOnPhoneSpeaker: Boolean
        get() = prefs.getBoolean("calls_on_phone_speaker", false)
        set(v) = prefs.edit { putBoolean("calls_on_phone_speaker", v) }

    /**
     * After a call on the phone, or an assistant listening over Bluetooth, ask the car for the media
     * focus again and play on what its focus loss paused: some cars keep it until asked. Off by default.
     */
    var resumeAfterCall: Boolean
        get() = prefs.getBoolean("resume_after_call", false)
        set(v) = prefs.edit { putBoolean("resume_after_call", v) }

    /**
     * Move a call to the car's Bluetooth hands-free link as soon as Android lists it, while
     * connected (CallToCar). Off by default: it changes where calls go on every car, so it stays
     * opt-in until reporters confirm it. It only asks for the route a car call normally takes
     * anyway, once (plus one retry), and never after the user moves the call elsewhere.
     * "Calls on the phone's speaker" wins over it. Off: calls go where Android routes them.
     */
    var callsToCar: Boolean
        get() = prefs.getBoolean("calls_to_car", false)
        set(v) = prefs.edit { putBoolean("calls_to_car", v) }

    /** Turn the phone's Bluetooth on when a car that takes calls connects (PhoneBluetoothPower). Off by default. */
    var bluetoothOnInCar: Boolean
        get() = prefs.getBoolean("bluetooth_on_in_car", false)
        set(v) = prefs.edit { putBoolean("bluetooth_on_in_car", v) }

    /** Turn Bluetooth off again after the drive, if AARE turned it on. */
    var bluetoothOffAfterCar: Boolean
        get() = prefs.getBoolean("bluetooth_off_after_car", false)
        set(v) = prefs.edit { putBoolean("bluetooth_off_after_car", v) }

    /** AARE turned Bluetooth on and nobody turned it off since: kept here so a crash doesn't lose it. Not a user setting. */
    var bluetoothTurnedOn: Boolean
        get() = prefs.getBoolean("bluetooth_turned_on", false)
        set(v) = prefs.edit { putBoolean("bluetooth_turned_on", v) }

    /** Where the car screen's bar goes: next to the driver ([RAIL_AUTO]), [RAIL_LEFT], [RAIL_RIGHT] or [RAIL_BOTTOM]. */
    var railPosition: String
        get() = prefs.getString("rail_position", null)
            ?: if (prefs.contains("rail_right")) (if (prefs.getBoolean("rail_right", false)) RAIL_RIGHT else RAIL_LEFT) else RAIL_AUTO
        set(v) = prefs.edit {
            putString("rail_position", v)
            remove("rail_right")
            // The hidden bar's button follows the bar to its new side, rather than stay where it was dragged.
            remove("bar_button_x")
            remove("bar_button_y")
        }

    /**
     * The car screen's theme, an id from `CarThemes`. Before themes, the only choice was the style
     * ("car_style"): CarPlay's keeps its look, everyone else gets AARE's.
     */
    var carThemeId: String
        get() = prefs.getString("style_theme", null) ?: if (legacyCarPlay) "carplay" else "aare"
        set(v) = prefs.edit { putString("style_theme", v) }

    /** The car screen's layout, an id from `CarLayout`: [carThemeId]'s rule for the old setting. */
    var carLayoutId: String
        get() = prefs.getString("style_layout", null) ?: if (legacyCarPlay) "dock" else "taskbar"
        set(v) = prefs.edit { putString("style_layout", v) }

    private val legacyCarPlay: Boolean get() = prefs.getString("car_style", null) == "carplay"

    /** The car screen's text size, an id from `CarTextSize`: default, larger or largest. */
    var carTextSize: String
        get() = prefs.getString("car_text_size", null) ?: "default"
        set(v) = prefs.edit { putString("car_text_size", v) }

    /** The car screen's control (touch target) size, an id from `CarControlSize`. Independent of [carTextSize]. */
    var carControlSize: String
        get() = prefs.getString("car_control_size", null) ?: "default"
        set(v) = prefs.edit { putString("car_control_size", v) }

    /**
     * Two apps side by side on the car screen (the taskbar layout only, and only when the screen is
     * wide enough): off by default, like any screen real estate change the driver didn't ask for.
     */
    var splitScreen: Boolean
        get() = prefs.getBoolean("split_screen", false)
        set(v) = prefs.edit { putBoolean("split_screen", v) }

    /**
     * The accent colour, an id from `CarAccents`: the theme's own ("theme"), the phone's ("phone",
     * Android 12 and later) or a colour. On a single-colour theme it colours everything.
     */
    var carAccent: String
        get() = prefs.getString("style_accent", null) ?: "theme"
        set(v) = prefs.edit { putString("style_accent", v) }

    /**
     * Passenger mode: ignore the car's "driving" signal, so a passenger can type a destination or
     * browse long lists while moving. The driver must not use the screen then.
     */
    var ignoreDriving: Boolean
        get() = prefs.getBoolean("ignore_driving", false)
        set(v) = prefs.edit { putBoolean("ignore_driving", v) }

    /**
     * Room (dp) kept free along the bottom of the dashboard's map card, in the visible area given
     * to the navigation app: lifts what the app draws there itself (HERE WeGo's speed, over its
     * logo). 0 gives the app the whole card.
     */
    var mapCardBottomInset: Int
        get() = prefs.getInt("map_card_bottom_inset", 0)
        set(v) = prefs.edit { putInt("map_card_bottom_inset", v) }

    /** The weather next to the clock (from Open-Meteo, with an approximate position). */
    var showWeather: Boolean
        get() = prefs.getBoolean("show_weather", true)
        set(v) = prefs.edit { putBoolean("show_weather", v) }

    /** How many upcoming events the calendar card shows (1: today's behaviour, up to 5). */
    var calendarAgendaCount: Int
        get() = prefs.getInt("calendar_agenda_count", 1).coerceIn(1, 5)
        set(v) = prefs.edit { putInt("calendar_agenda_count", v.coerceIn(1, 5)) }


    /**
     * The clock, phone signal and battery in the car screen's bar: [CHROME_AUTO] leaves out those
     * the car shows itself, [CHROME_SHOW] / [CHROME_HIDE] always show or hide all three.
     */
    var carChrome: String
        get() = prefs.getString("car_chrome", CHROME_AUTO) ?: CHROME_AUTO
        set(v) = prefs.edit { putString("car_chrome", v) }

    /** Behind the dashboard: none, one of the built-in gradients, or [WALLPAPER_CUSTOM] (filesDir/wallpaper.jpg). */
    var wallpaper: String
        get() = prefs.getString("wallpaper", "none") ?: "none"
        set(v) = prefs.edit { putString("wallpaper", v) }

    /** Keep the car screen's bar dark even with day colors. */
    var darkBar: Boolean
        get() = prefs.getBoolean("dark_bar", false)
        set(v) = prefs.edit { putBoolean("dark_bar", v) }

    /**
     * Hide the car screen's bar behind a small button that brings it back for a few seconds. Off by
     * default: it changes how the screen looks and takes one more tap to reach home or the apps.
     */
    var hideBar: Boolean
        get() = prefs.getBoolean("hide_bar", false)
        set(v) = prefs.edit { putBoolean("hide_bar", v) }

    /**
     * Where the user dragged the hidden bar's button, as fractions (0..1) of the room it can move in
     * across and down the screen; null: its place next to the bar (see barButtonDefaultX).
     */
    var barButtonPosition: Pair<Float, Float>?
        get() {
            val x = prefs.getFloat("bar_button_x", Float.NaN)
            val y = prefs.getFloat("bar_button_y", Float.NaN)
            return if (x.isFinite() && y.isFinite()) x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f) else null
        }
        set(v) = prefs.edit {
            if (v == null) { remove("bar_button_x"); remove("bar_button_y") }
            else { putFloat("bar_button_x", v.first.coerceIn(0f, 1f)); putFloat("bar_button_y", v.second.coerceIn(0f, 1f)) }
        }

    /**
     * Act on `aare://` links from the chosen assistant (AssistantLinkActivity). Off by default: the
     * driver chooses to let the assistant's replies drive the car screen.
     */
    var assistantLinks: Boolean
        get() = prefs.getBoolean("assistant_links", false)
        set(v) = prefs.edit { putBoolean("assistant_links", v) }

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
    var dashboardMapBig: Boolean
        get() = prefs.getBoolean("dashboard_map_big", false)
        set(v) = prefs.edit { putBoolean("dashboard_map_big", v) }

    /** How the car's app list shows the apps, an id of `AppListStyle`: a grid, or a list with the app in the middle the biggest. */
    var appListStyle: String
        get() = prefs.getString("app_list_style", null) ?: "grid"
        set(v) = prefs.edit { putString("app_list_style", v) }

    /** The look of the app list when it's a list: an `AppListLook` ("arc,glow,bar"). */
    var appListLook: String
        get() = prefs.getString("app_list_look", null).orEmpty()
        set(v) = prefs.edit { putString("app_list_look", v) }

    /**
     * On the automatic dashboard, the cards there is no room for take turns in its last place, with
     * a swipe (and by themselves, [dashboardRotateSeconds]). Off: only those that fit show, as before.
     */
    var dashboardTakeTurns: Boolean
        get() = prefs.getBoolean("dashboard_take_turns", false)
        set(v) = prefs.edit { putBoolean("dashboard_take_turns", v) }

    /**
     * The dashboard's media card hides its buttons after a few seconds while music plays; a touch, the
     * knob or a new track brings them back. Not while driving. Off: they're always there, as before.
     */
    var mediaCardButtonsSink: Boolean
        get() = prefs.getBoolean("media_card_buttons_sink", false)
        set(v) = prefs.edit { putBoolean("media_card_buttons_sink", v) }

    /** Seconds before the cards taking turns change by themselves; 0: only with a swipe. */
    var dashboardRotateSeconds: Int
        get() = prefs.getInt("dashboard_rotate_seconds", 0).let { if (it <= 0) 0 else it.coerceIn(3, 600) }
        set(v) = prefs.edit { putInt("dashboard_rotate_seconds", v) }

    /** The clock card's style: [net.prototux.aare.faces.FaceStore.PLAIN_CLOCK] or one of the bundled designs. */
    var clockFace: String
        get() = prefs.getString("clock_face", null) ?: net.prototux.aare.faces.FaceStore.PLAIN_CLOCK
        set(v) = prefs.edit { putString("clock_face", v) }

    /**
     * The dashboard layouts made in the layout editor, per remembered head unit (`DashLayoutStore`
     * as JSON). Without one, a head unit gets the automatic layout from [dashboardCards].
     */
    var dashboardLayouts: String?
        get() = prefs.getString("dashboard_layouts", null)
        set(v) = prefs.edit { putString("dashboard_layouts", v) }

    /**
     * The layout switch shows a shelf of the layouts and tries each one on the dashboard (the default);
     * false switches straight to the next one and names it for a moment.
     */
    var dashboardLayoutPreview: Boolean
        get() = prefs.getBoolean("dashboard_layout_preview", true)
        set(v) = prefs.edit { putBoolean("dashboard_layout_preview", v) }

    /**
     * Holding the knob on the dashboard is the layout switch (`DashboardKnobPress`). Off by default: a
     * short press then acts as the knob is let go, and no longer as it goes down.
     */
    var dashboardLayoutHold: Boolean
        get() = prefs.getBoolean("dashboard_layout_hold", false)
        set(v) = prefs.edit { putBoolean("dashboard_layout_hold", v) }

    /**
     * The dashboard follows the layouts made in the layout editor (true) or always the automatic one (false).
     * Unset (before this switch existed): custom when a car already has a chosen layout.
     */
    var dashboardCustom: Boolean
        get() = if (prefs.contains("dashboard_custom")) prefs.getBoolean("dashboard_custom", false)
            else net.prototux.aare.ui.car.DashLayoutStore.fromJson(dashboardLayouts).hasActiveLayout()
        set(v) = prefs.edit { putBoolean("dashboard_custom", v) }

    /** Car screen colors: follow the car's day/night signal ([THEME_AUTO]), or always [THEME_DARK] / [THEME_LIGHT]. */
    var carTheme: String
        get() = prefs.getString("car_theme", THEME_AUTO) ?: THEME_AUTO
        set(v) = prefs.edit { putString("car_theme", v) }

    /**
     * Where [THEME_AUTO] takes night mode from: the car's own day/night signal ([NIGHT_SOURCE_CAR],
     * the default) or the phone's ambient light sensor ([NIGHT_SOURCE_LIGHT_SENSOR], with
     * hysteresis — see `LightNightDecider`). Has no effect with [THEME_DARK] or [THEME_LIGHT].
     */
    var nightSource: String
        get() = prefs.getString("night_source", NIGHT_SOURCE_CAR) ?: NIGHT_SOURCE_CAR
        set(v) = prefs.edit { putString("night_source", v) }

    /**
     * Send navigation prompts spoken through AARE's voice engine to the car's guidance channel
     * (needs AARE chosen as the phone's voice engine). Independent of [carAudio].
     */
    var carVoice: Boolean
        get() = prefs.getBoolean("car_voice", true)
        set(v) = prefs.edit { putBoolean("car_voice", v) }

    /** The engine AARE's voice engine speaks with (package name), or null for the best installed. */
    var voiceEngine: String?
        get() = prefs.getString("voice_engine", null)
        set(v) = prefs.edit { if (v == null) remove("voice_engine") else putString("voice_engine", v) }

    /** What AARE speaks with cars, unless the car has its own choice (KnownHeadUnits.protocol). */
    var protocol: CarProtocol
        get() = CarProtocol.byId(prefs.getString("protocol", null)) ?: CarProtocol.AAP
        set(v) = prefs.edit { putString("protocol", v.id) }

    /** Where the phone's sound plays during a drive, unless the car has its own choice (KnownHeadUnits.soundOutput). */
    var soundOutput: SoundOutput
        get() = SoundOutput.byId(prefs.getString("sound_output", null)) ?: SoundOutput.CAR
        set(v) = prefs.edit { putString("sound_output", v.id) }

    /** Stream phone audio to the car (needs the screen-capture consent for audio). Only with [soundOutput] through the car. */
    var carAudio: Boolean
        get() = prefs.getBoolean(CAR_AUDIO_KEY, true)
        set(v) = prefs.edit { putBoolean(CAR_AUDIO_KEY, v) }

    /**
     * Phone media volume at 0 while the car plays a screen-capture copy of its sound (see PhoneMute).
     * Off by default: most users capture with root or Shizuku, which don't leave the phone playing too.
     */
    var mutePhoneWhileCapturing: Boolean
        get() = prefs.getBoolean("mute_phone_capturing", false)
        set(v) = prefs.edit { putBoolean("mute_phone_capturing", v) }

    /**
     * Let the user share "A single app" when giving the screen-capture consent for car audio, so
     * Android doesn't mute notifications as it does while the entire screen is shared. Off by default:
     * asks for the entire screen, which the phone screen in the car needs.
     */
    var keepNotificationsWhileCapturing: Boolean
        get() = prefs.getBoolean("keep_notifications_capturing", false)
        set(v) = prefs.edit { putBoolean("keep_notifications_capturing", v) }

    /**
     * Car audio at full volume: the loop back AARE records from gets full volume while it records,
     * as Android Auto sends, and the car sets the level. Off: the phone's media volume applies
     * (at its default, some 30 dB below full). Audio policy capture only. Off by default.
     */
    var carAudioFullVolume: Boolean
        get() = prefs.getBoolean("car_audio_full_volume", false)
        set(v) = prefs.edit { putBoolean("car_audio_full_volume", v) }

    /**
     * A session recorded at full volume and hasn't closed cleanly since: the loop back may still be
     * at full volume (AARE or its helper killed while recording), so the next capture puts it back.
     */
    var carAudioFullVolumeLeft: Boolean
        get() = prefs.getBoolean("car_audio_full_volume_left", false)
        set(v) = prefs.edit { putBoolean("car_audio_full_volume_left", v) }

    /**
     * The phone's own Bluetooth MAC, for the car's in-session pairing handshake. Android hides it
     * from apps on most devices, and some head units withhold the projected screen until they know
     * which phone is connected, so the user can set it (Settings > About phone > Status). Empty: try
     * to read it, else skip.
     */
    var phoneBluetoothAddress: String
        get() = prefs.getString("phone_bt_address", "") ?: ""
        set(v) = prefs.edit { putString("phone_bt_address", v) }

    /**
     * The car's microphone for the phone's own apps while connected (audio/CarMicForApps): voice
     * typing, voice recorders and voice messages hear the car instead of the phone. Needs Shizuku
     * on Android 10+; calls keep their own microphone. Off: they record from the phone's mic.
     */
    var carMicForPhoneApps: Boolean
        // On unless the user turned it off: it only works where root or Shizuku does (owner's choice, 2.0).
        get() = prefs.getBoolean("car_mic_for_phone_apps", true)
        set(v) = prefs.edit { putBoolean("car_mic_for_phone_apps", v) }

    /**
     * When the car's Bluetooth answers AARE's pairing request and the phone isn't paired with it,
     * pair with that car (and only it) through Shizuku instead of Android's dialog, accepting only
     * the passkey the car sent over Android Auto (PairingCheck, BluetoothAutoPair). Android 12+. Off by default.
     */
    var autoPairCarBluetooth: Boolean
        get() = prefs.getBoolean("auto_pair_car_bluetooth", false)
        set(v) = prefs.edit { putBoolean("auto_pair_car_bluetooth", v) }
    /**
     * The user allowed root, for the whole app (see Root). It was root_audio, which only the car
     * audio screen set: still read until the first write, which drops it.
     */
    var rootAllowed: Boolean
        get() = prefs.getBoolean("root_allowed", prefs.getBoolean("root_audio", false))
        set(v) = prefs.edit { putBoolean("root_allowed", v); remove("root_audio") }
    /**
     * Settles, once, the defaults that differ between a new install and an update (AareApp). Full
     * volume to the car is on for a new install only: an update that suddenly played much louder at
     * the next drive would be a hazard, so an existing install keeps what it had.
     */
    fun settleDefaults() {
        if (prefs.contains("defaults_settled")) return
        val fresh = prefs.all.isEmpty()
        prefs.edit {
            if (!prefs.contains("car_audio_full_volume")) putBoolean("car_audio_full_volume", fresh)
            putBoolean("defaults_settled", true)
        }
    }

    /** Car audio methods this phone refused at drives, and why (CaptureStatus): cleared when one works again. */
    var captureRefusals: Map<CaptureMethod, net.prototux.aare.audio.CaptureStatus.Refusal>
        get() = net.prototux.aare.audio.CaptureStatus.decode(prefs.getString("capture_refusals", null))
        set(v) = prefs.edit { if (v.isEmpty()) remove("capture_refusals") else putString("capture_refusals", net.prototux.aare.audio.CaptureStatus.encode(v)) }
    /** The car audio capture method the user forced (it never falls back), or null for automatic. */
    var forcedCaptureMethod: CaptureMethod?
        get() = prefs.getString(CAPTURE_METHOD_KEY, null)?.let { name -> CaptureMethod.entries.firstOrNull { it.name == name } }
        set(v) = prefs.edit { if (v == null) remove(CAPTURE_METHOD_KEY) else putString(CAPTURE_METHOD_KEY, v.name) }

    /**
     * Package of the assistant the steering-wheel voice button opens (a car app such as Lapin, or a
     * phone assistant); null = follow the phone's default digital assistant.
     */
    var assistantPackage: String?
        get() = prefs.getString("assistant_pkg", null)
        set(v) = prefs.edit { if (v == null) remove("assistant_pkg") else putString("assistant_pkg", v) }

    /**
     * For an assistant without a car app: show its voice UI on the car screen (through the same
     * launcher as standalone apps) instead of opening it on the phone, while parked or in passenger
     * mode. Off by default (today's behaviour); needs root or Shizuku, checked separately
     * ([net.prototux.aare.privileged.PrivilegedState.appLauncher]).
     */
    var assistantOnCarScreen: Boolean
        get() = prefs.getBoolean("assistant_on_car_screen", false)
        set(v) = prefs.edit { putBoolean("assistant_on_car_screen", v) }

    /**
     * How the driver stops the assistant ([ASSISTANT_STOP_VOICE_BUTTON], the default: the voice button
     * turns into a stop button while the assistant is on; [ASSISTANT_STOP_RED_RESTART]: a big red stop
     * on the assistant bar, the voice button asks again; [ASSISTANT_STOP_RED_STOP]: the red stop, and
     * the voice button stops too). The steering wheel's voice key does what the voice button does.
     */
    var assistantStopStyle: String
        get() = prefs.getString("assistant_stop", ASSISTANT_STOP_VOICE_BUTTON) ?: ASSISTANT_STOP_VOICE_BUTTON
        set(v) = prefs.edit { putString("assistant_stop", v) }

    /** Offer "Phone screen" in the car: the phone's own screen, for apps AARE can't host (Google Maps, Waze). */
    var phoneScreen: Boolean
        get() = prefs.getBoolean("phone_screen", false)
        set(v) = prefs.edit { putBoolean("phone_screen", v) }

    /**
     * Launch ordinary phone apps on the car screen (NewPipe, emulators, a browser…): an opt-in
     * convenience that needs root or Shizuku. These apps are not Android Auto apps; AARE mirrors
     * their normal phone UI and injects the car's touches, so by default they are paused while
     * driving (see [standaloneDrivingRules]).
     */
    var standaloneApps: Boolean
        get() = prefs.getBoolean("standalone_apps", false)
        set(v) = prefs.edit { putBoolean("standalone_apps", v) }

    /** Keep standalone apps active when Android links their display to the phone display. */
    var standaloneKeepScreenAwake: Boolean
        get() = prefs.getBoolean("standalone_keep_screen_awake", false)
        set(v) = prefs.edit { putBoolean("standalone_keep_screen_awake", v) }

    /**
     * Offer "Show video" on the car's media screen: the media app itself is launched on the car screen
     * (as [standaloneApps] are, so it needs them on and root or Shizuku), parked only.
     */
    var mediaVideo: Boolean
        get() = prefs.getBoolean("media_video", false)
        set(v) = prefs.edit { putBoolean("media_video", v) }

    /** The packages the user allows onto the car screen (see [standaloneApps]). */
    var standaloneAppPackages: Set<String>
        get() = prefs.getStringSet("standalone_app_pkgs", emptySet()) ?: emptySet()
        set(v) = prefs.edit { putStringSet("standalone_app_pkgs", HashSet(v)) }

    /**
     * What each launched app may do while driving, by package: parked only (also for a package with
     * no rule), audio only, or, for navigation apps only, navigation.
     */
    var standaloneDrivingRules: Map<String, StandaloneDrivingRule>
        get() = parseDrivingRules(prefs.getStringSet("standalone_driving_rules", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("standalone_driving_rules", formatDrivingRules(v)) }
    /** Show a web browser (a WebView) on the car screen. Off by default; paused while driving. */
    var browser: Boolean
        get() = prefs.getBoolean("browser", false)
        set(v) = prefs.edit { putBoolean("browser", v) }

    /**
     * What the now-playing screen shows besides the art: [VISUAL_OFF] or [VISUAL_SPECTRUM] (the
     * spectrum of the sound going to the car). Read only through here, so more visuals can join.
     */
    var nowPlayingVisual: String
        get() = prefs.getString("now_playing_visual", VISUAL_OFF) ?: VISUAL_OFF
        set(v) = prefs.edit { putString("now_playing_visual", v) }

    /** A corner button opens the visualizer on the whole car screen, with or without now playing's; while moving, only with [ignoreDriving] (passenger mode). */
    var visualizerFullScreen: Boolean
        get() = prefs.getBoolean("visualizer_full_screen", false)
        set(v) = prefs.edit { putBoolean("visualizer_full_screen", v) }

    /**
     * The visualizer's colors: [VISUAL_COLORS_SPECTRAL] (green, yellow, orange, red by height) or
     * [VISUAL_COLORS_SYSTEM] (the car theme's accent).
     */
    var visualizerColors: String
        get() = prefs.getString("visualizer_colors", VISUAL_COLORS_SPECTRAL) ?: VISUAL_COLORS_SPECTRAL
        set(v) = prefs.edit { putString("visualizer_colors", v) }

    /** [VISUAL_BARS_ROUNDED] or [VISUAL_BARS_SQUARE] corners (an older value reads as rounded). */
    var visualizerBars: String
        get() = if (prefs.getString("visualizer_bars", null) == VISUAL_BARS_SQUARE) VISUAL_BARS_SQUARE else VISUAL_BARS_ROUNDED
        set(v) = prefs.edit { putString("visualizer_bars", v) }

    /** How opaque the bars are, in percent ([VISUAL_OPACITY_MIN]..100). */
    var visualizerOpacityPct: Int
        get() = prefs.getInt("visualizer_opacity_pct", 100).coerceIn(VISUAL_OPACITY_MIN, 100)
        set(v) = prefs.edit { putInt("visualizer_opacity_pct", v.coerceIn(VISUAL_OPACITY_MIN, 100)) }

    /** The visualizer behind the dashboard's media card, apart from now playing's (unset: on when that is). */
    var visualizerOnCard: Boolean
        get() = prefs.getBoolean("visualizer_on_card", nowPlayingVisual != VISUAL_OFF)
        set(v) = prefs.edit { putBoolean("visualizer_on_card", v) }

    /** A peak mark over each bar that holds a moment, then falls. */
    var visualizerPeaks: Boolean
        get() = prefs.getBoolean("visualizer_peaks", true)
        set(v) = prefs.edit { putBoolean("visualizer_peaks", v) }

    /** How fast the bars fall: [VISUAL_FALL_SLOW], [VISUAL_FALL_NORMAL] or [VISUAL_FALL_FAST]. */
    var visualizerFall: String
        get() = prefs.getString("visualizer_fall", VISUAL_FALL_NORMAL) ?: VISUAL_FALL_NORMAL
        set(v) = prefs.edit { putString("visualizer_fall", v) }

    /** The album art, faded, behind now playing (as without a visualizer) and behind the full-screen visualizer. */
    var visualizerArtBackground: Boolean
        get() = prefs.getBoolean("visualizer_art_background", true)
        set(v) = prefs.edit { putBoolean("visualizer_art_background", v) }

    /** Any of the three visualizers on: now playing's, full screen or the dashboard card's. */
    val visualizerAnywhere: Boolean get() = nowPlayingVisual != VISUAL_OFF || visualizerFullScreen || visualizerOnCard

    /** How late the visualizer shows the sound, in ms, to match what the car plays; below 0, a little early. */
    var visualizerDelayMs: Int
        get() = prefs.getInt("visualizer_delay_ms", 0).coerceIn(VISUAL_DELAY_MIN_MS, VISUAL_DELAY_MAX_MS)
        set(v) = prefs.edit { putInt("visualizer_delay_ms", v.coerceIn(VISUAL_DELAY_MIN_MS, VISUAL_DELAY_MAX_MS)) }

    /** Show the Videos app on the car screen (the phone's videos, Jellyfin). Off by default; the picture is paused while driving. */
    var videos: Boolean
        get() = prefs.getBoolean("videos", false)
        set(v) = prefs.edit { putBoolean("videos", v) }

    /**
     * A playing video goes on in a small window over the car screen when it's left for another app.
     * Off: leaving it stops it and keeps its place, as before; the dashboard's Video card, which is put
     * there by hand, still takes it.
     */
    var videoSmallWindow: Boolean
        get() = prefs.getBoolean("video_small_window", false)
        set(v) = prefs.edit { putBoolean("video_small_window", v) }

    /** The Videos player's sound sync, in ms: positive plays the sound later against the picture, negative earlier. */
    var videoSyncMs: Int
        get() = prefs.getInt("video_sync_ms", 0)
        set(v) = prefs.edit { putInt("video_sync_ms", v) }

    /** How the picture fills the car screen: a [net.prototux.aare.player.VideoFit] id. */
    var videoFit: String
        get() = prefs.getString("video_fit", "fit") ?: "fit"
        set(v) = prefs.edit { putString("video_fit", v) }

    /** The Videos zoom, in percent of the fitted picture; 0 for just filling the screen. */
    var videoZoomPct: Int
        get() = prefs.getInt("video_zoom_pct", 0)
        set(v) = prefs.edit { putInt("video_zoom_pct", v) }

    /** Live TV channels watched last, newest first (Jellyfin ids, comma-separated). */
    var liveTvRecent: String
        get() = prefs.getString("live_tv_recent", "") ?: ""
        set(v) = prefs.edit { putString("live_tv_recent", v) }

    /** Jellyfin videos above this bitrate (kbps) are re-encoded by the server to fit; 0 plays every file as it is. */
    var jellyfinMaxKbps: Int
        get() = prefs.getInt("jellyfin_max_kbps", 4_000)
        set(v) = prefs.edit { putInt("jellyfin_max_kbps", v) }

    /** The Jellyfin server for the Videos app (an http(s) address), and the signed-in account (see JellyfinAccount). */
    var jellyfinServer: String?
        get() = prefs.getString("jellyfin_server", null)
        set(v) = prefs.edit { if (v == null) remove("jellyfin_server") else putString("jellyfin_server", v) }
    /** Allow plain http:// for the Jellyfin server on the home network only. Off by default. */
    var jellyfinAllowLanHttp: Boolean
        get() = prefs.getBoolean("jellyfin_allow_lan_http", false)
        set(v) = prefs.edit { putBoolean("jellyfin_allow_lan_http", v) }
    var jellyfinUserId: String?
        get() = prefs.getString("jellyfin_user_id", null)
        set(v) = prefs.edit { if (v == null) remove("jellyfin_user_id") else putString("jellyfin_user_id", v) }
    var jellyfinUserName: String?
        get() = prefs.getString("jellyfin_user_name", null)
        set(v) = prefs.edit { if (v == null) remove("jellyfin_user_name") else putString("jellyfin_user_name", v) }
    /** The access token Jellyfin gave at sign-in: never logged. */
    var jellyfinToken: String?
        get() = prefs.getString("jellyfin_token", null)
        set(v) = prefs.edit { if (v == null) remove("jellyfin_token") else putString("jellyfin_token", v) }

    /** The page the car browser opens. */
    var browserUrl: String
        get() = prefs.getString("browser_url", BROWSER_DEFAULT_URL) ?: BROWSER_DEFAULT_URL
        set(v) = prefs.edit { putString("browser_url", v) }
    /** Also show the car data (speed, sensors…) as an app on the car screen, for diagnostics. */
    var carDataApp: Boolean
        get() = prefs.getBoolean("car_data_app", false)
        set(v) = prefs.edit { putBoolean("car_data_app", v) }
    /**
     * Smart-home actions and tiles for the car screen (`home.HomeJson`'s versioned JSON), without
     * their secrets: the broker password and header values are in `home.HomeStore`'s own file.
     */
    var homeActions: String?
        get() = prefs.getString(HOME_ACTIONS_KEY, null)
        set(v) = prefs.edit { putString(HOME_ACTIONS_KEY, v) }
    /**
     * Read an OBD2 adapter (ELM327 over Bluetooth, paired in the phone's settings) while the car is
     * connected, for engine data the head unit doesn't send. Read only. Off by default.
     */
    var obdAdapter: Boolean
        get() = prefs.getBoolean("obd_adapter", false)
        set(v) = prefs.edit { putBoolean("obd_adapter", v) }
    /** The adapter the user picked (Bluetooth address); null: any paired device clearly named as one. */
    var obdAdapterAddress: String?
        get() = prefs.getString("obd_adapter_address", null)
        set(v) = prefs.edit { if (v == null) remove("obd_adapter_address") else putString("obd_adapter_address", v) }
    /** The Bluetooth LE knob the user paired (knob.BleKnob), by address; null: none. */
    var bleKnobAddress: String?
        get() = prefs.getString("ble_knob_address", null)
        set(v) = prefs.edit {
            if (v != bleKnobAddress) remove("ble_knob_tilts") // another knob: not known yet
            if (v == null) remove("ble_knob_address") else putString("ble_knob_address", v)
        }
    /** That knob has tilted (sent a D-pad direction) at some time: known from its first turn in the next sessions. */
    var bleKnobTilts: Boolean
        get() = prefs.getBoolean("ble_knob_tilts", false)
        set(v) = prefs.edit { putBoolean("ble_knob_tilts", v) }
    /** That knob's name when it was paired, for the settings page. */
    var bleKnobName: String?
        get() = prefs.getString("ble_knob_name", null)
        set(v) = prefs.edit { if (v == null) remove("ble_knob_name") else putString("ble_knob_name", v) }
    /** Debug builds: a pretend adapter instead of a real one, to try the Car data page without a car. */
    var obdSimulated: Boolean
        get() = prefs.getBoolean("obd_simulated", false)
        set(v) = prefs.edit { putBoolean("obd_simulated", v) }
    /** Where the user dragged the in-call bar on the car screen (px offset from the top centre). */
    var callBarOffsetX: Float
        get() = prefs.getFloat("call_bar_x", 0f)
        set(v) = prefs.edit { putFloat("call_bar_x", v) }
    var callBarOffsetY: Float
        get() = prefs.getFloat("call_bar_y", 0f)
        set(v) = prefs.edit { putFloat("call_bar_y", v) }

    /**
     * When a drive starts, Shizuku or root starts the location bridge (LocationBridgeService), so car
     * apps that only have the location while in use get the position although AARE started by
     * itself. On by default: it only acts where Shizuku or root is allowed.
     */
    var locationForCarApps: Boolean
        get() = prefs.getBoolean("location_for_car_apps", true)
        set(v) = prefs.edit { putBoolean("location_for_car_apps", v) }

    /** When a car connects, the phone's location goes on (with Shizuku or root). */
    var locationOnInCar: Boolean
        get() = prefs.getBoolean("location_on_in_car", false)
        set(v) = prefs.edit { putBoolean("location_on_in_car", v) }

    /** When the car goes, the phone's location goes off (with Shizuku or root). */
    var locationOffAfterCar: Boolean
        get() = prefs.getBoolean("location_off_after_car", false)
        set(v) = prefs.edit { putBoolean("location_off_after_car", v) }

    /** With [locationOffAfterCar]: off even when it was already on as the car connected. */
    var locationOffAlways: Boolean
        get() = prefs.getBoolean("location_off_always", false)
        set(v) = prefs.edit { putBoolean("location_off_always", v) }

    /** While connected, the car's GPS becomes the phone's location (needs AARE as mock location app). */
    var carGpsForPhone: Boolean
        get() = prefs.getBoolean("car_gps", true)
        set(v) = prefs.edit { putBoolean("car_gps", v) }

    /** Start the last media app playing when the car connects. */
    var resumeMedia: Boolean
        get() = prefs.getBoolean("resume_media", false)
        set(v) = prefs.edit { putBoolean("resume_media", v) }

    /**
     * Pause what plays while a phone app records (a voice message, an assistant listening), and
     * play it on once the app is done. Off by default.
     */
    var pauseWhileRecording: Boolean
        get() = prefs.getBoolean("pause_while_recording", false)
        set(v) = prefs.edit { putBoolean("pause_while_recording", v) }

    /**
     * Pause what plays while a car app has the car's mic (an assistant listening), and play it on
     * once the mic stays closed. Off by default.
     */
    var pauseForCarMic: Boolean
        get() = prefs.getBoolean("pause_for_car_mic", false)
        set(v) = prefs.edit { putBoolean("pause_for_car_mic", v) }

    /**
     * A soft chime in the car when a car app (an assistant) starts and stops listening on the car's
     * mic (`ListenTones`). Off by default: it uses the car's voice channel, and asks for the sound.
     */
    var listenChime: Boolean
        get() = prefs.getBoolean("listen_chime", false)
        set(v) = prefs.edit { putBoolean("listen_chime", v) }

    /**
     * Pause the music while an app without a media browser plays (an app reading aloud, an
     * assistant answering), and play it again 2 s after it stops. Off by default.
     */
    var pauseWhileAppTalks: Boolean
        get() = prefs.getBoolean("pause_while_app_talks", false)
        set(v) = prefs.edit { putBoolean("pause_while_app_talks", v) }

    /** Show incoming messages as banners on the car screen. */
    var messageBanners: Boolean
        get() = prefs.getBoolean("message_banners", true)
        set(v) = prefs.edit { putBoolean("message_banners", v) }

    /** Also show messages from group conversations. */
    var groupMessages: Boolean
        get() = prefs.getBoolean("group_messages", true)
        set(v) = prefs.edit { putBoolean("group_messages", v) }

    /** Messaging apps (packages) whose messages don't show in the car. */
    var mutedMessageApps: Set<String>
        get() = prefs.getStringSet("muted_message_apps", emptySet()).orEmpty()
        set(v) = prefs.edit { putStringSet("muted_message_apps", HashSet(v)) }

    /** Do Not Disturb (priority only) while connected to the car. */
    var dndWhileDriving: Boolean
        get() = prefs.getBoolean("dnd_driving", false)
        set(v) = prefs.edit { putBoolean("dnd_driving", v) }

    /** Answer people who write while connected, once per conversation per drive. */
    var autoReply: Boolean
        get() = prefs.getBoolean("auto_reply", false)
        set(v) = prefs.edit { putBoolean("auto_reply", v) }

    /** The default is resolved on read and never stored, so it follows the phone's language. */
    var autoReplyText: String
        get() = prefs.getString("auto_reply_text", null)?.takeIf { it.isNotBlank() } ?: appContext.getString(R.string.msg_autoreply_default)
        set(v) = prefs.edit { putString("auto_reply_text", v) }

    /**
     * Reply to a message by voice from the car screen, while driving too (notify/VoiceDictation):
     * the phone's speech recognizer listens (the car's microphone with [carMicForPhoneApps] on),
     * the text is read back and sent on Send or a spoken "yes". Off by default.
     */
    var voiceReply: Boolean
        get() = prefs.getBoolean("voice_reply", false)
        set(v) = prefs.edit { putBoolean("voice_reply", v) }

    /** Read incoming messages aloud as they arrive. */
    var readMessagesAloud: Boolean
        get() = prefs.getBoolean("read_messages", false)
        set(v) = prefs.edit { putBoolean("read_messages", v) }

    /** Cars AARE connected to: name to the last connection time (ms). */
    val knownCars: Map<String, Long>
        get() = prefs.getStringSet("known_cars", emptySet()).orEmpty().mapNotNull { e ->
            val i = e.lastIndexOf('\t')
            if (i <= 0) null else e.substring(0, i) to (e.substring(i + 1).toLongOrNull() ?: 0L)
        }.toMap()

    fun rememberCar(name: String) {
        if (name.isBlank()) return
        val cars = knownCars + (name to System.currentTimeMillis())
        prefs.edit { putStringSet("known_cars", cars.map { (n, t) -> "$n\t$t" }.toSet()) }
    }

    /** Also forgets who its head unit said it was (KnownHeadUnits) and its dashboard layouts. */
    fun forgetCar(name: String) {
        val layouts = net.prototux.aare.ui.car.DashLayoutStore.fromJson(dashboardLayouts)
        val kept = layouts.forgetCar(name)
        prefs.edit {
            putStringSet("known_cars", (knownCars - name).map { (n, t) -> "$n\t$t" }.toSet())
            // Layouts from a newer AARE read as none here: left alone (kept is the same store then).
            if (kept !== layouts) putString("dashboard_layouts", kept.toJson())
        }
        // The pictures only its layouts used go too (kept is a store this AARE reads whole).
        if (kept !== layouts) kotlin.concurrent.thread { net.prototux.aare.ui.car.CardImages.prune(appContext, kept.imageIds()) }
        KnownHeadUnits(appContext).forgetCar(name)
    }

    /** Last navigation and media apps used, restored on the next connection. */
    var lastNavApp: String?
        get() = prefs.getString("last_nav", null)
        set(v) = prefs.edit { putString("last_nav", v) }
    var lastMediaApp: String?
        get() = prefs.getString("last_media", null)
        set(v) = prefs.edit { putString("last_media", v) }

    /**
     * The rail's status widgets, in order: ids from `RailWidget` (ui.car). Default: today's rail
     * (the clock, the phone's battery, the weather); kept as raw ids here, not the enum, so this
     * file doesn't depend on the UI layer.
     */
    var railWidgets: List<String>
        get() = prefs.getString("rail_widgets", null)?.split(',')?.filter { it.isNotBlank() } ?: listOf("clock", "battery", "weather")
        set(v) = prefs.edit { putString("rail_widgets", v.joinToString(",")) }

    /** The buttons at the driver's end of the rail, the one in the corner first: ids from `RailEndButton` (ui.car). */
    var railButtons: List<String>
        get() = prefs.getString("rail_buttons", null)?.split(',')?.filter { it.isNotBlank() } ?: listOf("mic", "apps")
        set(v) = prefs.edit { putString("rail_buttons", v.joinToString(",")) }

    /** The car launcher's order: app keys (package names, or the built-in apps' ids), first first. */
    var appOrder: List<String>
        get() = prefs.getString("app_order", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        set(v) = prefs.edit { putString("app_order", v.joinToString("\n")) }

    /** The rail's chosen apps, in order (keys as [appOrder]'s). Empty: the rail's built-in set. */
    var railApps: List<String>
        get() = prefs.getString("rail_apps", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        set(v) = prefs.edit { putString("rail_apps", v.joinToString("\n")) }

    /** A narrower rail, with smaller icons and tighter spacing. */
    var compactRail: Boolean
        get() = prefs.getBoolean("compact_rail", false)
        set(v) = prefs.edit { putBoolean("compact_rail", v) }

    /** The space between the rail's apps in dp, or null for the standard one. */
    var railSpacing: Int?
        get() = if (prefs.contains("rail_spacing")) prefs.getInt("rail_spacing", 0) else null
        set(v) = prefs.edit { if (v == null) remove("rail_spacing") else putInt("rail_spacing", v) }

    /** Runtime permissions setup has asked for at least once, to tell a dismissed dialog from a refusal for good. */
    var requestedPermissions: Set<String>
        get() = prefs.getStringSet("requested_permissions", emptySet()) ?: emptySet()
        set(v) = prefs.edit { putStringSet("requested_permissions", v) }

    /** Apps hidden from the car launcher. */
    var hiddenApps: Set<String>
        get() = prefs.getStringSet("hidden_apps", emptySet()) ?: emptySet()
        set(v) = prefs.edit { putStringSet("hidden_apps", v) }

    /**
     * Keys AARE has seen from a car, code to a readable name (`KeyEvent.keyCodeToString`), for
     * the "Car buttons" chooser. Recorded as they arrive (`rememberCarKey`); never removed, so a
     * button pressed once on an earlier car still has a row (harmless if that car is gone).
     */
    var carKeysSeen: Map<Int, String>
        get() = CarKeyMapCodec.decode(prefs.getStringSet("car_keys_seen", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("car_keys_seen", CarKeyMapCodec.encode(v)) }

    fun rememberCarKey(code: Int, name: String) {
        val seen = carKeysSeen
        if (seen[code] == name) return
        carKeysSeen = seen + (code to name)
    }

    /**
     * User-chosen remaps: a car key code to a `CarKeyAction` id. A key with no entry here keeps
     * its normal behaviour (`SessionInput.onKey`).
     */
    var carKeyMap: Map<Int, String>
        get() = CarKeyMapCodec.decode(prefs.getStringSet("car_key_map", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("car_key_map", CarKeyMapCodec.encode(v)) }

    /** The same for holding the key (`KeyHolds`): no entry, and holding it does what it did before. */
    var carKeyHoldMap: Map<Int, String>
        get() = CarKeyMapCodec.decode(prefs.getStringSet("car_key_hold_map", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("car_key_hold_map", CarKeyMapCodec.encode(v)) }

    /** Stable random id sent to head units so they recognise this phone. */
    val instanceId: String
        get() = prefs.getString("instance_id", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("instance_id", it) } }

    /**
     * Replace the downloaded certificate when a newer one is published (see CertificateUpdates).
     * Off by default: it means a daily request to a third-party repository.
     */
    var certAutoUpdate: Boolean
        get() = prefs.getBoolean("cert_auto_update", false)
        set(v) = prefs.edit { putBoolean("cert_auto_update", v) }

    // Certificate-update state (see CertificateUpdates): when the repository was last asked, and
    // the expiry warning already notified and the one dismissed, as "name|expired" keys.
    var certUpdateLastCheckMs: Long
        get() = prefs.getLong("cert_update_last_check_ms", 0)
        set(v) = prefs.edit { putLong("cert_update_last_check_ms", v) }
    var certExpiryNotified: String?
        get() = prefs.getString("cert_expiry_notified", null)
        set(v) = prefs.edit { putString("cert_expiry_notified", v) }
    var certExpiryDismissed: String?
        get() = prefs.getString("cert_expiry_dismissed", null)
        set(v) = prefs.edit { putString("cert_expiry_dismissed", v) }

    /** Index of the certificate to offer first (rotates after a head unit rejects one). */
    var certificateIndex: Int
        get() = prefs.getInt("cert_index", 0)
        set(v) = prefs.edit { putInt("cert_index", v) }

    /** The head unit connected last, by its KnownHeadUnits key: the one the "Car quirks" page is for. */
    var lastHeadUnit: String?
        get() = prefs.getString("last_head_unit", null)
        set(v) = prefs.edit { putString("last_head_unit", v) }

    /** "Don't show again" on the Android 6/7 notice (MainActivity). OK alone shows it again next launch. */
    var oldAndroidNoticeDismissed: Boolean
        get() = prefs.getBoolean("old_android_notice_dismissed", false)
        set(v) = prefs.edit { putBoolean("old_android_notice_dismissed", v) }

    /** The same for the legacy version's notice: that it is best effort. */
    var legacyNoticeDismissed: Boolean
        get() = prefs.getBoolean("legacy_notice_dismissed", false)
        set(v) = prefs.edit { putBoolean("legacy_notice_dismissed", v) }

    companion object {
        const val BROWSER_DEFAULT_URL = "https://duckduckgo.com/"
        const val HOME_ACTIONS_KEY = "home_actions"
        const val WIRELESS_KEY = "wireless"
        const val CAR_AUDIO_KEY = "car_audio"
        const val CAPTURE_METHOD_KEY = "capture_method"
        const val RAIL_AUTO = "auto"
        const val RAIL_LEFT = "left"
        const val RAIL_RIGHT = "right"
        const val RAIL_BOTTOM = "bottom"
        const val ASSISTANT_STOP_VOICE_BUTTON = "voice_button"
        const val ASSISTANT_STOP_RED_RESTART = "red_restart"
        const val ASSISTANT_STOP_RED_STOP = "red_stop"
        const val THEME_AUTO = "auto"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val CHROME_AUTO = "auto"
        const val CHROME_SHOW = "show"
        const val CHROME_HIDE = "hide"
        const val NIGHT_SOURCE_CAR = "car"
        const val NIGHT_SOURCE_LIGHT_SENSOR = "light_sensor"
        const val WALLPAPER_CUSTOM = "custom"
        /** The user's wallpaper photo, in the app's files. */
        const val WALLPAPER_FILE = "wallpaper.jpg"
        const val VISUAL_OFF = "off"
        const val VISUAL_SPECTRUM = "spectrum"
        const val VISUAL_COLORS_SPECTRAL = "spectral"
        const val VISUAL_COLORS_SYSTEM = "system"
        const val VISUAL_BARS_ROUNDED = "rounded"
        const val VISUAL_BARS_SQUARE = "square"
        const val VISUAL_OPACITY_MIN = 30
        const val VISUAL_FALL_SLOW = "slow"
        const val VISUAL_FALL_NORMAL = "normal"
        const val VISUAL_FALL_FAST = "fast"
        /** Early by at most this much: the playhead stays ~150 ms behind the newest capture, so it's there to show. */
        const val VISUAL_DELAY_MIN_MS = -50
        const val VISUAL_DELAY_MAX_MS = 200
        const val VISUAL_DELAY_STEP_MS = 10
    }

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)

    /** Every entry backing a setting, for [SettingsBackup.export] to filter and turn into JSON. */
    val all: Map<String, Any?> get() = prefs.all

    /**
     * Writes [values] (SettingsBackup.Imported.values: allowed keys with the types their getters
     * read, already checked) over the current settings. Existing keys not
     * in [values] are left alone: an older export (fewer settings than this version knows about)
     * only replaces what it has, it doesn't reset the rest to their defaults.
     */
    fun restore(values: Map<String, Any>) {
        prefs.edit {
            // SettingsBackup.import already leaves these out; a second check where they'd be written.
            for ((key, value) in values) if (key !in SettingsBackup.BLOCKED) when (value) {
                is String -> putString(key, value)
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is Float -> putFloat(key, value)
                is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
    }
}
