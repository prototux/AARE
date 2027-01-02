package net.prototux.aare

import java.io.InputStream
import org.json.JSONArray
import org.json.JSONObject
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.ReadTheme
import net.prototux.aare.ui.theme.ThemeException
import net.prototux.aare.ui.theme.ThemeFile
import net.prototux.aare.ui.theme.ThemeFolder

/**
 * AARE's settings ([Settings]' SharedPreferences) as JSON, for exporting to a file and
 * importing it back. Pure mapping, with no SharedPreferences or Context of its own, so it's
 * tested directly; MainActivity does the actual file picking (SAF) and overwrite confirmation.
 *
 * Only the keys in [ALLOWED] move, each with the SharedPreferences type Settings reads it
 * with. A file is not trusted: an entry with another key or another type is skipped, because
 * writing an Int where Settings calls getBoolean would throw ClassCastException on every launch.
 *
 * Each entry keeps its type tagged explicitly, because the exported JSON text has no
 * int/long/float distinction of its own: re-parsing `"180"` without a tag wouldn't say whether it
 * came from `putInt` or `putLong`.
 *
 * The user's own themes go with them, each as the theme file it is ([ThemeFile]), by its id.
 */
object SettingsBackup {
    const val FORMAT_VERSION = 1

    /** Larger than any real export, with the pictures of own themes; anything bigger isn't one, so it isn't read into memory. */
    const val MAX_FILE_BYTES = 8 * 1024 * 1024

    enum class Type(val tag: String) { STRING("s"), BOOLEAN("b"), INT("i"), LONG("l"), FLOAT("f"), STRING_SET("set") }

