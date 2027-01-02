package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.paint
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin

/** True inside the layout editor: the cards are shown but not used, so they aren't knob panes. */
internal val LocalDashEditing = staticCompositionLocalOf { false }

/**
 * True on a saved layout (and in the editor), where a card can be any size: its text shrinks to
 * fit and a narrow card tightens up. False on the automatic layout, which draws the cards exactly
 * as it always has.
 */
internal val LocalDashFit = staticCompositionLocalOf { false }

/** True while the layout shelf previews layouts on the dashboard (see DashLayoutShelf). */
internal val LocalDashPreviewing = staticCompositionLocalOf { false }

/**
 * A dashboard card. On a car with a rotary knob, whenever focus enters the card's area (a tilt,
 * a turn on a turn-only knob, or focus returning to the dashboard) the card glows for
 * [CARD_GLOW_MS] (or until the next turn or tilt), then the focus ring on the focused item—or on
 * the card itself when it's a single clickable item—stays visible. Cards with nothing focusable
 * stay non-focusable, and touch or D-pad-only head units keep the plain focus ring with no glow.
 *
 * The theme's [net.prototux.aare.ui.theme.CardLook] says how it looks; [title] is the card's name, for
 * themes that show one.
 */
@Composable
internal fun Card(modifier: Modifier, onClick: (() -> Unit)? = null, title: String? = null, content: @Composable () -> Unit) {
    val r = LocalCarDimens.current.cardRadius
    // On the dashboard, the card's corners as set in its layout (the theme's unless changed).
    val shape = LocalCardShape.current ?: RoundedCornerShape(r)
    val border = LocalCarSkin.current.card.line
    // A background of its own (the layout editor's): the theme's surfaces and text follow it (cardScheme).
    val own = LocalCardColor.current
    val image = LocalCardImage.current
    val ownBorder = LocalCardBorder.current
    val picture = remember(image) { image?.let(::BitmapPainter) }
    val editing = LocalDashEditing.current
    // Under the layout shelf's preview the cards are only looked at: no glow, no knob area (the shelf has the knob).
    val previewing = LocalDashPreviewing.current && CarFocusVisibility.rotary
    var focusState by remember { mutableStateOf(CardFocusState()) }
    var expiredGlowId by remember { mutableIntStateOf(0) }
    LaunchedEffect(focusState.glowId, CarFocusVisibility.keyInput, editing) {
        val id = focusState.glowId
        if (id == 0 || focusState.landedOn < 0) return@LaunchedEffect
        if (!CarFocusVisibility.keyInput || editing) { expiredGlowId = id; return@LaunchedEffect }
        delay(CARD_GLOW_MS)
        expiredGlowId = id
    }
    val savedLayout = LocalDashFit.current
    val glowing by remember(editing, savedLayout, previewing) {
        derivedStateOf {
            !previewing && cardShouldGlow(
                rotary = CarFocusVisibility.rotary,
                savedLayout = savedLayout,
                keyInput = CarFocusVisibility.keyInput,
                editing = editing,
                fresh = focusState.glowId != expiredGlowId,
                landedOn = focusState.landedOn,
                knobMoves = CarFocusVisibility.knobMoves,
            )
        }
    }
    val glow by animateFloatAsState(if (glowing) 1f else 0f, tween(if (glowing) 120 else 350), label = "cardGlow")
    val color = MaterialTheme.colorScheme.primary
    val fill = cardFill(own)
    CompositionLocalProvider(LocalCardGlowing provides (glowing || previewing)) {
        Box(
            modifier
                .onFocusChanged {
                    focusState = nextCardFocusState(
                        current = focusState,
                        hasFocus = it.hasFocus,
                        knobMoves = CarFocusVisibility.knobMoves,
                        rotary = CarFocusVisibility.rotary,
                        wrapping = RotaryAreas.wrapping,
                        editing = editing,
                    )
                }
                // Its own knob area: turning stays on the card's buttons, a tilt goes to the next card.
                .let { if (previewing) it else it.rotaryArea() }
                .clip(shape)
                .let { if (picture != null) it.paint(picture, sizeToIntrinsics = false, contentScale = ContentScale.Crop) else it }
                .background(fill)
                .cardTexture(fill, patterned = picture == null)
                .let { if (border > 0.dp && ownBorder == null) it.border(border, MaterialTheme.colorScheme.outline, shape) else it }
                .carClickable(shape, card = true, onClick = onClick)
                .cardEdge(shape, marked = ownBorder == null)
                .drawWithContent {
                    drawContent()
                    // Its own line, over the content and under the focus ring (half the stroke is clipped off).
                    if (ownBorder != null) drawOutline(shape.createOutline(size, layoutDirection, this), ownBorder.color, style = Stroke(ownBorder.width.toPx() * 2))
                    if (glow > 0f) {
                        val outline = shape.createOutline(size, layoutDirection, this)
                        drawOutline(outline, color.copy(alpha = 0.14f * glow))
                        // Half of the stroke is clipped off: 4 dp inside the card's edge.
                        drawOutline(outline, color.copy(alpha = glow), style = Stroke(8.dp.toPx()))
                    }
                },
        ) {
            CompositionLocalProvider(LocalCardShape provides null, LocalCardOutline provides shape, LocalCardColor provides null, LocalCardImage provides null, LocalCardBorder provides null) {
                // One branch either way, so dragging the opacity doesn't re-create the card's content.
                val scheme = MaterialTheme.colorScheme
                val cardScheme = remember(scheme, own) { own?.let { cardScheme(scheme, it) } ?: scheme }
                MaterialTheme(colorScheme = cardScheme) {
                    CompositionLocalProvider(LocalContentColor provides cardScheme.onSurface) { TitledContent(title, content) }
                }
            }
        }
    }
}
