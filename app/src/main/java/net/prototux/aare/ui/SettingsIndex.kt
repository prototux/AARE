package net.prototux.aare.ui

import java.text.Normalizer
import net.prototux.aare.R

/**
 * What each settings page has on it, by the title it has there: what the search in All settings looks through, and where
 * *Fix a problem* sends people. SettingsIndexTest reads the pages' code and fails when a setting is missing here.
 */
internal object SettingsIndex {
    val CAR_FIXES = listOf(
        R.string.quirks_pixel_aspect_title, R.string.quirks_video_resolutions_title, R.string.quirks_single_channel_capture_title,
        R.string.quirks_wifi_media_silence_title, R.string.quirks_wifi_guidance_silence_title, R.string.quirks_media_on_gain_transient_title,
        R.string.quirks_pause_on_guidance_only_title, R.string.quirks_ask_again_when_refused_title,
        R.string.quirks_changing_wifi_title, R.string.quirks_force_electric_title, R.string.quirks_exit_to_car_title,
        R.string.quirks_mic_setup_title, R.string.quirks_video_headers_once_title, R.string.quirks_start_video_on_focus_title,
        R.string.quirks_keep_awake_sound_title, R.string.quirks_ask_projection_title, R.string.quirks_scale_touches_title,
        R.string.quirks_reconnect_title, R.string.quirks_wireless_pings_title,
    )

