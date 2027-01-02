package net.prototux.aare.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import net.prototux.aare.R

/** Something that goes wrong in a car: what to do ([text]), and the settings that help, each with its page. */
internal class Problem(val title: Int, val text: Int, val settings: List<Pair<Page, Int>>, val report: Boolean = false)

/** In the order people meet them: connecting, picture, sound, calls, the rest. */
internal val PROBLEMS = listOf(
    Problem(R.string.fix_refused, R.string.fix_refused_text, listOf(Page.ADVANCED to R.string.cert_section_title)),
    Problem(R.string.fix_wireless, R.string.fix_wireless_text,
        listOf(Page.CARS to R.string.setup_choice_wireless_compat, Page.CAR to R.string.quirks_changing_wifi_title)),
    Problem(R.string.fix_no_picture, R.string.fix_one_at_a_time,
        listOf(Page.CARS to R.string.setup_bt_address_label, Page.CARS to R.string.setup_toggle_force_h264_title, Page.CAR to R.string.quirks_video_headers_once_title)),
    Problem(R.string.fix_black_screen, R.string.fix_one_at_a_time,
        listOf(Page.CARS to R.string.setup_bt_address_label, Page.CAR to R.string.quirks_ask_projection_title, Page.CAR to R.string.quirks_start_video_on_focus_title)),
    Problem(R.string.fix_slideshow, R.string.fix_one_at_a_time,
        listOf(Page.CARS to R.string.setup_toggle_force_h264_title, Page.CARS to R.string.setup_toggle_software_h264_title)),
    Problem(R.string.fix_no_sound, R.string.fix_no_sound_text,
        listOf(Page.SOUND to R.string.audio_how_title, Page.SOUND to R.string.sound_output_title)),
    Problem(R.string.fix_music_stops, R.string.fix_music_stops_text, listOf(Page.CAR to R.string.quirks_media_on_gain_transient_title)),
    Problem(R.string.fix_music_back, R.string.fix_music_back_text, listOf(Page.CAR to R.string.quirks_ask_again_when_refused_title)),
    Problem(R.string.fix_not_heard, R.string.fix_not_heard_text, listOf(Page.MESSAGES to R.string.setup_toggle_calls_speaker_title)),
    Problem(R.string.fix_calls_on_phone, R.string.fix_calls_on_phone_text, listOf(Page.MESSAGES to R.string.setup_toggle_calls_to_car_title)),
    Problem(R.string.fix_touch, R.string.fix_touch_text,
        listOf(Page.CAR to R.string.quirks_touch_as_sent_title, Page.CAR_SCREEN to R.string.calibration_title)),
    Problem(R.string.fix_report, R.string.fix_report_text, listOf(Page.ADVANCED to R.string.setup_toggle_verbose_log_title), report = true),
)

/** *Fix a problem*: what goes wrong, and behind each what to try. [open] leads to a setting on its page. */
@Composable
internal fun FixProblem(open: (Page, String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.fix_intro), Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Rows { for (p in PROBLEMS) ProblemRow(p, open) }
    }
}

@Composable
private fun ProblemRow(problem: Problem, open: (Page, String?) -> Unit) {
    val ctx = LocalContext.current
    val title = stringResource(problem.title)
    val found = LocalSpotlight.current?.names(title) == true
    var expanded by rememberSaveable(problem.title, found) { mutableStateOf(found) }
    val state = stringResource(if (expanded) R.string.fix_open else R.string.fix_closed)
    Column(Modifier.spotlight(title)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.semantics { stateDescription = state }
                .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(bottom = 10.dp)) {
                Text(stringResource(problem.text), Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for ((page, setting) in problem.settings) {
                    val name = stringResource(setting)
                    SettingsRow(page.icon, name, stringResource(page.titleRes)) { open(page, name) }
                }
                if (problem.report) SettingsRow(Icons.Rounded.BugReport, stringResource(R.string.about_link_issues), null) {
                    ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(AboutLinks.ISSUES)))
                }
            }
        }
    }
}
