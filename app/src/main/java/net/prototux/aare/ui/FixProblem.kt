package net.prototux.aare.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings

/** What may help with a problem: a setting, or a fix for one car ([CarFix]). */
internal sealed interface Step {
    val title: Int
}

/** A setting on its [page], the same for every car. */
internal class OnPage(val page: Page, override val title: Int) : Step

/** Something that goes wrong in a car: what to do ([text]), and what may help, the likeliest first. */
internal class Problem(val title: Int, val text: Int, vararg val steps: Step)

/** In the order people meet them: connecting, picture, sound, calls, the rest. */
internal val PROBLEMS = listOf(
    Problem(R.string.fix_refused, R.string.fix_refused_text, OnPage(Page.ADVANCED, R.string.cert_section_title)),
    Problem(R.string.fix_wireless, R.string.fix_wireless_text, OnPage(Page.CONNECTION, R.string.setup_choice_wireless_compat), CarFix.CHANGING_WIFI,
        CarFix.NO_WIRELESS_PINGS),
    Problem(R.string.fix_reconnect, R.string.fix_reconnect_text, CarFix.RECONNECT),
    Problem(R.string.fix_unwanted, R.string.fix_unwanted_text, OnPage(Page.CAR, R.string.quirks_wireless_title)),
    Problem(R.string.fix_no_picture, R.string.fix_one_at_a_time,
        OnPage(Page.CONNECTION, R.string.setup_bt_address_label), CarFix.VIDEO_HEADERS_ONCE, OnPage(Page.CONNECTION, R.string.setup_toggle_force_h264_title)),
    Problem(R.string.fix_black_screen, R.string.fix_one_at_a_time,
        OnPage(Page.CONNECTION, R.string.setup_bt_address_label), CarFix.ASK_PROJECTION, CarFix.VIDEO_AT_ONCE),
    Problem(R.string.fix_slideshow, R.string.fix_one_at_a_time,
        OnPage(Page.CONNECTION, R.string.setup_toggle_force_h264_title), OnPage(Page.CONNECTION, R.string.setup_toggle_software_h264_title)),
    Problem(R.string.fix_night, R.string.fix_night_text, OnPage(Page.CAR_SCREEN, R.string.setup_choice_night_source)),
    Problem(R.string.fix_no_sound, R.string.fix_no_sound_text,
        OnPage(Page.SOUND, R.string.audio_how_title), OnPage(Page.SOUND, R.string.sound_output_title)),
    Problem(R.string.fix_music_stops, R.string.fix_music_stops_text, CarFix.MUSIC_DURING_DIRECTIONS),
    Problem(R.string.fix_music_back, R.string.fix_music_back_text, CarFix.ASK_FOR_SOUND_AGAIN),
    Problem(R.string.fix_not_heard, R.string.fix_not_heard_text, OnPage(Page.MESSAGES, R.string.setup_toggle_calls_speaker_title)),
    Problem(R.string.fix_calls_on_phone, R.string.fix_calls_on_phone_text, OnPage(Page.MESSAGES, R.string.setup_toggle_calls_to_car_title)),
    Problem(R.string.fix_touch, R.string.fix_touch_text, CarFix.SCALE_TOUCHES, OnPage(Page.CAR, R.string.calibration_title)),
)

/**
 * *Fix a problem*: what goes wrong, and behind each what to try. A car's own fixes are turned on right here, for the
 * car it is about; [open] leads to a setting on its page, [openCar] to one on that car's.
 */
@Composable
internal fun FixProblem(settings: Settings, refresh: Int, openCar: (String, String?) -> Unit, open: (Page, String?) -> Unit) {
    // The last one connected first: most likely the one with the problem.
    val cars = remember(refresh) { settings.cars.knownCars.entries.sortedByDescending { it.value }.map { it.key } }
    var car by rememberSaveable(cars) { mutableStateOf(cars.firstOrNull()) }
    val fixes = rememberCarFixes(car?.let { headUnitsOf(it, refresh) }.orEmpty())
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (cars.size > 1) Section(null) { Select(stringResource(R.string.fix_which_car), cars.map { it to it }, car.orEmpty()) { car = it } }
        Text(stringResource(R.string.fix_intro), Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        // A step on a car's page is about the car picked here, not about the one connected last.
        val openStep = { page: Page, setting: String? ->
            val picked = car
            if (page == Page.CAR && picked != null) openCar(picked, setting) else open(page, setting)
        }
        Rows { for (p in PROBLEMS) ProblemRow(p, car, fixes, openStep) }
        if (fixes != null && fixes.changed > 0) ChangedForCar(car.orEmpty(), fixes)
        ReportCard(settings)
    }
}

@Composable
private fun ProblemRow(problem: Problem, car: String?, fixes: CarFixes?, open: (Page, String?) -> Unit) {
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
                for (step in problem.steps) when (step) {
                    is CarFix -> FixRow(step, car, fixes)
                    is OnPage -> stringResource(step.title).let { name ->
                        SettingsRow(step.page.icon, name, stringResource(step.page.titleRes)) { open(step.page, name) }
                    }
                }
            }
        }
    }
}

/** One of the car's fixes, to turn on from the next connection and to take back. */
@Composable
private fun FixRow(fix: CarFix, car: String?, fixes: CarFixes?) {
    val name = stringResource(fix.title)
    val on = fixes != null && fix.isOn(fixes.now)
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            SettingText(stringResource(fix.hint))
            when {
                fixes == null -> Text(stringResource(R.string.fix_after_connecting), style = MaterialTheme.typography.bodySmall)
                on -> Text(stringResource(R.string.fix_on_for, car.orEmpty()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (fixes != null) {
            val label = stringResource(if (on) R.string.notif_undo else R.string.fix_try)
            val click = { fixes.change { fix.put(it, !on) } }
            // Read out with the fix it is for: the page can have several of them.
            val said = Modifier.semantics { contentDescription = "$label, $name" }
            if (on) TextButton(click, said) { Text(label) } else FilledTonalButton(click, said) { Text(label) }
        }
    }
}

@Composable
private fun ChangedForCar(car: String, fixes: CarFixes) {
    val undo = LocalUndoOffer.current
    val message = stringResource(R.string.quirks_reset)
    Section(null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(car, style = MaterialTheme.typography.bodyLarge)
                Text(changedLine(fixes.changed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { val back = fixes.reset(); undo?.show(message, back) }) { Text(stringResource(R.string.fix_undo_all)) }
        }
    }
}

/** Nothing helped: records a connection in detail, for an issue. */
@Composable
private fun ReportCard(settings: Settings) {
    val ctx = LocalContext.current
    val save = rememberLogSaver()
    var recording by remember { mutableStateOf(settings.app.verboseProtocolLog) }
    fun record(on: Boolean) { recording = on; recordVerbosely(settings, on) }
    Section(stringResource(R.string.fix_report)) {
        Text(stringResource(if (recording) R.string.fix_report_recording else R.string.fix_report_text),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!recording) return@FlowRow FilledTonalButton(onClick = { record(true) }) { Text(stringResource(R.string.fix_report_start)) }
            FilledTonalButton(onClick = save) { Text(stringResource(R.string.setup_log_save)) }
            OutlinedButton(onClick = { ctx.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(AboutLinks.ISSUES))) }) { Text(stringResource(R.string.about_link_issues)) }
            TextButton(onClick = { record(false) }) { Text(stringResource(R.string.fix_report_stop)) }
        }
    }
}