    val titles: Map<Page, List<Int>> = mapOf(
        Page.CARS to listOf(R.string.setup_section_your_cars, R.string.setup_section_trusted_head_units),
        Page.CONNECTION to listOf(
            R.string.setup_section_connecting, R.string.setup_toggle_wireless_title, R.string.setup_toggle_bluetooth_on_title,
            R.string.setup_toggle_bluetooth_off_title,
            R.string.setup_section_location, R.string.setup_toggle_location_for_car_apps_title,
            R.string.setup_toggle_location_on_title, R.string.setup_toggle_location_off_title,
            R.string.setup_toggle_location_off_always_title, R.string.setup_toggle_car_gps_title,
            R.string.setup_check_mock_location_title, R.string.setup_check_background_location_title,
            R.string.setup_section_video, R.string.setup_toggle_60fps_title, R.string.setup_choice_max_resolution,
            R.string.setup_toggle_force_h264_title, R.string.setup_toggle_software_h264_title,
            R.string.setup_toggle_constant_bitrate_title,
            R.string.connection_more_title, R.string.setup_choice_wireless_compat, R.string.setup_toggle_wpp_over_tcp_title,
            R.string.setup_toggle_companion_shizuku_title, R.string.setup_toggle_auto_pair_title, R.string.setup_bt_address_label,
            R.string.aa_section_title,
        ),
        Page.CAR to listOf(
            R.string.quirks_wireless_title, R.string.connect_as_title, R.string.setup_section_companion, R.string.car_page_trusted,
            R.string.setup_choice_theme, R.string.dash_mode_title, R.string.calibration_title, R.string.quirks_section_title,
        ) + CAR_FIXES,
        Page.CONNECT_AS to listOf(R.string.connect_as_every_car, R.string.connect_as_carplay),
        Page.CAR_SCREEN to listOf(
            R.string.setup_section_look, R.string.setup_choice_colors, R.string.setup_choice_night_source,
            R.string.look_bar_title, R.string.setup_choice_bar, R.string.app_list_style_title,
            R.string.setup_choice_status_items, R.string.setup_toggle_dark_bar_title, R.string.setup_toggle_hide_bar_title,
            R.string.setup_toggle_split_screen_title, R.string.setup_choice_text_size, R.string.setup_choice_control_size,
            R.string.setup_section_driving, R.string.setup_toggle_passenger_title, R.string.phone_section_title,
            R.string.phone_toggle_enable_title, R.string.phone_check_touch_title,
        ),
        Page.THEME to listOf(R.string.theme_built_in, R.string.theme_older, R.string.theme_open_file),
        Page.THEME_DETAILS to emptyList(),
        Page.THEME_SKIN to MORE_SKIN + ThemeWords.titles(ThemeWords.skin),
        Page.THEME_LAYOUT to MORE_LAYOUT + ThemeWords.titles(ThemeWords.layout),
        Page.THEME_OPTIONS to MORE_OPTIONS + ThemeWords.titles(ThemeWords.options),
        Page.DASHBOARD to listOf(
            R.string.dash_page_layout, R.string.dash_mode_title, R.string.dash_layout_preview_title,
            R.string.dash_layout_hold_title, R.string.dash_map_big_title, R.string.dash_take_turns_title,
            R.string.dash_rotate_title, R.string.dash_page_options, R.string.setup_choice_wallpaper,
            R.string.setup_toggle_weather_title, R.string.setup_choice_map_inset, R.string.setup_choice_agenda_count,
            R.string.dash_media_buttons_sink_title,
        ),
        Page.APPS to listOf(
            R.string.setup_section_app_list, R.string.videos_check_permission_title, R.string.videos_small_window_title,
            R.string.setup_section_unsupported_apps, R.string.setup_section_app_order, R.string.setup_section_car_rail,
            R.string.setup_toggle_compact_rail_title, R.string.standalone_section_title, R.string.standalone_toggle_title,
            R.string.standalone_keep_awake_title, R.string.standalone_media_video_title, R.string.standalone_rule_title,
            R.string.jellyfin_http_lan_title, R.string.jellyfin_quality_title,
        ),
        Page.SOUND to listOf(
            R.string.audio_how_title, R.string.audio_tried_title, R.string.audio_about_title, R.string.sound_output_title,
            R.string.voice_section_title, R.string.voice_toggle_title, R.string.voice_default_title,
            R.string.audio_section_car_mic, R.string.audio_toggle_car_mic_title,
            R.string.audio_toggle_enable_title, R.string.audio_toggle_full_volume_title, R.string.audio_toggle_mute_phone_title,
            R.string.audio_toggle_keep_notifications_title,
            R.string.audio_section_music, R.string.setup_toggle_resume_music_title, R.string.setup_toggle_pause_while_recording_title,
            R.string.setup_toggle_pause_for_car_mic_title, R.string.setup_toggle_listen_chime_title,
            R.string.setup_toggle_pause_while_app_talks_title,
        ),
        Page.ASSISTANT to listOf(
            R.string.assistant_settings_title, R.string.assistant_car_screen_toggle_title, R.string.assistant_stop_style_title,
            R.string.assistant_links_title,
        ),
        Page.MESSAGES to listOf(
            R.string.settings_section_calls, R.string.setup_toggle_calls_speaker_title, R.string.setup_toggle_resume_after_call_title,
            R.string.setup_toggle_calls_to_car_title, R.string.notice_apps_title, R.string.msg_settings_title,
            R.string.setup_check_notification_access_title, R.string.msg_toggle_banners_title, R.string.msg_toggle_group_title,
            R.string.msg_toggle_read_aloud_title, R.string.msg_section_while_driving, R.string.msg_toggle_dnd_title,
            R.string.msg_check_dnd_access_title, R.string.msg_toggle_autoreply_title, R.string.msg_toggle_voice_reply_title,
        ),
        Page.KNOB to listOf(R.string.ble_knob_title, R.string.setup_section_car_buttons),
        Page.SMART_HOME to listOf(
            R.string.home_page_title, R.string.home_toggle_title, R.string.home_section_connections,
            R.string.home_section_actions, R.string.home_section_tiles,
        ),
        Page.ADVANCED to listOf(
            R.string.expert_toggle_title,
            R.string.root_title, R.string.root_toggle_title, R.string.huserver_label, R.string.huserver_toggle_network_title,
            R.string.huserver_toggle_lanonce_title, R.string.huserver_toggle_mirror_title,
            R.string.huserver_toggle_localhost_title, R.string.capture_section_title, R.string.setup_toggle_record_screen_title,
            R.string.setup_section_backup, R.string.vehicles_section_title, R.string.vehicles_builtin_fixes_title,
            R.string.cert_section_title, R.string.cert_auto_update_title, R.string.setup_toggle_verbose_log_title,
            R.string.setup_section_developer_log, R.string.setup_toggle_dev_log_title,
            R.string.setup_toggle_dev_log_privacy_title,
        ),
        Page.FIX to PROBLEMS.map { it.title } + R.string.fix_report,
        Page.ABOUT to listOf(
            R.string.setup_section_updates, R.string.setup_toggle_updates_title, R.string.setup_again_title,
            R.string.about_section_what_title,
            R.string.about_section_links_title, R.string.about_section_thanks_title, R.string.about_section_oss_title,
        ),
        Page.FACES to listOf(
            R.string.dash_card_clock, R.string.faces_section_own,
        ),
        Page.VISUALS to listOf(
            R.string.visualizer_section, R.string.visualizer_toggle_title, R.string.visualizer_full_screen,
            R.string.visualizer_on_card, R.string.visualizer_art_background, R.string.visualizer_bars_title,
            R.string.visualizer_colors_title, R.string.visualizer_peaks, R.string.visualizer_fall_title,
        ),
        Page.CAR_DATA to listOf(
            R.string.car_data_show_in_car_title, R.string.obd_adapter_title, R.string.obd_adapter_pick,
            R.string.car_data_section_car, R.string.car_data_section_live, R.string.obd_section,
        ),
    )

