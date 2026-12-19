package net.prototux.aare.ui.car

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/** At most this many apps are on the ring at once: with more, the rest wait behind it and come in as it turns. */
internal const val ORBIT_PLACES = 9

/** How far app [i] of [n] is from the front when the ring is turned to [turn], the short way round (-n/2..n/2). */
internal fun orbitOffset(i: Int, turn: Float, n: Int): Float {
    if (n <= 0) return 0f
    val d = (i - turn) / n
    return (d - floor(d + 0.5f)) * n
}

/** The angle of an app [offset] places from the front (0 in front, ±π at the back), past which it's hidden. */
internal fun orbitAngle(offset: Float, n: Int): Float = offset * (2 * PI.toFloat() / n.coerceIn(1, ORBIT_PLACES))

/**
 * The apps on a ring seen from the front and a little above, which turns: the chosen app is always the
 * one in front, at its full size, however many there are. The knob's turn and a sideways drag turn it.
 */
@Composable
internal fun AppOrbit(apps: List<CarAppEntry>, look: AppListLook, onOpen: (CarAppEntry) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val n = apps.size
        val ids = apps.map { it.id }
        val requesters = remember(ids) { ids.map { FocusRequester() } }
        var selected by remember(ids) { mutableIntStateOf(0) }
        // Counts what brings the ring to rest again, also on the app it was already on.
        var settle by remember { mutableIntStateOf(0) }
        val turn = remember(ids) { Animatable(0f) }
        var focused by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        FocusFirstApp(requesters) { focused }
        LaunchedEffect(ids, selected, settle) { turn.animateTo(turn.value + orbitOffset(selected, turn.value, n), tween(240)) }

        val colors = LocalListColors.current
        val scheme = MaterialTheme.colorScheme
        val strength = markStrength(focused)
        val icon = minOf(maxHeight * 0.21f, maxWidth * 0.14f)
        val across = maxWidth * 0.4f
        // Lying on the floor also on a tall screen, where it would be a circle seen from above.
        val deep = minOf(maxHeight * 0.24f, across * 0.45f)
        val middle = maxHeight * 0.47f
        val place = with(LocalDensity.current) { across.toPx() } * sin(orbitAngle(1f, n).coerceAtMost(PI.toFloat() / 2))
        val drag = rememberDraggableState { dx -> scope.launch { turn.snapTo(turn.value - dx / place) } }
        Spacer(Modifier.fillMaxSize().drawBehind {
            ring(Offset(size.width / 2, (middle + icon * 0.42f).toPx()), across.toPx() * 1.06f, deep.toPx() * 1.12f, colors, scheme.onSurface, strength)
        })
        OwnMark {
            Layout(
                modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.appListFocus(apps, requesters) { selected }
                    .draggable(drag, Orientation.Horizontal, onDragStopped = {
                        selected = turn.value.roundToInt().mod(n)
                        settle++
                        if (focused) runCatching { requesters[selected].requestFocus() }
                    }),
                content = {
                    apps.forEachIndexed { i, app ->
                        key(app.id) {
                            val on = i == selected
                            Column(
                                Modifier.width(icon * 2.1f).focusRequester(requesters[i]).onFocusChanged { if (it.isFocused) selected = i }
                                    .carClickable(MaterialTheme.shapes.large) { selected = i; onOpen(app) }
                                    .graphicsLayer {
                                        val angle = orbitAngle(orbitOffset(i, turn.value, n), n)
                                        val near = if (abs(angle) > PI) 0f else (cos(angle) + 1) / 2
                                        // Quick to shrink, so the one in front stands out and its neighbors don't cover those behind.
                                        scaleX = 0.45f + 0.55f * near * near * near
                                        scaleY = scaleX
                                        // Those waiting for their place fade in at the back.
                                        alpha = if (n <= ORBIT_PLACES) 0.45f + 0.55f * near
                                            else ((PI.toFloat() - abs(angle)) / 0.7f).coerceIn(0f, 1f) * (0.45f + 0.55f * near)
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(app.label, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (on && look.highlight == AppListHighlight.BAR) colors.onMark else scheme.onSurface,
                                    modifier = (if (on) Modifier.label(look.highlight, colors.mark.copy(alpha = strength), scheme.surfaceContainerLowest) else Modifier)
                                        .padding(horizontal = 14.dp, vertical = 5.dp))
                                Spacer(Modifier.height(8.dp))
                                AppIcon(app, icon.value.roundToInt())
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val items = measurables.map { it.measure(Constraints()) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    items.forEachIndexed { i, item ->
                        // Read here, so turning the ring only places the apps again.
                        val angle = orbitAngle(orbitOffset(i, turn.value, n), n)
                        val hidden = abs(angle) > PI
                        val x = constraints.maxWidth / 2f + across.toPx() * (if (hidden) 0f else sin(angle))
                        val y = middle.toPx() + deep.toPx() * (if (hidden) -1f else cos(angle))
                        // By the icon's centre: the name is above it.
                        item.place((x - item.width / 2f).roundToInt(), (y - item.height + icon.toPx() / 2).roundToInt(), if (hidden) -2f else cos(angle))
                    }
                }
            }
        }
    }
}

/** The name of the app in front, as the highlight has it. */
private fun Modifier.label(highlight: AppListHighlight, mark: Color, dark: Color): Modifier {
    val shape = RoundedCornerShape(8.dp)
    return when (highlight) {
        AppListHighlight.BOX -> drawBehind { glowFrame(mark, 8.dp.toPx()) }.background(dark, shape).border(2.dp, mark, shape)
        AppListHighlight.BAR -> background(mark, shape)
        AppListHighlight.TRAY, AppListHighlight.NONE -> this
    }
}

/** The ring on the floor, brighter towards the front, where its lit part is. */
private fun DrawScope.ring(centre: Offset, rx: Float, ry: Float, colors: ListColors, line: Color, strength: Float) {
    val corner = Offset(centre.x - rx, centre.y - ry)
    val box = Size(rx * 2, ry * 2)
    drawOval(Brush.verticalGradient(listOf(line.copy(alpha = 0.10f), Color.Transparent), corner.y, corner.y + ry * 1.2f), corner, box)
    drawOval(Brush.verticalGradient(listOf(colors.back.copy(alpha = 0.25f), colors.back.copy(alpha = 0.9f)), corner.y, corner.y + box.height), corner, box, style = Stroke(5.dp.toPx()))
    for ((w, a) in listOf(16.dp to 0.15f, 10.dp to 0.35f, 5.dp to 1f))
        drawArc(colors.mark.copy(alpha = a * strength), 74f, 32f, false, corner, box, style = Stroke(w.toPx(), cap = StrokeCap.Round))
    tray(Offset(centre.x, centre.y + ry + 22.dp.toPx()), rx * 0.55f, 12.dp.toPx(), colors.back, 0.6f)
}
