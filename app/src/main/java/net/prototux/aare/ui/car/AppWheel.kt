package net.prototux.aare.ui.car

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt
import net.prototux.aare.ui.theme.LocalCarDimens

/** How the car's app list shows the apps (a setting). */
enum class AppListStyle(val id: String) {
    GRID("grid"),
    /** One column, the app in the middle the biggest, as cars driven by a knob do ([AppWheel]). */
    LIST("list");

    companion object {
        fun byId(id: String?): AppListStyle = entries.firstOrNull { it.id == id } ?: GRID
    }
}

/** A row's size in the list, [rows] rows away from the middle: full size there, smaller further away. */
internal fun wheelScale(rows: Float): Float = 1f - 0.45f * wheelFalloff(rows)

/** Likewise its opacity. */
internal fun wheelAlpha(rows: Float): Float = 1f - 0.6f * wheelFalloff(rows)

/** On the round glass only the chosen app is bigger, the others are alike... */
internal fun lensScale(rows: Float): Float = 1f - 0.36f * abs(rows).coerceAtMost(1f)

/** ...and five are seen: two on each side of it. */
internal fun lensAlpha(rows: Float): Float = (1f - 0.18f * abs(rows).coerceAtMost(1f)) * (3f - abs(rows)).coerceIn(0f, 1f)

/** 0 in the middle to 1 from [WHEEL_REACH] rows away, quicker at first so the middle row stands out. */
private fun wheelFalloff(rows: Float): Float {
    val x = (abs(rows) / WHEEL_REACH).coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x)
}

private const val WHEEL_REACH = 3f

/** How tall a row is in a list [height] tall: about five fit, within sizes that read well and are easy to hit (a [touch] target at least). */
internal fun wheelRowHeight(height: Dp, touch: Dp): Dp = (height / 5.5f).coerceIn(touch, maxOf(116.dp, touch))

/** The scroll, in pixels, that puts the row nearest to the middle exactly there (rows of [row] pixels, the first in the middle at 0). */
internal fun wheelSnap(scroll: Float, row: Float): Float = if (row <= 0f) scroll else (scroll / row).roundToInt() * row