    /** Settings that are only on their page while another one there is on (or, for a car's fixes, once a car is known): which. */
    val shownBy: Map<Int, Int> = mapOf(
        R.string.setup_choice_wireless_compat to R.string.setup_toggle_wireless_title,
        R.string.setup_toggle_wpp_over_tcp_title to R.string.setup_toggle_wireless_title,
        R.string.setup_section_companion to R.string.quirks_wireless_title,
        R.string.setup_section_trusted_head_units to R.string.setup_section_your_cars,
        R.string.setup_toggle_companion_shizuku_title to R.string.setup_toggle_wireless_title,
        R.string.setup_toggle_bluetooth_off_title to R.string.setup_toggle_bluetooth_on_title,
        R.string.setup_toggle_location_for_car_apps_title to R.string.setup_section_location,
        R.string.setup_toggle_location_on_title to R.string.setup_section_location,
        R.string.setup_toggle_location_off_title to R.string.setup_section_location,
        R.string.setup_toggle_location_off_always_title to R.string.setup_section_location,
        R.string.setup_check_mock_location_title to R.string.setup_toggle_car_gps_title,
        R.string.setup_toggle_software_h264_title to R.string.setup_toggle_force_h264_title,
        R.string.setup_choice_night_source to R.string.setup_choice_colors,
        R.string.dash_rotate_title to R.string.dash_take_turns_title,
        R.string.dash_map_big_title to R.string.dash_mode_title,
        R.string.dash_take_turns_title to R.string.dash_mode_title,
        R.string.phone_check_touch_title to R.string.phone_toggle_enable_title,
        R.string.audio_how_title to R.string.sound_output_title,
        R.string.audio_tried_title to R.string.sound_output_title,
        R.string.audio_about_title to R.string.sound_output_title,
        R.string.setup_toggle_calls_to_car_title to R.string.setup_toggle_calls_speaker_title,
        R.string.msg_check_dnd_access_title to R.string.msg_toggle_dnd_title,
        R.string.huserver_toggle_network_title to R.string.huserver_label,
        R.string.huserver_toggle_lanonce_title to R.string.huserver_label,
        R.string.huserver_toggle_mirror_title to R.string.huserver_label,
        R.string.huserver_toggle_localhost_title to R.string.huserver_label,
        R.string.obd_adapter_pick to R.string.obd_adapter_title,
        R.string.obd_section to R.string.obd_adapter_title,
    ) + (CAR_FIXES + R.string.quirks_wireless_title).associateWith { R.string.quirks_section_title }
}

/** One thing the search can find: a setting called [title] on [page], or the page itself ([title] null). */
internal data class SettingHit(val page: Page, val title: String?)

/**
 * The [settings] and [pages] for what was typed: every word has to be in the setting's title or its page's, at least
 * one of them in the title itself. Upper case and accents don't count. Titles that start with it come first.
 */
internal fun searchSettings(query: String, pages: Map<Page, String>, settings: List<SettingHit>): List<SettingHit> {
    val words = folded(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val typed = words.joinToString(" ")
    // 0: starts with it, 1: one of its words does, 2: somewhere inside; null: not found.
    fun rank(title: String, page: String): Int? {
        val t = folded(title)
        val p = folded(page)
        if (words.none { it in t } || words.any { it !in t && it !in p }) return null
        return when { t.startsWith(typed) -> 0; words.any { " $it" in " $t" } -> 1; else -> 2 }
    }
    // One car's page is found by what is on it: without a car it has no title of its own.
    val found = (pages - Page.CAR).map { (p, title) -> SettingHit(p, null) to rank(title, "") } +
        settings.map { it to it.title?.let { t -> rank(t, pages[it.page].orEmpty()) } }
    return found.mapNotNull { (hit, r) -> r?.let { hit to it } }.sortedBy { it.second }.map { it.first }.distinct()
}

/**
 * Lower case, without accents, and only letters, digits and single spaces: "Wi-Fi" is found by "wifi" and "wi fi" alike,
 * "H.264" by "h264".
 */
private fun folded(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("[-'’.]"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
