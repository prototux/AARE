package net.prototux.aare.host

import androidx.car.app.model.Action
import androidx.car.app.model.CarText
import androidx.car.app.model.MessageTemplate
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.ui.car.rotaryArea
import net.prototux.aare.R
import net.prototux.aare.media.Pill
import net.prototux.aare.ui.car.AppIcon
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.LocalBarRoom
import net.prototux.aare.ui.car.Voice
import net.prototux.aare.ui.car.VoicePulse
import net.prototux.aare.ui.car.assistantLight
import net.prototux.aare.ui.car.comesUp
import net.prototux.aare.ui.car.rememberVoicePulse
import net.prototux.aare.ui.car.voiceRings
import net.prototux.aare.ui.theme.ButtonIcon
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

    val pulse = rememberVoicePulse(if (listening) Voice.LISTENS else Voice.QUIET)
    Box(modifier.assistantBarPlace().comesUp().rotaryArea(floating = true)) {
        Column(
            Modifier.widthIn(max = 960.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest).assistantLight(pulse)
                .carClickable(MaterialTheme.shapes.large, onClick = onExpand).padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WithRings(pulse) { AppIcon(entry, 48) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    val title = message?.header?.title?.text() ?: message?.title?.text() ?: entry.label
                    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val text = message?.message?.text().orEmpty()
                    if (text.isNotBlank()) {
                        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    } else if (listening) {
                        Text(stringResource(R.string.assistant_listening), style = MaterialTheme.typography.titleMedium)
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
internal fun PhoneAssistantBar(shown: PhoneAssistantShown, modifier: Modifier, onStop: () -> Unit, bigStop: Boolean) {
    val (icon, text) = when (shown.state) {
        PhoneAssistantSession.State.LISTENING -> Icons.Rounded.Mic to R.string.assistant_listening
        PhoneAssistantSession.State.SPEAKING -> Icons.Rounded.RecordVoiceOver to R.string.assistant_speaking
        else -> Icons.Rounded.PhoneAndroid to R.string.assistant_on_phone
    }
    val pulse = rememberVoicePulse(when (shown.state) {
        PhoneAssistantSession.State.LISTENING -> Voice.LISTENS
        PhoneAssistantSession.State.SPEAKING -> Voice.SPEAKS
        else -> Voice.QUIET
    })
    // Its own knob area, floating over the screen like the car app assistant's bar: a tilt reaches Stop.
    Box(modifier.assistantBarPlace().comesUp().rotaryArea(floating = true)) {
        Row(
            Modifier.widthIn(max = 960.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest).assistantLight(pulse).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WithRings(pulse) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(shown.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(text), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            AssistantStopButton(bigStop, onStop)
        }
    }
}

/** Where the assistant bars sit: along the bottom, clear of the layout's bar. */
@Composable
internal fun Modifier.assistantBarPlace(): Modifier = padding(LocalBarRoom.current).padding(12.dp)

/**
 * The assistant bars' stop: big and red unless the voice button itself is the stop button
 * (Settings.assistantStopStyle). The red circle is 64 dp; the tap area keeps the car screen's
 * full touch target, and the knob reaches it.
 */
@Composable
private fun AssistantStopButton(bigStop: Boolean, onStop: () -> Unit) {
    val d = LocalCarDimens.current
    Box(Modifier.size(d.touchTarget).clip(CircleShape).carClickable(CircleShape, onClick = onStop), contentAlignment = Alignment.Center) {
        if (bigStop) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error), contentAlignment = Alignment.Center) {
                ButtonIcon(Icons.Rounded.Close, stringResource(R.string.assistant_stop), MaterialTheme.colorScheme.onError, Modifier.size(36.dp))
            }
        } else {
            ButtonIcon(Icons.Rounded.Close, stringResource(R.string.assistant_stop), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** [content], 48 dp, with rings going out from it while the assistant listens or speaks. */
@Composable
private fun WithRings(pulse: VoicePulse, content: @Composable () -> Unit) {
    Box(Modifier.size(64.dp).voiceRings(pulse, MaterialTheme.colorScheme.primary, core = 48f / 64), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun ActionPill(action: Action, primary: Boolean) {
    Pill(action.title?.text().orEmpty(), selected = primary, onClick = {
        runCatching { action.onClickDelegate?.sendClick(CarAppConnection.templateDone) }
    })
}

private fun CarText.text(): String = toCharSequence().toString()