    /**
     * The settings that may be exported and imported, with the type Settings reads each one
     * with. A new setting stays out until it's added here: before adding one,
     * check it isn't in [BLOCKED], device-specific, or a secret (home-automation servers, MQTT
     * hosts and users, tokens and passwords never go in a file the user may share).
     */
    val ALLOWED: Map<String, Type> = mapOf(
        "verbose_protocol_log" to Type.BOOLEAN,
        "wireless" to Type.BOOLEAN,
        "check_updates" to Type.BOOLEAN,
        "max_video_height" to Type.INT,
        "prefer_60fps" to Type.BOOLEAN,
        "force_h264" to Type.BOOLEAN,
        "expert_settings" to Type.BOOLEAN,
        "software_h264_encoder" to Type.BOOLEAN,
        "constant_bitrate_video" to Type.BOOLEAN,
        "calls_on_phone_speaker" to Type.BOOLEAN,
        "resume_after_call" to Type.BOOLEAN,
        "calls_to_car" to Type.BOOLEAN,
        "bluetooth_on_in_car" to Type.BOOLEAN,
        "bluetooth_off_after_car" to Type.BOOLEAN,
        "rail_position" to Type.STRING,
        "rail_right" to Type.BOOLEAN, // before rail_position; Settings still reads it when that's unset
        "style_theme" to Type.STRING,
        "style_layout" to Type.STRING,
        "car_style" to Type.STRING, // before style_theme/style_layout, same
        "style_accent" to Type.STRING,
        "car_themes" to Type.STRING_SET, // by the car's name, as in dashboard_layouts
        "show_weather" to Type.BOOLEAN,
        "wallpaper" to Type.STRING,
        "dark_bar" to Type.BOOLEAN,
        // The hidden bar and where its button was dragged: how the screen looks, nothing more.
        "hide_bar" to Type.BOOLEAN,
        "bar_button_x" to Type.FLOAT,
        "bar_button_y" to Type.FLOAT,
        "dashboard_cards" to Type.STRING,
        "dashboard_custom" to Type.BOOLEAN, // automatic or the layouts above
        "dashboard_layout_preview" to Type.BOOLEAN, // the layout switch previews each layout
        "dashboard_layout_hold" to Type.BOOLEAN, // holding the knob on the dashboard switches layouts
        "dashboard_layouts" to Type.STRING, // the personalized layouts, per head unit (its name and screen size, nothing secret)
        "dashboard_take_turns" to Type.BOOLEAN,
        "dashboard_rotate_seconds" to Type.INT,
        "media_card_buttons_sink" to Type.BOOLEAN,
        "clock_face" to Type.STRING,
        "dashboard_media_first" to Type.BOOLEAN, // before dashboard_cards, same
        "show_calendar" to Type.BOOLEAN, // before dashboard_cards, same
        "car_theme" to Type.STRING,
        "car_voice" to Type.BOOLEAN,
        "voice_engine" to Type.STRING,
        "car_audio" to Type.BOOLEAN,
        "sound_output" to Type.STRING,
        "protocol" to Type.STRING,
        "car_audio_full_volume" to Type.BOOLEAN,
        "mute_phone_capturing" to Type.BOOLEAN,
        "keep_notifications_capturing" to Type.BOOLEAN,
        "assistant_pkg" to Type.STRING,
        "assistant_stop" to Type.STRING,
        "phone_screen" to Type.BOOLEAN,
        "standalone_keep_screen_awake" to Type.BOOLEAN,
        "standalone_app_pkgs" to Type.STRING_SET,
        "browser" to Type.BOOLEAN,
        "browser_url" to Type.STRING,
        "videos" to Type.BOOLEAN,
        "video_small_window" to Type.BOOLEAN,
        "video_sync_ms" to Type.INT,
        "video_fit" to Type.STRING,
        "video_zoom_pct" to Type.INT,
        "jellyfin_max_kbps" to Type.INT,
        "car_data_app" to Type.BOOLEAN,
        "call_bar_x" to Type.FLOAT,
        "call_bar_y" to Type.FLOAT,
        "car_gps" to Type.BOOLEAN,
        // Only acts through Shizuku or root, which a file can't allow; on is the default.
        "location_for_car_apps" to Type.BOOLEAN,
        "resume_media" to Type.BOOLEAN,
        "pause_while_recording" to Type.BOOLEAN,
        "pause_for_car_mic" to Type.BOOLEAN,
        "listen_chime" to Type.BOOLEAN,
        "pause_while_app_talks" to Type.BOOLEAN,
        "message_banners" to Type.BOOLEAN,
        "group_messages" to Type.BOOLEAN,
        "muted_message_apps" to Type.STRING_SET,
        "notice_apps" to Type.STRING_SET,
        "dnd_driving" to Type.BOOLEAN,
        "auto_reply" to Type.BOOLEAN,
        "auto_reply_text" to Type.STRING,
        "read_messages" to Type.BOOLEAN,
        "voice_reply" to Type.BOOLEAN,
        "last_nav" to Type.STRING,
        "last_media" to Type.STRING,
        "app_order" to Type.STRING,
        "app_list_style" to Type.STRING,
        "app_list_look" to Type.STRING,
        "hidden_apps" to Type.STRING_SET,
        "rail_apps" to Type.STRING,
        "compact_rail" to Type.BOOLEAN,
        "rail_widgets" to Type.STRING,
        "rail_buttons" to Type.STRING,
        "split_screen" to Type.BOOLEAN,
        "car_text_size" to Type.STRING,
        "car_control_size" to Type.STRING,
        "car_chrome" to Type.STRING,
        "night_source" to Type.STRING,
        "dashboard_map_big" to Type.BOOLEAN,
        "calendar_agenda_count" to Type.INT,
        "car_key_map" to Type.STRING_SET,
        "car_key_hold_map" to Type.STRING_SET,
        "rail_spacing" to Type.INT,
        "map_card_bottom_inset" to Type.INT,
        "builtin_car_fixes" to Type.BOOLEAN,
        "wireless_compatibility" to Type.STRING,
        "obd_adapter" to Type.BOOLEAN,
        // Cars by the name they have in the car list, as in dashboard_layouts: no address.
        "reconnect_after_goodbye" to Type.STRING_SET,
        "reconnect_known_cars" to Type.STRING_SET,
        // The visualizer: where it shows and how it looks.
        "now_playing_visual" to Type.STRING,
        "visualizer_full_screen" to Type.BOOLEAN,
        "visualizer_colors" to Type.STRING,
        "visualizer_bars" to Type.STRING,
        "visualizer_opacity_pct" to Type.INT,
        "visualizer_on_card" to Type.BOOLEAN,
        "visualizer_peaks" to Type.BOOLEAN,
        "visualizer_fall" to Type.STRING,
        "visualizer_art_background" to Type.BOOLEAN,
        "visualizer_delay_ms" to Type.INT,
    )

