package net.prototux.aare.ui

import net.prototux.aare.R
import net.prototux.aare.Settings

/**
 * What the settings show only with *Expert settings* on: for testers and unusual cars. [titles]: what the search finds
 * of it. Off on a new install, and on for who had AARE before, so that nothing goes away with an update.
 */
internal enum class ExpertPart(val titles: List<Int>, val inUse: (Settings) -> Boolean) {
    /** On *Connection*. */
    VIDEO_FORMAT(
        listOf(R.string.setup_toggle_force_h264_title, R.string.setup_toggle_software_h264_title, R.string.setup_toggle_constant_bitrate_title),
        { it.video.forceH264 || it.video.constantBitrateVideo },
    ),
    SERVER(
        listOf(
            R.string.huserver_label, R.string.huserver_toggle_network_title, R.string.huserver_toggle_lanonce_title,
            R.string.huserver_toggle_mirror_title, R.string.huserver_toggle_localhost_title,
        ),
        { it.server.headUnitServer },
    ),
    /** In use with the switch on, which it isn't on a new install. The user's own file of rules isn't a setting. */
    VEHICLES(listOf(R.string.vehicles_section_title, R.string.vehicles_builtin_fixes_title), { it.link.builtInCarFixes }),
    RECORDING(listOf(R.string.capture_section_title, R.string.setup_toggle_record_screen_title), { it.video.recordCarScreen }),
    DEVELOPER_LOG(
        listOf(R.string.setup_section_developer_log, R.string.setup_toggle_dev_log_title, R.string.setup_toggle_dev_log_privacy_title),
        { it.app.developerMode },
    );

    companion object {
        /** The ones to show: all with the switch on, else those in use and the one with the setting the search led to ([ledTo]). */
        fun shown(settings: Settings, ledTo: String?, text: (Int) -> String): Set<ExpertPart> =
            entries.filterTo(mutableSetOf()) { shows(settings.app.expertSettings, it.inUse(settings), ledTo, it.titles.map(text)) }
    }
}

internal fun shows(expert: Boolean, inUse: Boolean, ledTo: String?, titles: List<String>): Boolean = expert || inUse || ledTo in titles
