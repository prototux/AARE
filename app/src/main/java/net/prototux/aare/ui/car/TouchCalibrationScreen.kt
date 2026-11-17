package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens

/**
 * The four-target touch calibration, drawn over the car UI: a big circle the driver touches, then
 * the next, and so on. [CarUiState.calibrationTap] shows where the car thinks the last tap landed,
 * so a mapping that is off is visible.
 *
 * The taps themselves never reach this composable: the session's TouchMapper swallows them during
 * the run (see [net.prototux.aare.car.TouchMapper.capturing]) and hands the raw reports to
 * [net.prototux.aare.host.CarRuntime.onCalibrationTap]. So a wrong mapping cannot make the driver
 * press something else behind the overlay.
 */
@Composable
internal fun TouchCalibrationOverlay(state: CarUiState, modifier: Modifier = Modifier) {
    val step = state.calibrationStep
    if (step !in 0..3) return
    val d = LocalCarDimens.current
    BoxWithConstraints(modifier.fillMaxSize().background(Color(0xF20B0F0F))) {
        // The same fractions CarRuntime uses for the targets: top-left, top-right, bottom-left, bottom-right.
        val fx = if (step % 2 == 0) 0.12f else 0.88f
        val fy = if (step < 2) 0.15f else 0.85f
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.touch_calibration_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(if (state.calibrationFailed) R.string.touch_calibration_failed else R.string.touch_calibration_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.calibrationFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.touch_calibration_progress, step + 1),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.touch_calibration_cancel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier.offset(x = maxWidth * fx - d.touchTarget / 2, y = maxHeight * fy - d.touchTarget / 2)
                .size(d.touchTarget)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(d.touchTarget / 3).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimary))
        }
        state.calibrationTap?.let { (x, y) ->
            Box(
                Modifier.offset(x = maxWidth * x - 9.dp, y = maxHeight * y - 9.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error),
            )
        }
    }
}