    /**
     * Settings that are never exported or imported, even though they're ordinary settings: each
     * one opens AARE to the network or another app, or skips a safety check or a consent, so it
     * must be switched on by hand on this phone, never by a file. Not in [ALLOWED]; listed here so
     * that stays deliberate (a test checks the two never overlap).
     */
    val BLOCKED: Set<String> = setOf(
        "hu_server", // developer head unit server, unauthenticated
        "hu_server_lan", // the same server on the network (TCP 5277, no authentication)
        "hu_server_lan_once",
        "head_unit_server_mirror", // the phone's screen to an unauthenticated server peer
        "hu_server_localhost", // the server to any app on the phone
        "ignore_driving", // passenger mode: lifts the driving restrictions
        "root_allowed", // root for the whole app, granted by su on this phone
        "root_audio", // the same, before 2.0 (granted in the audio settings)
        "capture_method", // a forced car audio method: what works depends on this phone
        "capture_refusals", // what this phone refused at drives
        "standalone_apps", // phone apps on the car screen through root or Shizuku, behind a warning
        "assistant_links", // lets another app act on the car
        "assistant_on_car_screen", // the next five work through root or Shizuku
        "media_video",
        "car_mic_for_phone_apps",
        "auto_pair_car_bluetooth",
        "location_on_in_car", // switches the phone's location through Shizuku or root
        "location_off_after_car", // same
        "location_off_always",
        "companion_wifi_shizuku",
        "wpp_over_tcp", // keeps the cars' Wi-Fi passwords on this phone
        "standalone_driving_rules", // which phone apps show while driving
        "cert_auto_update", // a daily request to a third-party repository, replacing the certificate
        "jellyfin_allow_lan_http", // permits plain unencrypted http:// on the home network: opt-in on this phone only
    )

    /**
     * Keys Settings keeps that aren't settings to carry to another phone: this phone's or this
     * car's own state, bookkeeping, and anything personal or secret. Neither exported nor
     * reported on import (a file carrying one is just skipped). Every key Settings uses is in
     * exactly one of [ALLOWED], [BLOCKED] or this set: a test fails on a new key that isn't, so
     * each new setting gets a decision about the backup.
     */
    val NOT_BACKED_UP: Set<String> = setOf(
        "defaults_settled", // whether this install's defaults were set up
        "record_car_screen", // a developer switch for one session's demo, not a setting to carry over
        "capture_folder", // access to a folder on this phone, granted to this install only
        "instance_id", // this install's identity
        "requested_permissions", // what this phone was already asked for
        "phone_bt_address", // this phone's own Bluetooth address
        "phone_bt_address_read", // the same, as AARE read it
        "known_cars", // cars this phone connected to, with times
        "last_head_unit", // the last car connected
        "car_keys_seen", // the keys this phone's cars sent
        "wireless_handshakes", // what worked with each car's adapter, by Bluetooth address
        "car_audio_full_volume_left", // recovery state for an interrupted capture
        "bluetooth_turned_on", // whose Bluetooth it is, for the end of the drive
        "obd_adapter_address", // a Bluetooth device paired with this phone
        "ble_knob_address", "ble_knob_name", "ble_knob_tilts", // the same
        "obd_simulated", // debug builds only
        "developer_mode", // writes log files on this phone
        "developer_log_privacy", // the developer log's privacy filter: switched off by hand only, like developer_mode on
        "home_actions", // home-automation entities: personal, and tied to the servers that stay out
        "jellyfin_server", "jellyfin_user_id", "jellyfin_user_name", "jellyfin_token", // Jellyfin server address and sign-in credentials
        "live_tv_recent", // channels watched last: ids on that Jellyfin server, which stays out too
        "update_latest_version", "update_latest_url", "update_last_check_ms", "update_dismissed_version",
        "cert_index", "cert_update_last_check_ms", "cert_expiry_notified", "cert_expiry_dismissed",
        "cert_step_skipped", // what this install's setup was told
        "old_android_notice_dismissed", "legacy_notice_dismissed",
        "theme_edits", "theme_before", "theme_trying", "themes_tried", "theme_notice", // how this phone got on with its themes
    )

    /**
     * [all]: a `SharedPreferences.getAll()` map. The file to export: [ALLOWED] keys only, and the user's own [themes]
     * (`ThemeStore.forBackup`).
     */
    fun export(all: Map<String, Any?>, themes: Map<String, JSONObject> = emptyMap()): JSONObject {
        val settings = JSONObject()
        for ((key, value) in all) {
            val type = ALLOWED[key] ?: continue
            if (value == null) continue
            encode(type, value)?.let { settings.put(key, it) }
        }
        val file = JSONObject().put(FORMAT_KEY, FORMAT_VERSION).put(SETTINGS_KEY, settings)
        if (themes.isNotEmpty()) file.put(THEMES_KEY, JSONObject(themes))
        return file
    }

    /**
     * What a file gives: the [values] to write, by key; the keys [skipped] as unknown or of the
     * wrong type; the [BLOCKED] keys it carried, never applied ([blocked], told to the user); and the own [themes]
     * to put back first, by their ids (`ThemeStore.restore`).
     */
    internal data class Imported(
        val values: Map<String, Any>, val skipped: List<String>, val blocked: List<String> = emptyList(), val themes: Map<String, ReadTheme> = emptyMap(),
    )

