package net.prototux.aare.ui.car

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.host.templates.titleText
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.MessageLook

/** How long a banner stays: on a touch screen, and on a car with a knob (it stays while focused). */
private const val NOTICE_MS = 8_000L
private const val NOTICE_KNOB_MS = 15_000L

/** [bottomBar]: how high a bar along the bottom of the screen is, for the strip to sit above it. */
@Composable
internal fun NoticeOverlay(state: CarUiState, actions: CarActions, modifier: Modifier, bottomBar: Dp = 0.dp) {
    val look = LocalCarSkin.current.messages
    val notice = bannerNotice(state.notices, look, messageCardShown(state)) ?: return
    // On a car with a knob it stays while the knob is on it (to reach "Read aloud"), and longer:
    // getting to a banner takes a tilt and a turn or two, more than a glance and a tap. Other cars
    // keep today's timing.
    var focused by remember(notice.key) { mutableStateOf(false) }
    val knob = CarFocusVisibility.rotary
    val held = focused && knob
    LaunchedEffect(notice.key, held) {
        if (held) return@LaunchedEffect
        delay(if (knob) NOTICE_KNOB_MS else NOTICE_MS)
        actions.dismissNotice(notice)
    }
    val open = notice.open?.let { open -> { open(); actions.dismissNotice(notice) } }
    if (look == MessageLook.STRIP) {
        val shape = MaterialTheme.shapes.extraLarge
        StripBox(modifier, bottomBar) { width ->
            Row(
                // Along the bottom: a tilt down reaches it by its centre, see rotaryArea.
                Modifier.padding(12.dp).width(width).onFocusChanged { focused = it.hasFocus }
                    .clip(shape).rotaryArea(floating = true)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .carClickable(shape, onClick = open).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { NoticeContent(state, actions, notice, textLines = 1) }
        }
        return
    }
    Row(
        // Floats over the screen like the call strip; a knob tilt up goes straight to it from anywhere.
        modifier.padding(16.dp).fillMaxWidth(0.6f).onFocusChanged { focused = it.hasFocus }
            .clip(MaterialTheme.shapes.large).rotaryArea(floating = true, upFirst = true)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .carClickable(MaterialTheme.shapes.large, onClick = open).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { NoticeContent(state, actions, notice, textLines = 2) }
}

/** Who and what, the notice's buttons and Dismiss, in the row of a banner or a strip. */
@Composable
private fun RowScope.NoticeContent(state: CarUiState, actions: CarActions, notice: CarNotice, textLines: Int) {
        if (notice.icon != null) {
            Image(notice.icon.asImageBitmap(), null, Modifier.size(56.dp).aspectRatio(1f).clip(CircleShape))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(titleText(notice.title, LocalCarSkin.current.capitals), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // While driving a message shows who wrote, not what: it can be read aloud instead.
            Text(if (state.drivingRestricted && notice.message) stringResource(R.string.notif_new_message_placeholder) else notice.text,
                style = MaterialTheme.typography.bodyMedium, maxLines = textLines, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        notice.actions.forEachIndexed { i, (label, run) ->
            val button = Modifier.clip(MaterialTheme.shapes.medium).carClickable(MaterialTheme.shapes.medium) { run(); actions.dismissNotice(notice) }.padding(16.dp)
            val icon = notice.actionIcons.getOrNull(i)
            if (icon != null) Image(icon, null, button.size(32.dp))
            else Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = button)
        }
        RoundIcon(Icons.Rounded.Close, stringResource(R.string.common_dismiss), filled = false) { actions.dismissNotice(notice) }
    }
}
