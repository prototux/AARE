package net.prototux.aare.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import net.prototux.aare.R
import net.prototux.aare.Settings

/** Phone calls during a drive: which microphone and speaker they use, and the music after one. */
@Composable
internal fun CallsSection(settings: Settings) {
    var callsOnSpeaker by remember { mutableStateOf(settings.calls.callsOnPhoneSpeaker) }
    var resumeAfterCall by remember { mutableStateOf(settings.calls.resumeAfterCall) }
    var callsToCar by remember { mutableStateOf(settings.calls.callsToCar) }
    Section(stringResource(R.string.settings_section_calls)) {
        Toggle(stringResource(R.string.setup_toggle_calls_speaker_title), stringResource(R.string.setup_toggle_calls_speaker_subtitle), callsOnSpeaker, chip = R.string.chip_next_connection) {
            callsOnSpeaker = it; settings.calls.callsOnPhoneSpeaker = it
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Toggle(stringResource(R.string.setup_toggle_resume_after_call_title), stringResource(R.string.setup_toggle_resume_after_call_subtitle), resumeAfterCall, chip = R.string.chip_next_connection) {
                resumeAfterCall = it; settings.calls.resumeAfterCall = it
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !callsOnSpeaker) {
            Toggle(stringResource(R.string.setup_toggle_calls_to_car_title), stringResource(R.string.setup_toggle_calls_to_car_subtitle), callsToCar, chip = R.string.chip_next_connection) {
                callsToCar = it; settings.calls.callsToCar = it
            }
        }
    }
}