    /**
     * The reverse of [export]. Throws [IllegalArgumentException] on a file this version can't
     * read; the caller should confirm the overwrite before calling this either way.
     */
    internal fun import(json: JSONObject): Imported {
        val version = json.optInt(FORMAT_KEY, -1)
        require(version in 1..FORMAT_VERSION) { "unsupported settings file ($FORMAT_KEY=$version)" }
        val settings = json.optJSONObject(SETTINGS_KEY) ?: JSONObject()
        val values = LinkedHashMap<String, Any>()
        val skipped = ArrayList<String>()
        val blocked = ArrayList<String>()
        for (key in settings.keys()) {
            // Whatever a file says (a hand-edited one, or one from a later version that exports them).
            if (key in BLOCKED) { blocked += key; continue }
            val type = ALLOWED[key]
            val value = type?.let { decode(it, settings.get(key)) }
            // The photo behind "custom" isn't in the file, so it would leave the dashboard blank.
            if (value == null || (key == "wallpaper" && value == LookPrefs.WALLPAPER_CUSTOM)) skipped += key
            else values[key] = value
        }
        val themes = themes(json, skipped)
        // A theme only a later version has: the one in use stays, on its layout.
        if ((values["style_theme"] as? String)?.let { it in themes || CarThemes.knows(it) } == false) {
            for (key in listOf("style_theme", "style_layout")) if (values.remove(key) != null) skipped += key
        }
        return Imported(values, skipped, blocked, themes)
    }

    /** The own themes in the file; one that can't be read is left out. */
    private fun themes(json: JSONObject, skipped: MutableList<String>): Map<String, ReadTheme> {
        val all = json.optJSONObject(THEMES_KEY) ?: return emptyMap()
        val read = LinkedHashMap<String, ReadTheme>()
        for (id in all.keys()) {
            val theme = all.optJSONObject(id)?.takeIf { ThemeFolder.isId(id) }
            try { read[id] = ReadTheme.stored(theme ?: throw ThemeException("not a theme")).checked() } catch (_: ThemeException) { skipped += "theme ${id.take(40)}" }
        }
        return read
    }

    /** All of [input], or [IllegalArgumentException] as soon as it passes [limit] bytes (so a huge file is never read whole). */
    fun readLimited(input: InputStream, limit: Int = MAX_FILE_BYTES): ByteArray {
        // By hand: InputStream.readNBytes is API 33, and minSdk is 26.
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            require(out.size() <= limit) { "settings file larger than $limit bytes" }
        }
    }

    private const val FORMAT_KEY = "aareSettings"
    private const val SETTINGS_KEY = "settings"
    private const val THEMES_KEY = "themes"
    private const val TYPE_KEY = "t"
    private const val VALUE_KEY = "v"

    private fun encode(type: Type, value: Any): JSONObject? = when {
        type == Type.STRING && value is String -> tagged(type, value)
        type == Type.BOOLEAN && value is Boolean -> tagged(type, value)
        type == Type.INT && value is Int -> tagged(type, value)
        type == Type.LONG && value is Long -> tagged(type, value)
        type == Type.FLOAT && value is Float -> tagged(type, value.toDouble())
        type == Type.STRING_SET && value is Set<*> && value.all { it is String } -> tagged(type, JSONArray(value.toList()))
        else -> null // stored with another type than Settings reads it with: nothing sane to export
    }

    private fun tagged(type: Type, value: Any): JSONObject = JSONObject().put(TYPE_KEY, type.tag).put(VALUE_KEY, value)

    /** [tagged]'s value if it's tagged [type] and holds one exactly (no rounding, no string-to-number). */
    private fun decode(type: Type, tagged: Any): Any? {
        if (tagged !is JSONObject || tagged.optString(TYPE_KEY) != type.tag) return null
        val value = tagged.opt(VALUE_KEY) ?: return null
        return when (type) {
            Type.STRING -> value as? String
            Type.BOOLEAN -> value as? Boolean
            Type.INT -> when (value) {
                is Int -> value
                is Long -> value.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
                else -> null
            }
            Type.LONG -> (value as? Int)?.toLong() ?: value as? Long
            Type.FLOAT -> (value as? Number)?.toFloat()?.takeIf { it.isFinite() }
            Type.STRING_SET -> (value as? JSONArray)?.let { arr ->
                val items = (0 until arr.length()).map { arr.opt(it) }
                if (items.all { it is String }) items.mapTo(LinkedHashSet()) { it as String } else null
            }
        }
    }
}
