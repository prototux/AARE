package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.templates.CarFormat
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.carSurfaceColor

/**
 * The classic layout, like Android Auto's from 2019 to 2022: the clock and the phone's status along
 * the top, apps full screen, the app grid as the home screen, and a bar along the bottom with the
 * home button, a pill for what goes on elsewhere (the next turn, or the music and its controls),
 * the notifications and the voice button.
 */
@Composable
internal fun ClassicShell(
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    overlay: @Composable (Modifier) -> Unit,
    /** Insets the UI into the head unit's visible area (the codec frame minus its margins). */
    modifier: Modifier = Modifier,
) {
    Surface(color = carSurfaceColor(), contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize().carBackdrop()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(modifier)) {
            val width = maxWidth
            // What the theme's layouts share: all between the status and the bar.
            val ratio = width / (maxHeight - 40.dp - if (state.barHideable) 0.dp else classicBarHeight()).coerceAtLeast(1.dp)
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.chrome.clock) Clock()
                    Spacer(Modifier.weight(1f))
                    PhoneStatusIcons(state.chrome)
                }
                ContentArea(state, actions, appContent, navMap, Modifier.weight(1f).fillMaxWidth(), launcherHome = true)
                if (!state.barHideable) BottomBar(state, actions, width, ratio)
            }
            // The bar hidden behind its button (a setting): the content reaches the bottom of the screen.
            if (state.barHideable) {
                HiddenBar(state, actions, DpSize(maxWidth, maxHeight), barButtonDefaultX(bottom = true, onRight = false), Alignment.BottomCenter) {
                    BottomBar(state, actions, width, ratio)
                }
            }
            overlay(Modifier.align(Alignment.BottomCenter))
            val bar = if (state.barHideable) 0.dp else classicBarHeight()
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter), bottomBar = bar) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter), bottomBar = bar)
        }
    }
}

/** As high as its buttons and a little more. */
@Composable
private fun classicBarHeight(): Dp = LocalCarDimens.current.touchTarget + 8.dp

/** The bar, [width] long. */
@Composable
private fun BottomBar(state: CarUiState, actions: CarActions, width: Dp, ratio: Float) {
    val touch = LocalCarDimens.current.touchTarget
    val thickness = classicBarHeight()
    val look = LocalCarSkin.current.bar
    // Buttons at both ends here, the status is at the top of the screen.
    val shape = barShape(look.form, BarEdge.BOTTOM, width, thickness, touch, strip = 12.dp).let { it.copy(insets = it.insets.copy(status = it.insets.buttons)) }
    val strip = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
    // Home, the layout switch, the bell and the voice button, each with the gap before the next.
    val buttons = if (state.canPickDashLayout()) 4 else 3
    val field = fieldFit(look.field, width, rest = shape.insets.length + (touch + FIELD_GAP) * buttons, touch)
    Row(
        Modifier.bar(shape, thickness, statusFirst = false, overContent = barOverContent(state), strip).rotaryArea(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FIELD_GAP),
    ) {
        RoundIcon(Icons.Rounded.RadioButtonChecked, stringResource(R.string.dash_menu_home), filled = false) { actions.goHome() }
        Box(Modifier.weight(1f)) {
            // The home screen here is the app grid, without a map.
            if (field != null) BarFieldUi(state, actions, look.field, field.width, dashboardMap = false) else ActivityPill(state, actions)
        }
        LayoutSwitchButton(state, actions, ratio)
        NotificationBell(state) { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }
        MicButton(state.listening, stop = state.voiceButtonIsStop, form = shape.form) { actions.assistant() }
    }
}

/**
 * What goes on away from the screen: the next turn while not on the navigation app, else the music
 * and its controls while not on the music app, else nothing.
 */
@Composable
private fun ActivityPill(state: CarUiState, actions: CarActions) {
    val screen = (state.screen as? CarScreen.App)?.appId
    val nav = state.app(state.activeNavAppId)
    val np = state.nowPlaying
    val media = state.app(np?.appId ?: state.activeMediaAppId)
    val guiding = state.trip != null || state.phoneGuidance != null
    val pillShape = RoundedCornerShape(percent = 50)
    val pill = Modifier.height(LocalCarDimens.current.touchTarget).clip(pillShape)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    when {
        guiding && (nav == null || screen != nav.id) -> Row(
            pill.carClickable(pillShape) { nav?.let(actions::openApp) }.padding(start = 8.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TurnBadge(state)
            Spacer(Modifier.width(12.dp))
            Text(turnText(state), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        media != null && screen != media.id -> Row(pill.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(LocalCarDimens.current.touchTarget).clip(CircleShape).carClickable(CircleShape) { actions.openApp(media) },
                contentAlignment = Alignment.Center) { AppIcon(media, 52) }
            RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false) { actions.mediaPrevious() }
            RoundIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(R.string.media_action_play_pause), filled = false) { actions.mediaPlayPause() }
            RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false) { actions.mediaNext() }
        }
    }
}

/** The turn arrow in a green circle: the phone app's own [arrow], or a plain one. */
@Composable
internal fun TurnBadge(state: CarUiState, size: Dp = 52.dp, arrow: Dp = 32.dp) {
    val colors = LocalCarColors.current
    Box(Modifier.size(size).clip(CircleShape).background(colors.accept), contentAlignment = Alignment.Center) {
        val phone = state.phoneGuidance
        if (state.trip == null && phone?.arrow != null) {
            PhoneArrow(phone, colors.onCall, Modifier.size(arrow))
        } else {
            Icon(Icons.Rounded.Navigation, null, tint = colors.onCall, modifier = Modifier.size(arrow))
        }
    }
}

/** "1000 ft • Charleston Rd.": the distance to the next turn and its road. */
internal fun turnText(state: CarUiState): String = turnLines(state).joinToString(" • ")

/** The distance to the next turn and its road, those of them that are known. */
internal fun turnLines(state: CarUiState): List<String> {
    val trip = state.trip
    if (trip != null) {
        val distance = trip.stepTravelEstimates.firstOrNull()?.remainingDistance?.let { CarFormat.distance(it.displayDistance, it.displayUnit) }
        val step = trip.steps.firstOrNull()
        val road = (step?.road ?: step?.cue ?: trip.currentRoad)?.toString()
        return listOfNotNull(distance, road?.takeIf { it.isNotBlank() })
    }
    val g = state.phoneGuidance ?: return emptyList()
    return listOf(g.primary, g.secondary).filter { it.isNotBlank() }
}