/**
 * The apps in one line that moves past the middle of the screen, where the app is at its biggest;
 * the others get smaller on both sides of it. The knob's turn goes from app to app, its press opens the one
 * in the middle; a finger drags the list, which stops on an app, and a tap opens any app on it.
 * [look] says where the line goes and how the middle stands out.
 *
 * Not a lazy list on purpose: every row exists, so the knob's focus goes round from the last app to
 * the first and back (see [rotaryWrap]) as on any other screen, and there are only a few dozen apps.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppWheel(apps: List<CarAppEntry>, look: AppListLook, onOpen: (CarAppEntry) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // A tall, narrow screen has no room for a second column: the list alone, at the left.
        val shape = if (look.shape == AppListShape.SPLIT && maxWidth < 560.dp) AppListShape.LEFT else look.shape
        val arch = shape == AppListShape.ARCH
        val across = shape == AppListShape.CAROUSEL || arch
        val touch = LocalCarDimens.current.touchTarget
        val slot = if (arch) (maxWidth * 0.26f).coerceIn(120.dp, 260.dp) else if (across) (maxHeight * 0.5f).coerceIn(130.dp, 240.dp)
            else if (shape == AppListShape.LENS) (maxHeight / 6.2f).coerceIn(touch, maxOf(108.dp, touch)) else wheelRowHeight(maxHeight, touch)
        val room = if (across) maxWidth else maxHeight
        val density = LocalDensity.current
        // Whole pixels, as the rows are laid out: else a long list would stop a little off.
        val slotPx = with(density) { slot.roundToPx() }.toFloat()
        val scroll = rememberScrollState()
        val snap = remember(scroll, slotPx) {
            object : SnapLayoutInfoProvider {
                override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float =
                    wheelSnap(scroll.value + decayOffset, slotPx) - scroll.value
                override fun calculateSnapOffset(velocity: Float): Float = wheelSnap(scroll.value.toFloat(), slotPx) - scroll.value
            }
        }
        // The app that gets the knob's focus is brought to the middle, not just into view.
        val centred = remember {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                    offset - (containerSize - size) / 2
            }
        }
        // The filtered list starts again from its first app.
        val ids = apps.map { it.id }
        val requesters = remember(ids) { ids.map { FocusRequester() } }
        LaunchedEffect(ids) { scroll.scrollTo(0) }
        var focused by remember { mutableStateOf(false) }
        FocusFirstApp(requesters) { focused }
        // After a finger moved the list, the knob goes on from the app now in the middle, not from where it was.
        val dragged by scroll.interactionSource.collectIsDraggedAsState()
        var moved by remember { mutableStateOf(false) }
        LaunchedEffect(dragged) { if (dragged) moved = true }
        LaunchedEffect(moved, dragged, scroll.isScrollInProgress) {
            if (!moved || dragged || scroll.isScrollInProgress) return@LaunchedEffect
            moved = false
            if (focused) requesters.getOrNull((scroll.value / slotPx).roundToInt())?.let { runCatching { it.requestFocus() } }
        }

        val icon = if (arch) minOf(maxHeight * 0.27f, slot * 0.62f) else if (across) slot * 0.62f else if (shape == AppListShape.LENS) slot * 0.86f else slot * 0.74f
        // The round glass, round the chosen app's icon.
        val glass = minOf(maxHeight * 0.37f, maxWidth * 0.27f)
        val clock = shape == AppListShape.LENS && maxWidth >= 660.dp
        val clockAt = maxWidth - 140.dp
        // What the names leave free for it.
        val clockRoom = if (clock) START + minOf(WHEEL_WIDTH, maxWidth - START * 2) - (clockAt - 62.dp) else 0.dp
        // The dial's circle, through the icons' centres; the one in the middle is [lead] from the left edge.
        val radius = maxHeight * 0.78f
        val lead = when (shape) {
            AppListShape.ARC -> (maxHeight * 0.42f).coerceAtMost(maxWidth * 0.3f)
            AppListShape.LENS -> glass + START
            AppListShape.CENTRE -> (maxWidth - minOf(maxWidth, WHEEL_WIDTH)) / 2 + 16.dp + START + icon / 2
            else -> START * 2 + icon / 2
        }
        val scheme = MaterialTheme.colorScheme
        val tint = LocalListColors.current
        // The dial on the floor: the apps stand on its edge, the chosen one at its top, [archTop] down the screen.
        val archRadius = maxWidth * 0.8f
        val archTop = maxHeight * 0.39f
        val floor = archTop + icon / 2 + 5.dp
        val colors = DialColors(scheme.surfaceContainerHighest, if (arch) scheme.surfaceContainerLowest else scheme.surfaceContainerLow, tint.back, scheme.onSurface)
        if (arch) Spacer(Modifier.fillMaxSize().drawBehind {
            val middle = Offset(size.width / 2, (floor + archRadius).toPx())
            rotate(-90f, middle) { dial(middle, archRadius.toPx(), 0f, scroll.value / slotPx, slotPx, colors, depth = size.height * 0.42f) }
        })
        if (shape == AppListShape.LENS) Spacer(Modifier.fillMaxSize().drawBehind {
            lens(Offset(lead.toPx(), size.height / 2), glass.toPx(), scroll.value / slotPx, tint, scheme.onSurface,
                if (look.highlight == AppListHighlight.TRAY) markStrength(focused) else 0f, icon.toPx() * 0.5f)
            if (clock) farArc(scheme.onSurface)
        })
        if (clock) {
            val now = rememberNow(seconds = false)
            val (hour, minute) = remember(now) { Calendar.getInstance().apply { timeInMillis = now }.let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) } }
            Spacer(Modifier.fillMaxSize().drawBehind { smallClock(Offset(clockAt.toPx(), size.height / 2), 46.dp.toPx(), hour, minute, scheme.onSurface) })
        }
        if (shape == AppListShape.ARC) {
            Spacer(Modifier.fillMaxSize().drawBehind {
                dial(Offset((lead - radius).toPx(), size.height / 2), radius.toPx(), (icon / 2 + 16.dp).toPx(), scroll.value / slotPx, slotPx, colors)
            })
        }
        // The mark stays in the middle and the apps move under it.
        val strength = markStrength(focused)
        val onKnob = focused && CarFocusVisibility.keyInput
        val centre = shape == AppListShape.CENTRE
        val round = MaterialTheme.shapes.large
        val place = when {
            across -> Modifier.align(Alignment.Center).size(slot * 0.96f, icon + 88.dp)
            centre -> Modifier.align(Alignment.Center).padding(horizontal = 16.dp).widthIn(max = WHEEL_WIDTH).fillMaxWidth().height(slot)
            else -> Modifier.align(Alignment.CenterStart).padding(start = lead - icon / 2 - 14.dp).height(slot)
                .fillMaxWidth(if (shape == AppListShape.SPLIT && look.highlight == AppListHighlight.BOX) 0.56f else 1f)
        }
        val chosen by remember(ids, slotPx) { derivedStateOf { (scroll.value / slotPx).roundToInt().coerceIn(apps.indices) } }
        when (look.highlight.takeUnless { arch && it != AppListHighlight.TRAY }) {
            // On the floor dial the app's own ring lights up instead.
            null, AppListHighlight.NONE -> Unit
            AppListHighlight.BOX -> Box(place.then(if (across || centre) Modifier else Modifier.padding(end = START)).clip(round)
                .background(scheme.surfaceContainerHighest.copy(alpha = 0.75f))
                .border(if (onKnob) 3.dp else 2.dp, tint.mark.copy(alpha = if (onKnob) 1f else 0.6f * strength), round))
            AppListHighlight.BAR -> Box(place.clip(if (across) round else RoundedCornerShape(topStart = slot / 2, bottomStart = slot / 2)).background(
                if (across) Brush.verticalGradient(listOf(Color.Transparent, tint.mark.copy(alpha = 0.5f * strength)))
                else Brush.horizontalGradient(0f to tint.mark.copy(alpha = 0.65f * strength), 0.45f to tint.mark.copy(alpha = 0.3f * strength), 1f to Color.Transparent)))
            // Under the icon. The round glass has it inside.
            AppListHighlight.TRAY -> if (shape != AppListShape.LENS) Spacer(Modifier.fillMaxSize().drawBehind {
                if (across) tray(Offset(size.width / 2, if (arch) floor.toPx() else size.height / 2 + icon.toPx() * 0.36f), icon.toPx() * 1.1f, icon.toPx() * 0.16f, tint.mark, strength)
                else tray(Offset(lead.toPx(), size.height / 2 + icon.toPx() * 0.52f), icon.toPx() * 1.6f, slotPx * 0.2f, tint.mark, strength)
            })
        }
        // The light behind the app's ring, above the dial. Not drawn with the ring: what fades with a row is cut at its edges.
        if (arch && look.highlight != AppListHighlight.NONE) Spacer(Modifier.fillMaxSize().drawBehind {
            val at = Offset(size.width / 2, archTop.toPx() - icon.toPx() * 0.12f)
            val r = icon.toPx() * 1.05f
            val disc = Path().apply { addOval(Rect(Offset(size.width / 2, (floor + archRadius).toPx()), archRadius.toPx())) }
            clipPath(disc, ClipOp.Difference) {
                drawCircle(Brush.radialGradient(0.35f to tint.mark.copy(alpha = 0.7f * strength), 1f to Color.Transparent, center = at, radius = r), r, at)
            }
        })
        if (arch) Box(Modifier.fillMaxWidth().padding(top = floor + 48.dp, start = START, end = START), contentAlignment = Alignment.TopCenter) {
            Text(apps[chosen].label, style = MaterialTheme.typography.displaySmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (shape == AppListShape.SPLIT) {
            val big = minOf(maxHeight * 0.62f, maxWidth * 0.36f)
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.44f).align(Alignment.CenterEnd), contentAlignment = Alignment.Center) { BigIcon(apps[chosen], big) }
        }

        val line = Modifier.onFocusChanged { focused = it.hasFocus }.appListFocus(apps, requesters) { (scroll.value / slotPx).roundToInt() }
        val fling = rememberSnapFlingBehavior(snap)
        val ends = ((room - slot) / 2).coerceAtLeast(0.dp)
        val away = { i: Int -> i - scroll.value / slotPx }
        CompositionLocalProvider(LocalBringIntoViewSpec provides centred) { OwnMark {
            if (across) Row(
                Modifier.fillMaxSize().then(line).horizontalScroll(scroll, flingBehavior = fling).padding(horizontal = ends),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                apps.forEachIndexed { i, app ->
                    key(app.id) {
                        if (arch) Box(
                            Modifier.width(slot).fillMaxHeight().focusRequester(requesters[i]).carClickable(MaterialTheme.shapes.large) { onOpen(app) },
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(Modifier.padding(top = archTop - icon / 2).size(icon).graphicsLayer {
                                // Its ring on the dial's edge, whatever its size.
                                val ring = size.height / 2 * wheelScale(away(i)) + 5.dp.toPx()
                                val far = archRadius.toPx() + ring
                                translationY = (floor - archTop).toPx() - ring - arcShift(away(i) * slotPx, far)
                                scaleX = wheelScale(away(i)); scaleY = scaleX; alpha = wheelAlpha(away(i)).coerceAtLeast(0.7f)
                            }.drawBehind { bezel(if (i == chosen && look.highlight != AppListHighlight.NONE) tint.mark.copy(alpha = strength) else null, look.highlight == AppListHighlight.BAR) },
                                contentAlignment = Alignment.Center) { AppIcon(app, (icon.value * 0.66f).roundToInt()) }
                        } else Column(
                            Modifier.width(slot).focusRequester(requesters[i])
                                .carClickable(MaterialTheme.shapes.large) { onOpen(app) }.padding(vertical = 12.dp)
                                .graphicsLayer { scaleX = wheelScale(away(i)); scaleY = scaleX; alpha = wheelAlpha(away(i)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AppIcon(app, icon.value.roundToInt())
                            Spacer(Modifier.height(14.dp))
                            Text(app.label, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else Column(
                Modifier.fillMaxSize().then(line).verticalScroll(scroll, flingBehavior = fling).padding(vertical = ends),
                horizontalAlignment = if (shape == AppListShape.CENTRE) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                val row = when (shape) {
                    AppListShape.CENTRE -> Modifier.widthIn(max = WHEEL_WIDTH).fillMaxWidth().padding(horizontal = 16.dp)
                    AppListShape.SPLIT -> Modifier.fillMaxWidth(0.56f).padding(start = START)
                    else -> Modifier.padding(horizontal = START).widthIn(max = WHEEL_WIDTH).fillMaxWidth()
                }
                apps.forEachIndexed { i, app ->
                    key(app.id) {
                        Box(
                            Modifier.height(slot).then(row)
                                .focusRequester(requesters[i])
                                .carClickable(MaterialTheme.shapes.large) { onOpen(app) },
                        ) {
                            // Only the drawing follows the dial. The rows themselves start at the edge, one
                            // under the other: else a tilt to the left goes to one of them, or to the search
                            // box, instead of to the bar.
                            WheelRow(app, icon, end = when (shape) {
                                AppListShape.ARC -> lead - icon / 2 - START
                                // Short of the clock.
                                AppListShape.LENS -> lead - icon / 2 - START + clockRoom
                                else -> 16.dp
                            }, lens = shape == AppListShape.LENS, shift = {
                                when (shape) {
                                    AppListShape.ARC -> (lead - icon / 2).toPx() - START.toPx() * 2 + arcShift(away(i) * slotPx, radius.toPx())
                                    AppListShape.LENS -> (lead - icon / 2).toPx() - START.toPx() * 2
                                    else -> 0f
                                }
                            }) { away(i) }
                        }
                    }
                }
            }
        } }
    }
}

/** The chosen app's icon, big in a ring: the right half of [AppListShape.SPLIT]. */
@Composable
private fun BigIcon(app: CarAppEntry, size: Dp) {
    val ring = LocalListColors.current.mark
    Box(
        Modifier.size(size).drawBehind {
            drawCircle(Brush.radialGradient(0.6f to ring.copy(alpha = 0.05f), 1f to ring.copy(alpha = 0.3f)))
            drawCircle(ring, style = Stroke(3.dp.toPx()))
        },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(app, animationSpec = tween(220), label = "bigIcon") { AppIcon(it, (size.value * 0.56f).roundToInt()) }
    }
}

