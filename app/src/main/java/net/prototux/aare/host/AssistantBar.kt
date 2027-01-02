package net.prototux.aare.host

import androidx.car.app.model.Action
import androidx.car.app.model.CarText
import androidx.car.app.model.MessageTemplate
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import net.prototux.aare.ui.car.CarFocusVisibility
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.ui.car.rotaryArea
import net.prototux.aare.R
import net.prototux.aare.media.Pill
import net.prototux.aare.ui.car.AppIcon
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarUiState
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.barTucked
import net.prototux.aare.ui.theme.LocalCarDimens

/**
 * The voice assistant as Android Auto shows it: a bar along the bottom of whatever is on screen,
 * with the listening state, what was heard and the answer, instead of the app full screen.
 *
 * It shows the assistant's own car screen when that is a MessageTemplate (Lapin's is: a title,
 * the text, and Yes/No buttons); anything richer opens the app full screen. It closes
 * by itself once the assistant has finished and stays quiet for a while.
 */
@Composable
internal fun AssistantBar(
    entry: CarAppEntry, conn: CarAppConnection, runtime: CarRuntime, modifier: Modifier,
    onClose: () -> Unit, onStop: () -> Unit, onExpand: () -> Unit, bigStop: Boolean = true,
) {
    DisposableEffect(conn) {
        runtime.acquireVisible(conn)
        onDispose { runtime.releaseVisible(conn) }
    }
    val template = conn.template
    val listening = runtime.ui.listening
    if (template != null && template !is MessageTemplate) {
        LaunchedEffect(Unit) { onExpand() }
        return
    }
    val message = template as MessageTemplate?
    val busy = message == null || message.isLoading
    // Close once the assistant is done: not listening, not working, the answer left up a while.
    LaunchedEffect(conn.template, listening) {
        if (!listening && !busy) {
            delay(if ((message?.message?.text()?.length ?: 0) > 160) 15_000 else 9_000)
            onClose()
        }
    }

    Box(modifier.then(assistantBarPadding(runtime.ui)).rotaryArea(floating = true)) {
        Column(
            Modifier.widthIn(max = 960.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .carClickable(MaterialTheme.shapes.large, onClick = onExpand).padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ListeningIcon(entry, listening)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    val title = message?.header?.title?.text() ?: message?.title?.text() ?: entry.label
                    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val text = message?.message?.text().orEmpty()
                    if (text.isNotBlank()) {
                        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    } else if (listening) {
                        Text(stringResource(R.string.assistant_listening), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // Stop: it stops the assistant, not only the bar (see CarRuntime.stopAssistant).
                AssistantStopButton(bigStop, onStop)
            }
            if (busy && !listening) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
            }
            val actions = message?.actions.orEmpty().filter { it.title != null }
            if (actions.isNotEmpty()) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    actions.take(3).forEachIndexed { i, a -> ActionPill(a, primary = i == 0) }
                }
            }
        }
    }
}

/**
 * A phone assistant without a car app, opened on the phone and run as a session
 * ([PhoneAssistantController]): where [AssistantBar] sits, its name, what it does (listening,
 * speaking, or just on the phone) and a stop. Nothing of the phone's screen: usable while driving.
 * It closes by itself when the session ends.
 */
@Composable
internal fun PhoneAssistantBar(shown: PhoneAssistantShown, runtime: CarRuntime, modifier: Modifier, onStop: () -> Unit, bigStop: Boolean) {
    val (icon, text) = when (shown.state) {
        PhoneAssistantSession.State.LISTENING -> Icons.Rounded.Mic to R.string.assistant_listening
        PhoneAssistantSession.State.SPEAKING -> Icons.Rounded.RecordVoiceOver to R.string.assistant_speaking
        else -> Icons.Rounded.PhoneAndroid to R.string.assistant_on_phone
    }
    val listening = shown.state == PhoneAssistantSession.State.LISTENING
    // Its own knob area, floating over the screen like the car app assistant's bar: a tilt reaches Stop.
    Box(modifier.then(assistantBarPadding(runtime.ui)).rotaryArea(floating = true)) {
        Row(
            Modifier.widthIn(max = 960.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ListeningRing(listening) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(shown.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(text), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            AssistantStopButton(bigStop, onStop)
        }
    }
}

/** Where the assistant bars sit: along the bottom, clear of the rail. */
@Composable
private fun assistantBarPadding(ui: CarUiState): Modifier {
    val d = LocalCarDimens.current
    return when {
        // The bar is hidden behind its button: nothing to keep clear of.
        ui.barTucked -> Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
        ui.railBottom -> Modifier.padding(bottom = d.railWidth + 12.dp, start = 12.dp, end = 12.dp)
        ui.railOnRight -> Modifier.padding(end = d.railWidth + 12.dp, start = 12.dp, bottom = 12.dp)
        else -> Modifier.padding(start = d.railWidth + 12.dp, end = 12.dp, bottom = 12.dp)
    }
}

/**
 * The assistant bars' stop: big and red unless the voice button itself is the stop button
 * (Settings.assistant.assistantStopStyle). The red circle is 64 dp; the tap area keeps the car screen's
 * full touch target, and the knob reaches it.
 */
@Composable
private fun AssistantStopButton(bigStop: Boolean, onStop: () -> Unit) {
    val d = LocalCarDimens.current
    // Opened from the wheel's voice button or the knob on a car with a knob: the knob lands here, so
    // a press stops the assistant. Touch and D-pad keep the focus where it was.
    val stopFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (CarFocusVisibility.rotary && CarFocusVisibility.keyInput) runCatching { stopFocus.requestFocus() } }
    Box(Modifier.size(d.touchTarget).clip(CircleShape).focusRequester(stopFocus).carClickable(CircleShape, onClick = onStop), contentAlignment = Alignment.Center) {
        if (bigStop) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, stringResource(R.string.assistant_stop), Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onError)
            }
        } else {
            Icon(Icons.Rounded.Close, stringResource(R.string.assistant_stop), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ListeningIcon(entry: CarAppEntry, listening: Boolean) {
    ListeningRing(listening) { AppIcon(entry, 48) }
}

/** A 64 dp ring around [content] (48 dp) that pulses while the assistant listens. */
@Composable
private fun ListeningRing(listening: Boolean, content: @Composable () -> Unit) {
    val pulse = if (listening) {
        val p by rememberInfiniteTransition(label = "listen").animateFloat(1f, 1.18f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "pulse")
        p
    } else 1f
    val ring = if (listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.size(64.dp).scale(pulse).border(3.dp, ring, CircleShape).padding(6.dp), contentAlignment = Alignment.Center) {
        content()
    }
}

@Composable
private fun ActionPill(action: Action, primary: Boolean) {
    Pill(action.title?.text().orEmpty(), selected = primary, onClick = {
        runCatching { action.onClickDelegate?.sendClick(CarAppConnection.templateDone) }
    })
}

private fun CarText.text(): String = toCharSequence().toString()
