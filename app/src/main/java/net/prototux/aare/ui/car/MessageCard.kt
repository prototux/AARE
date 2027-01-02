package net.prototux.aare.ui.car

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.templates.titleText
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.MessageLook

/** The message the card shows: the oldest waiting one. Other notices stay banners. */
internal fun cardMessage(notices: List<CarNotice>): CarNotice? = notices.firstOrNull { it.message }

/** The notice to show as a banner or strip: while a [cardShown] has the messages, only what isn't one. */
internal fun bannerNotice(notices: List<CarNotice>, look: MessageLook, cardShown: Boolean): CarNotice? =
    if (look == MessageLook.CARD && cardShown) notices.firstOrNull { !it.message } else notices.firstOrNull()

/** The app a notification key ("user|package|id|tag|uid") belongs to. */
internal fun packageOfKey(key: String?): String? = key?.split('|')?.getOrNull(1)?.takeIf { it.isNotEmpty() }

/** Reply is offered only where the app's own screen would offer it: not typing while driving. */
internal fun cardOffersReply(canReply: Boolean, driving: Boolean, voiceReply: Boolean): Boolean = canReply && (!driving || voiceReply)

/** Below this height the card is one row. */
internal fun messageCardInOneRow(heightDp: Float): Boolean = heightDp < 180f

/** The message cards on screen, so the banner doesn't show the same message next to one. */
private val cardsShown = mutableStateMapOf<CarUiState, Int>()

internal fun messageCardShown(state: CarUiState): Boolean = cardsShown.containsKey(state)

/**
 * The newest waiting message among the dashboard's cards ([MessageLook.CARD]): who, which app, how many,
 * Play (read aloud) and Reply. Never its words, so nothing changes while driving. Draws nothing without a
 * message. While it is composed, no banner shows messages.
 */
@Composable
internal fun MessageCard(state: CarUiState, actions: CarActions, modifier: Modifier) {
    DisposableEffect(state) {
        cardsShown[state] = (cardsShown[state] ?: 0) + 1
        onDispose {
            val left = (cardsShown[state] ?: 1) - 1
            if (left > 0) cardsShown[state] = left else cardsShown.remove(state)
        }
    }
    val notice = cardMessage(state.notices) ?: return
    val ctx = LocalContext.current
    val pkg = packageOfKey(notice.source)
    // How many messages and whether it takes a reply, as the messaging screen reads it.
    val conversation = remember(notice.key) {
        pkg?.let { p -> CarNotificationListener.instance?.conversations(p)?.firstOrNull { it.key == notice.source } }
    }
    val voiceReply = remember(ctx) { Settings(ctx).messages.voiceReply }
    val app = pkg?.let { messageApp(state.apps, it)?.label }
    val play = notice.actions.firstOrNull()?.let { (label, run) -> label to { run(); actions.dismissNotice(notice) } }
    val open = notice.open?.let { open -> { open(); actions.dismissNotice(notice) } }
    val reply = open?.takeIf { cardOffersReply(conversation?.canReply == true, state.drivingRestricted, voiceReply) }
    val who = titleText(notice.title, LocalCarSkin.current.capitals)
    val what = app ?: stringResource(R.string.notif_new_message_placeholder)
    Card(modifier, onClick = open) {
        BoxWithConstraints {
            if (messageCardInOneRow(maxHeight.value)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Who(who, what, Modifier.weight(1f))
                    PlayAndReply(play, reply, Modifier.width(LocalCarDimens.current.touchTarget * 1.5f))
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(notice, 60.dp)
                        Spacer(Modifier.width(14.dp))
                        Who(who, what, Modifier.weight(1f))
                        val count = conversation?.messages?.size ?: 0
                        if (count > 1) Count(count)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PlayAndReply(play, reply, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Who(who: String, what: String, modifier: Modifier) {
    Column(modifier) {
        Text(who, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Avatar(notice: CarNotice, size: Dp) {
    val icon = notice.icon
    if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(size).clip(CircleShape))
    else Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Text(notice.title.take(1), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun Count(count: Int) {
    Box(
        Modifier.padding(start = 8.dp).widthIn(min = 32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Play takes [playModifier]'s width; Reply stays a touch target and a half. */
@Composable
private fun PlayAndReply(play: Pair<String, () -> Unit>?, reply: (() -> Unit)?, playModifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    if (play != null) CardButton(Icons.Rounded.PlayArrow, play.first, scheme.primary, scheme.onPrimary, playModifier, play.second)
    if (reply != null) {
        Spacer(Modifier.width(10.dp))
        CardButton(Icons.AutoMirrored.Rounded.Reply, stringResource(R.string.msg_action_reply), scheme.secondaryContainer,
            scheme.onSecondaryContainer, Modifier.width(LocalCarDimens.current.touchTarget * 1.5f), reply)
    }
}

@Composable
private fun CardButton(icon: ImageVector, label: String, fill: Color, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    Box(modifier.height(d.touchTarget).clip(CircleShape).background(fill).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(d.iconSize))
    }
}