/** One app, drawn for its distance from the middle ([rows], read only when drawing). */
@Composable
private fun WheelRow(app: CarAppEntry, icon: Dp, end: Dp, lens: Boolean, shift: Density.() -> Float, rows: () -> Float) {
    Row(
        Modifier.fillMaxHeight().padding(start = START, end = end.coerceAtLeast(16.dp)).graphicsLayer {
            val away = rows()
            translationX = shift()
            scaleX = if (lens) lensScale(away) else wheelScale(away)
            scaleY = scaleX
            alpha = if (lens) lensAlpha(away) else wheelAlpha(away)
            // Around the icon's centre, so the icons stay in one line.
            transformOrigin = TransformOrigin(if (size.width > 0f) (icon.toPx() / 2) / size.width else 0f, 0.5f)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app, icon.value.roundToInt())
        Spacer(Modifier.width(if (lens) 16.dp else 28.dp))
        Text(app.label, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The metal ring round an app on the floor dial; [lit] (the chosen one) glows, [filled] inside too. */
private fun DrawScope.bezel(lit: Color?, filled: Boolean) {
    val r = size.minDimension / 2
    drawCircle(Color(0xFF101214), r)
    if (lit != null && filled) drawCircle(Brush.verticalGradient(listOf(lit, lit.copy(alpha = 0.55f * lit.alpha))), r * 0.9f)
    drawCircle(Brush.linearGradient(listOf(Color(0xFFE6E8EA), Color(0xFF6A6E72), Color(0xFFB9BDC1), Color(0xFF4A4D50))), r * 0.93f, style = Stroke(r * 0.12f))
    drawCircle(Color.Black.copy(alpha = 0.6f), r * 0.86f, style = Stroke(1.5.dp.toPx()))
    if (lit != null) drawCircle(lit, r, style = Stroke(2.dp.toPx()))
}

private val WHEEL_WIDTH = 640.dp

/** From the left edge to a row, as the search box above it, and from there to its icon. */
private val START = 24.dp
