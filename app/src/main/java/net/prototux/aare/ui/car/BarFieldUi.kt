package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.audio.Mix
import net.prototux.aare.audio.PcmTap
import net.prototux.aare.car.Calls
import net.prototux.aare.media.bandsFor
import net.prototux.aare.ui.theme.BarField
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.running
import kotlin.math.roundToInt

/**
 * The field in a bar along the bottom, [width] wide ([fieldFit]) and as high as a button: the call, the
 * next turn or the music ([fieldShows]), always as wide and with its buttons at the same places.
 * [dashboardMap]: the dashboard has the map, which shows the turn itself.
 */
@Composable
internal fun BarFieldUi(state: CarUiState, actions: CarActions, field: BarField, width: Dp, dashboardMap: Boolean) {
    val nav = state.app(state.activeNavAppId)
    val media = state.app(state.nowPlaying?.appId ?: state.activeMediaAppId)
    // While it rings, the call has its large card over the screen.
    val call = state.call?.takeIf { !it.ringing }
    val shows = fieldShows(
        field, call != null, state.trip != null || state.phoneGuidance != null,
        mapOnScreen(state.screen, nav?.id, state.secondaryAppId, dashboardMap), media != null,
    )
    if (field == BarField.DISPLAY) {
        // Dark by day too, as the displays of car stereos are.
        CarTheme(night = true) { DisplayField(state, actions, shows, call, nav, media, width) }
    } else {
        PillField(state, actions, shows, call, nav, media, width)
    }
}

// ---------------------------------------------------------------- pill

@Composable
private fun PillField(
    state: CarUiState, actions: CarActions, shows: FieldShows,
    call: CarCall?, nav: CarAppEntry?, media: CarAppEntry?, width: Dp,
) {
    val touch = LocalCarDimens.current.touchTarget
    val shape = RoundedCornerShape(percent = 50)
    val pill = Modifier.width(width).height(touch).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
    when {
        shows == FieldShows.CALL && call != null -> Row(pill, verticalAlignment = Alignment.CenterVertically) {
            val phone = state.apps.firstOrNull { it.kind == CarAppKind.PHONE }
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(shape).carClickable(shape, onClick = phone?.let { { actions.openApp(it) } }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val scheme = MaterialTheme.colorScheme
                Box(Modifier.size(touch).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Text(call.name.take(1), style = MaterialTheme.typography.headlineSmall, color = scheme.onPrimaryContainer)
                }
                FieldText(stringResource(R.string.phone_in_call_elapsed, call.name, callTime(call)))
            }
            HangUp(state, actions, call, CircleShape)
        }
        shows == FieldShows.TURN -> Row(
            pill.carClickable(shape, onClick = nav?.let { { actions.openApp(it) } }), verticalAlignment = Alignment.CenterVertically,
        ) {
            TurnBadge(state, touch, touch * 0.62f)
            FieldText(turnText(state))
        }
        else -> Row(pill, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(touch).clip(CircleShape).carClickable(CircleShape) { media?.let(actions::openApp) ?: actions.openLauncher() },
                contentAlignment = Alignment.Center,
            ) {
                if (media != null) AppIcon(media, touch.value.roundToInt())
                else Icon(Icons.Rounded.MusicNote, stringResource(R.string.dash_menu_apps), Modifier.size(LocalCarDimens.current.iconSize), MaterialTheme.colorScheme.onSurface)
            }
            if (media == null) FieldText(stringResource(R.string.media_nothing_playing))
            else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (fieldHasPrevious(width, touch)) {
                    RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false) { actions.mediaPrevious() }
                }
                RoundIcon(playSymbol(state), stringResource(R.string.media_action_play_pause), filled = false) { actions.mediaPlayPause() }
                RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false) { actions.mediaNext() }
            }
        }
    }
}

