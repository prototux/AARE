package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import net.prototux.aare.ui.theme.AppsForm
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.MotionLook
import net.prototux.aare.ui.theme.OverMap

/**
 * The app list as a drawer ([AppsForm.DRAWER]): it opens over a part of the map or the app on the screen, at the bar's
 * side, and what was there goes on beside it. Only its place is decided here; the list is [Launcher]'s.
 */

/** What goes on beside the app list, [before] it was opened on [screen]; null: nothing does, and the list has the screen. */
internal fun CarUiState.behindDrawer(form: AppsForm, before: CarScreen?): CarScreen? {
    if (form != AppsForm.DRAWER || layout != CarLayout.TASKBAR || screen != CarScreen.Launcher) return null
    // Two thirds of a very small screen are too little for a list.
    if (maxOf(screenWidthDp, screenHeightDp) in 1 until DRAWER_MIN_SCREEN_DP) return null
    return before?.takeIf {
        when (it) {
            is CarScreen.App -> app(it.appId) != null
            CarScreen.Dashboard -> app(activeNavAppId)?.kind == CarAppKind.NAVIGATION
            CarScreen.Launcher -> false
        }
    }
}

/** The last screen that wasn't the app list. */
@Composable
internal fun rememberScreenBefore(screen: CarScreen): CarScreen? {
    val last = remember { arrayOfNulls<CarScreen>(1) }
    SideEffect { if (screen != CarScreen.Launcher) last[0] = screen }
    return last[0]
}

private const val DRAWER_SHARE = 2f / 3
private const val DRAWER_MIN_SCREEN_DP = 640

/**
 * Where the drawer lies in an area of [widthDp] x [heightDp]: two thirds of it, [marginDp] from its edges, on the bar's
 * side ([atEnd]), or at the bottom of an area higher than wide.
 */
internal fun drawerPlace(widthDp: Float, heightDp: Float, marginDp: Float, atEnd: Boolean): DashRect {
    val w = (widthDp - 2 * marginDp).coerceAtLeast(0f)
    val h = (heightDp - 2 * marginDp).coerceAtLeast(0f)
    if (heightDp > widthDp) return DashRect(marginDp, marginDp + h * (1 - DRAWER_SHARE), w, h * DRAWER_SHARE)
    return DashRect(if (atEnd) marginDp + w * (1 - DRAWER_SHARE) else marginDp, marginDp, w * DRAWER_SHARE, h)
}

/** What is behind the drawer goes on, but the knob stays out of it while [open]. */
internal fun Modifier.outOfReach(open: Boolean): Modifier =
    focusProperties { if (open) { onEnter = { cancelFocusChange() } } }.focusGroup()

/** The app list at [place] while [behind] goes on beside it. Back, or a touch there, closes it. */
@Composable
internal fun BoxScope.AppDrawer(state: CarUiState, actions: CarActions, behind: CarScreen?, place: DashRect, motion: MotionLook, focus: FocusRequester, onFocus: (Boolean) -> Unit) {
    val open = behind != null
    // Not through the actions: nothing is opened, what was there is still on.
    val close by rememberUpdatedState { if (behind != null) { state.screen = behind } }
    if (open) {
        BackHandler { close() }
        Box(Modifier.matchParentSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); close() } })
    }
    val times = motionTimes(motion)
    AnimatedVisibility(
        open, Modifier.snapTo(place),
        enter = if (times == null) EnterTransition.None else fadeIn(tween(times.inMs)),
        exit = if (times == null) ExitTransition.None else fadeOut(tween(times.outMs)),
    ) {
        DisposableEffect(Unit) { onDispose { onFocus(false) } }
        OverMap {
            Box(
                Modifier.fillMaxSize().onFocusChanged { onFocus(it.hasFocus) }.focusRequester(focus).rotaryArea()
                    .clip(RoundedCornerShape(LocalCarDimens.current.cardRadius)).background(MaterialTheme.colorScheme.surfaceContainerLow).holdsTouches(),
            ) { Launcher(state, actions, Modifier.fillMaxSize()) }
        }
    }
}
