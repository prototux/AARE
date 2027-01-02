package net.prototux.aare.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import net.prototux.aare.R
import net.prototux.aare.Settings

/** When the music starts by itself, and what it pauses for. Counts for sound that doesn't go through AARE too. */
@Composable
internal fun MusicSection(settings: Settings) {
    var resume by remember { mutableStateOf(settings.sound.resumeMedia) }
    var pauseWhileRecording by remember { mutableStateOf(settings.sound.pauseWhileRecording) }
    var pauseForCarMic by remember { mutableStateOf(settings.sound.pauseForCarMic) }
    var listenChime by remember { mutableStateOf(settings.sound.listenChime) }
    var pauseWhileAppTalks by remember { mutableStateOf(settings.sound.pauseWhileAppTalks) }
    Section(stringResource(R.string.audio_section_music)) {
        Toggle(stringResource(R.string.setup_toggle_resume_music_title), stringResource(R.string.setup_toggle_resume_music_subtitle), resume) { resume = it; settings.sound.resumeMedia = it }
        Toggle(stringResource(R.string.setup_toggle_pause_while_recording_title), stringResource(R.string.setup_toggle_pause_while_recording_subtitle), pauseWhileRecording, chip = R.string.chip_next_connection) {
            pauseWhileRecording = it; settings.sound.pauseWhileRecording = it
        }
        Toggle(stringResource(R.string.setup_toggle_pause_for_car_mic_title), stringResource(R.string.setup_toggle_pause_for_car_mic_subtitle), pauseForCarMic) {
            pauseForCarMic = it; settings.sound.pauseForCarMic = it
        }
        Toggle(stringResource(R.string.setup_toggle_listen_chime_title), stringResource(R.string.setup_toggle_listen_chime_subtitle), listenChime) {
            listenChime = it; settings.sound.listenChime = it
        }
        Toggle(stringResource(R.string.setup_toggle_pause_while_app_talks_title), stringResource(R.string.setup_toggle_pause_while_app_talks_subtitle), pauseWhileAppTalks) {
            pauseWhileAppTalks = it; settings.sound.pauseWhileAppTalks = it
        }
    }
}
