package net.prototux.aare.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The setting called [title] that the search (or *Fix a problem*) led to: its page scrolls to it and marks it for a
 * moment. While it isn't on the page, that goes to [instead], the setting that brings it up.
 */
internal class Spotlight(private val title: String, private val instead: String? = null) {
    private var found = false
    private var standIn = false

    fun names(name: String): Boolean = name == title

    /** What the setting called [name] is to this; only the first of a name on a page counts. */
    fun take(name: String): Role? = when {
        name == title && !found -> Role.SETTING.also { found = true }
        name == instead && !standIn -> Role.INSTEAD.also { standIn = true }
        else -> null
    }

    /** Whether the one with [role] gets the light. Only once the whole page is there. */
    fun on(role: Role): Boolean = role == Role.SETTING || !found

    /** Whether the page has nothing to show for it, asked at the same time. */
    val lost: Boolean get() = !found && !standIn

    enum class Role { SETTING, INSTEAD }
}

internal val LocalSpotlight = compositionLocalOf<Spotlight?> { null }

/** How long a new page takes to be there, in ms. */
internal const val PAGE_FADES_IN = 250L

/** What shows from a setting's top on, so that one further down isn't left at the screen's edge with what belongs to it out of sight. */
private val ROOM_BELOW = 360.dp

/** For a setting called [title]: see [Spotlight]. */
@Composable
internal fun Modifier.spotlight(title: String): Modifier {
    val light = LocalSpotlight.current
    val role = remember(light) { light?.take(title) } ?: return this
    val place = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    val below = with(LocalDensity.current) { ROOM_BELOW.toPx() }
    LaunchedEffect(Unit) {
        delay(PAGE_FADES_IN)
        if (light?.on(role) != true) return@LaunchedEffect
        glow.snapTo(0.3f)
        place.bringIntoView(Rect(0f, 0f, 1f, below))
        glow.animateTo(0f, tween(durationMillis = 1_500, delayMillis = 1_500))
    }
    val color = MaterialTheme.colorScheme.primary
    return bringIntoViewRequester(place).drawBehind {
        // A little wider than the setting, whose text starts at its very edge.
        val side = 10.dp.toPx()
        val above = 4.dp.toPx()
        drawRoundRect(color.copy(alpha = glow.value), Offset(-side, -above), Size(size.width + 2 * side, size.height + 2 * above), CornerRadius(14.dp.toPx()))
    }
}
