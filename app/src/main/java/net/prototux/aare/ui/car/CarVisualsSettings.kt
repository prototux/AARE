package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.media.CircleButton
import net.prototux.aare.settings.VisualizerPrefs

/** The now-playing visuals: which one, how it looks, its delay against the car's sound. */
@Composable
internal fun CarVisualsSettings(settings: Settings, modifier: Modifier, onBack: () -> Unit) {
    var visualizer by remember { mutableStateOf(settings.visualizer.nowPlayingVisual != VisualizerPrefs.VISUAL_OFF) }
    var full by remember { mutableStateOf(settings.visualizer.visualizerFullScreen) }
    var colors by remember { mutableStateOf(settings.visualizer.visualizerColors) }
    var bars by remember { mutableStateOf(settings.visualizer.visualizerBars) }
    var opacity by remember { mutableIntStateOf(settings.visualizer.visualizerOpacityPct) }
    var peaks by remember { mutableStateOf(settings.visualizer.visualizerPeaks) }
    var onCard by remember { mutableStateOf(settings.visualizer.visualizerOnCard) }
    var fall by remember { mutableStateOf(settings.visualizer.visualizerFall) }
    var art by remember { mutableStateOf(settings.visualizer.visualizerArtBackground) }
    var delay by remember { mutableIntStateOf(settings.visualizer.visualizerDelayMs) }
    LazyColumn(
        modifier.background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), onClick = onBack)
                Text(stringResource(R.string.visuals_title), style = MaterialTheme.typography.headlineSmall)
            }
        }
        item {
            SwitchRow(stringResource(R.string.setup_switch_visualizer), visualizer) {
                visualizer = it; settings.visualizer.nowPlayingVisual = if (it) VisualizerPrefs.VISUAL_SPECTRUM else VisualizerPrefs.VISUAL_OFF
            }
        }
        // Each on its own: off on now playing can still be on full screen or the dashboard.
        item { SwitchRow(stringResource(R.string.setup_switch_visualizer_full_screen), full) { full = it; settings.visualizer.visualizerFullScreen = it } }
        item { SwitchRow(stringResource(R.string.visualizer_on_card), onCard) { onCard = it; settings.visualizer.visualizerOnCard = it } }
        if (!visualizer && !full && !onCard) return@LazyColumn
        item { SwitchRow(stringResource(R.string.visualizer_art_background), art) { art = it; settings.visualizer.visualizerArtBackground = it } }
        item {
            Choice(stringResource(R.string.visualizer_bars_title), listOf(
                VisualizerPrefs.VISUAL_BARS_ROUNDED to stringResource(R.string.visualizer_bars_rounded),
                VisualizerPrefs.VISUAL_BARS_SQUARE to stringResource(R.string.visualizer_bars_square),
            ), bars) { bars = it; settings.visualizer.visualizerBars = it }
        }
        item {
            Choice(stringResource(R.string.visualizer_colors_title), listOf(
                VisualizerPrefs.VISUAL_COLORS_SPECTRAL to stringResource(R.string.visualizer_colors_spectral),
                VisualizerPrefs.VISUAL_COLORS_SYSTEM to stringResource(R.string.visualizer_colors_system),
            ), colors) { colors = it; settings.visualizer.visualizerColors = it }
        }
        item { SwitchRow(stringResource(R.string.visualizer_peaks), peaks) { peaks = it; settings.visualizer.visualizerPeaks = it } }
        item {
            Choice(stringResource(R.string.visualizer_fall_title), listOf(
                VisualizerPrefs.VISUAL_FALL_SLOW to stringResource(R.string.visualizer_fall_slow),
                VisualizerPrefs.VISUAL_FALL_NORMAL to stringResource(R.string.visualizer_fall_normal),
                VisualizerPrefs.VISUAL_FALL_FAST to stringResource(R.string.visualizer_fall_fast),
            ), fall) { fall = it; settings.visualizer.visualizerFall = it }
        }
        item {
            StepRow(stringResource(R.string.visualizer_opacity_title), stringResource(R.string.visualizer_opacity_value, opacity),
                stringResource(R.string.visualizer_opacity_less), stringResource(R.string.visualizer_opacity_more),
                canLess = opacity > VisualizerPrefs.VISUAL_OPACITY_MIN, canMore = opacity < 100,
                less = { settings.visualizer.visualizerOpacityPct = opacity - 10; opacity = settings.visualizer.visualizerOpacityPct },
                more = { settings.visualizer.visualizerOpacityPct = opacity + 10; opacity = settings.visualizer.visualizerOpacityPct })
        }
        item {
            StepRow(stringResource(R.string.visualizer_delay_title), stringResource(R.string.visualizer_delay_value, delay),
                stringResource(R.string.visualizer_delay_less), stringResource(R.string.visualizer_delay_more),
                canLess = delay > VisualizerPrefs.VISUAL_DELAY_MIN_MS, canMore = delay < VisualizerPrefs.VISUAL_DELAY_MAX_MS,
                less = { settings.visualizer.visualizerDelayMs = delay - VisualizerPrefs.VISUAL_DELAY_STEP_MS; delay = settings.visualizer.visualizerDelayMs },
                more = { settings.visualizer.visualizerDelayMs = delay + VisualizerPrefs.VISUAL_DELAY_STEP_MS; delay = settings.visualizer.visualizerDelayMs })
        }
    }
}
