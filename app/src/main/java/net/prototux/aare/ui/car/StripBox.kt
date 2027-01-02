package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How wide the strip of [MessageLook.STRIP][net.prototux.aare.ui.theme.MessageLook] is on a screen [screenDp] wide:
 * centred and clear of a side bar, or on a narrow screen all of it.
 */
internal fun stripWidthDp(screenDp: Float): Float =
    if (screenDp < STRIP_FULL_BELOW) screenDp - 2 * STRIP_MARGIN
    else (screenDp * 0.6f).coerceAtLeast(640f).coerceAtMost(screenDp - 2 * SIDE_BAR_ROOM)

private const val STRIP_FULL_BELOW = 720f
private const val STRIP_MARGIN = 12f
private const val SIDE_BAR_ROOM = 112f

/**
 * [content], as wide as it is told, along the bottom of the screen, [bottomBar] above its edge. [modifier] places
 * it in the shell, which aligns banners to the top; filling the screen makes that not matter, and takes no touches.
 */
@Composable
internal fun StripBox(modifier: Modifier, bottomBar: Dp, content: @Composable (Dp) -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize().padding(bottom = bottomBar), contentAlignment = Alignment.BottomCenter) {
        content(stripWidthDp(maxWidth.value).dp)
    }
}