@Composable
private fun RowScope.FieldText(text: String) =
    Text(text, Modifier.weight(1f).padding(start = 16.dp, end = 20.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

// ---------------------------------------------------------------- display

@Composable
private fun DisplayField(
    state: CarUiState, actions: CarActions, shows: FieldShows,
    call: CarCall?, nav: CarAppEntry?, media: CarAppEntry?, width: Dp,
) {
    val touch = LocalCarDimens.current.touchTarget
    val lit = LocalCarColors.current.running
    val np = state.nowPlaying
    Row(Modifier.width(width).height(touch).litDisplay(), verticalAlignment = Alignment.CenterVertically) {
        when {
            shows == FieldShows.CALL && call != null -> {
                DisplayText(call.name, callTime(call), state.apps.firstOrNull { it.kind == CarAppKind.PHONE }?.let { { actions.openApp(it) } })
                HangUp(state, actions, call, MaterialTheme.shapes.small)
            }
            shows == FieldShows.TURN -> {
                val lines = turnLines(state)
                DisplayText(lines.firstOrNull().orEmpty(), lines.drop(1).joinToString(" "), nav?.let { { actions.openApp(it) } })
            }
            else -> {
                DisplayText(
                    np?.title ?: stringResource(R.string.media_nothing_playing), np?.subtitle ?: media?.label.orEmpty(),
                    onClick = { media?.let(actions::openApp) ?: actions.openLauncher() },
                )
                if (fieldHasLevels(width, touch)) Levels(state, Modifier.padding(horizontal = LEVELS_GAP).size(LEVELS_WIDTH, touch * 0.7f))
                Spacer(Modifier.width(2.dp).height(touch * 0.8f).background(lit.copy(alpha = 0.3f)))
                DisplayButton(playSymbol(state), stringResource(R.string.media_action_play_pause), lit) { actions.mediaPlayPause() }
                DisplayButton(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), lit) { actions.mediaNext() }
            }
        }
    }
}

/** The dark glass of a display, in the colours of the night. */
@Composable
internal fun Modifier.litDisplay(): Modifier {
    val shape = MaterialTheme.shapes.small
    val glass = lerp(Color.Black, LocalCarColors.current.running, 0.05f)
    return clip(shape).background(glass).border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
}

/** Two lines in capitals, the first one brighter: what it is and who it's by. */
@Composable
private fun RowScope.DisplayText(first: String, second: String, onClick: (() -> Unit)?) {
    val lit = LocalCarColors.current.running
    val shape = MaterialTheme.shapes.small
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(shape).carClickable(shape, onClick = onClick).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(first.uppercase(), style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.5.sp), color = lit, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (second.isNotBlank()) {
            Text(second.uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.5.sp), color = lerp(lit, Color.White, 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DisplayButton(symbol: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    val shape = MaterialTheme.shapes.small
    Box(Modifier.size(d.touchTarget).clip(shape).carClickable(shape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(symbol, label, Modifier.size(d.iconSize), tint)
    }
}

/**
 * The levels of the music as columns of light blocks, from what the dashboard's visualizer draws
 * (not while driving, like there), cut into blocks by the display's lines over it. Without the
 * sound, how far the track is, in blocks too.
 */
@Composable
private fun Levels(state: CarUiState, modifier: Modifier) {
    val lit = LocalCarColors.current.running
    val sound by PcmTap.format.collectAsState()
    if (state.drivingRestricted || sound == null || state.nowPlaying?.playing != true) {
        ProgressBlocks(state.nowPlaying, lit, modifier)
        return
    }
    val glass = lerp(Color.Black, lit, 0.05f)
    val columns = bandsFor(LEVELS_WIDTH)
    Box(modifier.drawBehind { drawRect(lit.copy(alpha = 0.14f)) }.drawWithContent {
        drawContent()
        val line = 2.dp.toPx()
        for (i in 1..columns) drawRect(glass, Offset(i * size.width / columns - line / 2, 0f), Size(line, size.height))
        for (i in 1 until LEVEL_ROWS) drawRect(glass, Offset(0f, i * size.height / LEVEL_ROWS - line / 2), Size(size.width, line))
    }) { LocalDashCardHooks.current.visualizer(Modifier.fillMaxSize(), Mix.MONO, encodeColor(lit.toArgb())) }
}

/** The track's progress: a row of blocks, drawn again only when the next one lights up. */
@Composable
private fun ProgressBlocks(np: NowPlaying?, lit: Color, modifier: Modifier) {
    val count by produceState(0, np?.positionMs, np?.durationMs, np?.playing, np?.updatedAtMs) {
        if (np == null) { value = 0; return@produceState }
        while (true) {
            val part = mediaProgress(np.positionMs, np.durationMs, np.playing, np.updatedAtMs, android.os.SystemClock.elapsedRealtime())
            value = (part * PROGRESS_BLOCKS).roundToInt()
            if (!np.playing) break
            delay(1_000)
        }
    }
    Box(modifier.drawBehind {
        val slot = size.width / PROGRESS_BLOCKS
        val height = 14.dp.toPx()
        for (i in 0 until PROGRESS_BLOCKS) {
            drawRoundRect(lit.copy(alpha = if (i < count) 1f else 0.14f), Offset(i * slot, (size.height - height) / 2), Size(slot * 0.74f, height), CornerRadius(1.dp.toPx()))
        }
    })
}

private const val LEVEL_ROWS = 8
private const val PROGRESS_BLOCKS = 14

// ---------------------------------------------------------------- both

private fun playSymbol(state: CarUiState): ImageVector = if (state.nowPlaying?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow

/** How long the call has been going on, as 2:14. */
@Composable
private fun callTime(call: CarCall): String {
    val elapsed by produceState((System.currentTimeMillis() - call.sinceMs) / 1000, call.sinceMs) {
        while (true) { value = (System.currentTimeMillis() - call.sinceMs) / 1000; delay(1_000) }
    }
    return "${elapsed / 60}:${"%02d".format(elapsed % 60)}"
}

/**
 * The button that ends the call in the field. While it's there the floating call strip isn't
 * ([CarUiState.phoneCardsShown]), and the knob goes to it once the call is picked up, as it would to
 * the strip's: claimed as the field is drawn, before a strip of the same moment asks for it.
 */
@Composable
private fun HangUp(state: CarUiState, actions: CarActions, call: CarCall, shape: Shape) {
    DisposableEffect(state) {
        state.phoneCardsShown++
        onDispose { state.phoneCardsShown-- }
    }
    if (!Calls.canEnd) return
    val focus = remember { FocusRequester() }
    var claimed by remember(call.sinceMs) { mutableStateOf(false) }
    DisposableEffect(call.sinceMs) {
        claimed = state.takeHangUpFocus(call)
        onDispose {}
    }
    LaunchedEffect(claimed) { if (claimed) runCatching { focus.requestFocus() } }
    val d = LocalCarDimens.current
    Box(
        Modifier.size(d.touchTarget).focusRequester(focus).clip(shape).background(LocalCarColors.current.decline).carClickable(shape) { actions.endCall() },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.CallEnd, stringResource(R.string.phone_action_hang_up), Modifier.size(d.iconSize), LocalCarColors.current.onCall) }
}
