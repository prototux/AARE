package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.home.HomeConfig
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.buttonColors

/*
 * Smart-home buttons and values on the car screen. Every button is one tap (two with its
 * confirmation), so they stay usable while driving; nothing here asks for text.
 */

/**
 * The dashboard's Home card: a few values and the first [HomeConfig.CARD_ACTIONS] buttons marked
 * for the card, as many as its slot has room for. [compact]: a thin strip, buttons only.
 */
@Composable
internal fun HomeCard(home: HomeUi, actions: CarActions, compact: Boolean, onOpen: () -> Unit) {
    val confirming = remember { mutableStateOf<HomeButton?>(null) }
    val buttons = home.buttons.filter { it.onCard }.take(HomeConfig.CARD_ACTIONS)
    val target = LocalCarDimens.current.touchTarget
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 360.dp
        val perRow = if (wide) 2 else 1
        val showTiles = home.tiles.isNotEmpty() && !compact && maxHeight >= 220.dp
        val showHeader = !compact && maxHeight >= 160.dp
        // What's left once the header and values are drawn, in rows of buttons.
        val used = (if (showHeader) 44.dp else 0.dp) + (if (showTiles) 84.dp else 0.dp) + 40.dp
        val rows = if (compact) 1 else ((maxHeight - used) / (target + 12.dp)).toInt().coerceIn(if (buttons.isEmpty()) 0 else 1, 2)
        val shown = buttons.take(if (compact) (if (maxWidth >= 480.dp) 4 else 2) else rows * perRow)
        Column(Modifier.fillMaxSize().padding(cardPadding(if (compact) 12.dp else 20.dp)), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showHeader) {
                Row(Modifier.clip(MaterialTheme.shapes.medium).focusProperties { canFocus = confirming.value == null }.carClickable(MaterialTheme.shapes.medium, onClick = onOpen).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Home, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.home_app_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (showTiles || (shown.isEmpty() && home.tiles.isNotEmpty())) {
                val n = if (shown.isEmpty()) (if (wide) 4 else 2) else (if (wide) 3 else 2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    home.tiles.take(minOf(n, HomeConfig.CARD_TILES)).forEach { HomeTileView(it, Modifier.weight(1f)) }
                }
            }
            if (shown.isNotEmpty()) Spacer(Modifier.weight(1f))
            val chunk = if (compact) shown.size.coerceAtLeast(1) else perRow
            shown.chunked(chunk).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { b -> HomeActionButton(b, confirming.value, Modifier.weight(1f)) { tap(b, confirming, actions) } }
                    // An odd last row keeps the same button width.
                    repeat(chunk - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        ConfirmOverlay(confirming, actions, Modifier.fillMaxSize())
    }
}

/** The Home app: every value, then every button. */
@Composable
internal fun HomeScreen(home: HomeUi, actions: CarActions, modifier: Modifier) {
    val confirming = remember { mutableStateOf<HomeButton?>(null) }
    Box(modifier.fillMaxSize()) {
        if (home.isEmpty) {
            Text(stringResource(R.string.home_car_empty), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val perRow = when {
                maxWidth >= 900.dp -> 4
                maxWidth >= 600.dp -> 3
                else -> 2
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(home.tiles.chunked(perRow)) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { HomeTileView(it, Modifier.weight(1f)) }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (home.tiles.isNotEmpty() && home.buttons.isNotEmpty()) item { Spacer(Modifier.height(8.dp)) }
                items(home.buttons.chunked(perRow)) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { b -> HomeActionButton(b, confirming.value, Modifier.weight(1f)) { tap(b, confirming, actions) } }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        ConfirmOverlay(confirming, actions, Modifier.fillMaxSize())
    }
}

private fun tap(b: HomeButton, confirming: androidx.compose.runtime.MutableState<HomeButton?>, actions: CarActions) {
    if (b.running) return
    if (b.confirm) confirming.value = b else actions.runHomeAction(b.id)
}

/** [asking]: the button whose question is on screen, over this one; the knob stays on the question then. */
@Composable
private fun HomeActionButton(b: HomeButton, asking: HomeButton?, modifier: Modifier, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    // Once its question is answered, the knob is back on the button it came from.
    val focus = remember { FocusRequester() }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(asking?.id) {
        if (asking != null) asked = asking.id == b.id
        else if (asked) { asked = false; runCatching { focus.requestFocus() } }
    }
    val (bg, fg) = buttonColors(solid = true, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    Box(
        modifier.focusRequester(focus).focusProperties { canFocus = asking == null }.heightIn(min = LocalCarDimens.current.touchTarget).clip(shape)
            .background(bg)
            .carClickable(shape, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (b.running) CircularProgressIndicator(Modifier.size(28.dp), color = fg, strokeWidth = 3.dp)
        else ButtonText(b.label, MaterialTheme.typography.titleMedium, fg, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HomeTileView(t: HomeTileUi, modifier: Modifier) {
    Column(modifier.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 10.dp)) {
        val value = t.value?.let { if (t.unit.isBlank()) it else "$it ${t.unit}" } ?: "—"
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (t.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        Text(t.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Open the garage?" over the card or the screen, for actions marked to confirm. */
@Composable
internal fun ConfirmOverlay(confirming: androidx.compose.runtime.MutableState<HomeButton?>, actions: CarActions, modifier: Modifier) {
    val b by confirming
    val button = b ?: return
    var done by remember(button.id) { mutableStateOf(false) }
    // Knob / D-pad: on Cancel, so a second press by reflex runs nothing. The car's Back cancels too.
    val cancel = remember { FocusRequester() }
    LaunchedEffect(button.id) { runCatching { cancel.requestFocus() } }
    BackHandler { confirming.value = null }
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled = false) {}.padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.home_confirm_question, button.label), style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val target = LocalCarDimens.current.touchTarget
                val shape = MaterialTheme.shapes.large
                val (bg, fg) = buttonColors(solid = false, MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface)
                Box(
                    Modifier.focusRequester(cancel).heightIn(min = target).width(target * 2).clip(shape).background(bg)
                        .carClickable(shape) { confirming.value = null },
                    contentAlignment = Alignment.Center,
                ) { ButtonText(stringResource(R.string.common_cancel), MaterialTheme.typography.titleMedium, fg) }
                Box(
                    Modifier.heightIn(min = target).width(target * 2).clip(shape).background(MaterialTheme.colorScheme.primary)
                        .carClickable(shape) {
                            // One send per confirmation, however fast the second tap.
                            if (!done) { done = true; actions.runHomeAction(button.id) }
                            confirming.value = null
                        },
                    contentAlignment = Alignment.Center,
                ) { ButtonText(stringResource(R.string.home_confirm_run), MaterialTheme.typography.titleMedium, MaterialTheme.colorScheme.onPrimary) }
            }
        }
    }
}
