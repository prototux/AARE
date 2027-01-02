package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import net.prototux.aare.ui.theme.Motion
import net.prototux.aare.ui.theme.MotionLook

/** How long a new screen takes to come, and the old one to go: a little sooner, so the two don't blend into each other. */
internal data class MotionTimes(val inMs: Int, val outMs: Int)

/** Null: at once. */
internal fun motionTimes(look: MotionLook): MotionTimes? {
    val ms = look.ms.coerceIn(0, MotionLook.MAX_MS)
    return if (look.kind == Motion.NONE || ms == 0) null else MotionTimes(ms, ms * 3 / 4)
}

/** How far into the car's screens this one is: a slide goes one way into them and the other way back. */
internal val CarScreen.depth: Int
    get() = when (this) {
        CarScreen.Dashboard -> 0
        CarScreen.Launcher -> 1
        is CarScreen.App -> 2
    }

/** The change from one screen to the next, as the theme moves. */
internal fun AnimatedContentTransitionScope<CarScreen>.screenChange(look: MotionLook): ContentTransform {
    val times = motionTimes(look) ?: return ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
    val fade = fadeIn(tween(times.inMs)) togetherWith fadeOut(tween(times.outMs))
    if (look.kind != Motion.SLIDE) return fade
    // A part of the way, with a fade: a map's own surface follows a slide a little late, which shows over the whole width.
    val way = if (targetState.depth >= initialState.depth) SlideDirection.Start else SlideDirection.End
    return (slideIntoContainer(way, tween(times.inMs)) { it / 4 } + fadeIn(tween(times.inMs))) togetherWith
        (slideOutOfContainer(way, tween(times.outMs)) { it / 4 } + fadeOut(tween(times.outMs)))
}
