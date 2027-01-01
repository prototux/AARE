package net.prototux.aare.ui.car

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.asin
import kotlin.math.hypot
import kotlin.math.roundToInt
import net.prototux.aare.R

/**
 * The app list in its [look]: one that moves past its middle ([AppWheel]) one the mark moves over ([AppMenu]), or a ring that turns ([AppOrbit]).
 * For a knob that only turns, which has no other way out of a list that goes round, it ends in an entry for [onBack]
 * (null: the turns go on past the list's ends instead). One turn back from the first app, it's also the nearest.
 */
@Composable
internal fun AppList(apps: List<CarAppEntry>, look: AppListLook, onOpen: (CarAppEntry) -> Unit, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    // Once there it stays until the list closes: the knob's first tilt doesn't take it away under the driver.
    var withBack by remember { mutableStateOf(false) }
    val wanted = onBack != null && listNeedsBack(CarFocusVisibility.rotary, CarFocusVisibility.tilt)
    LaunchedEffect(wanted) { if (wanted) withBack = true }
    val label = stringResource(R.string.common_back)
    val entries = if (onBack != null && apps.isNotEmpty() && (wanted || withBack)) apps + remember(label) { CarAppEntry(LIST_BACK, "", label, null, CarAppKind.EXIT) } else apps
    AppListIn(entries, look, { if (it.id == LIST_BACK) onBack?.invoke() else onOpen(it) }, modifier)
}

/** How tall a row of the menu is: the smallest that's hit without looking while driving. */
private val MENU_ROW = 76.dp

/** The [CarAppEntry.id] of the list's own way out, which isn't an app. */
internal const val LIST_BACK = "aare:list_back"

/** Whether the app list needs its own way out: for a knob not known to tilt. A touch or a D-pad finds the bar by itself. */
internal fun listNeedsBack(rotary: Boolean, tilt: Boolean): Boolean = rotary && !tilt

/** Whether the app list has a dashboard to go back to: in Classic the list is the home screen itself. */
internal fun launcherHasBack(layout: CarLayout): Boolean = layout != CarLayout.CLASSIC

@Composable
private fun AppListIn(apps: List<CarAppEntry>, look: AppListLook, onOpen: (CarAppEntry) -> Unit, modifier: Modifier) = when {
    apps.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.common_no_items), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Keyed: another shape chosen while the list is open starts afresh, with the knob on an app.
    else -> key(look.shape) {
        CompositionLocalProvider(LocalListColors provides listColors(look)) {
            when (look.shape) {
                AppListShape.KNOB, AppListShape.CARDS -> AppMenu(apps, look, onOpen, modifier)
                AppListShape.ORBIT -> AppOrbit(apps, look, onOpen, modifier)
                else -> AppWheel(apps, look, onOpen, modifier)
            }
        }
    }
}

/**
 * The knob's focus in an app list, an area of its own ([rotaryArea]): turns go round the apps. Left to
 * itself the focus enters at the first app in view, somewhere in the list. Going round from the last app
 * it enters at the first; coming back from the bar or the search, at the [current] one. (Walking back
 * into the list takes its last app, as usual.) With its own way out it goes round for any knob.
 */
internal fun Modifier.appListFocus(apps: List<CarAppEntry>, requesters: List<FocusRequester>, current: () -> Int): Modifier = rotaryArea(loops = apps.lastOrNull()?.id == LIST_BACK)
    .focusProperties {
        onEnter = {
            if (requestedFocusDirection != FocusDirection.Previous) {
                requesters.getOrNull(if (RotaryAreas.wrapping) 0 else current())?.requestFocus()
            }
        }
    }.focusGroup()

/** Opening the list puts the knob on an app. Asked again when the first detent ends touch mode, where the focus can't be taken (see ContentArea). */
@Composable
internal fun FocusFirstApp(requesters: List<FocusRequester>, focused: () -> Boolean) {
    val inputMode = LocalInputModeManager.current.inputMode
    LaunchedEffect(inputMode) { if (!focused()) runCatching { requesters.first().requestFocus() } }
}

/** The list draws its own mark, always and for touch too: no focus ring nor grey on the rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OwnMark(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalCardGlowing provides true, LocalRippleConfiguration provides null, content = content)

/** How strong the mark is: paler while the knob is elsewhere (the bar, the search). */
internal fun markStrength(focused: Boolean): Float = if (focused || !CarFocusVisibility.keyInput) 1f else 0.4f

/**
 * The apps in place, with the mark moving from one to the next, as in older knob menus; the list only
 * moves when there are more than fit. The knob's press opens the marked app, a tap any of them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppMenu(apps: List<CarAppEntry>, look: AppListLook, onOpen: (CarAppEntry) -> Unit, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val ids = apps.map { it.id }
        val requesters = remember(ids) { ids.map { FocusRequester() } }
        var selected by remember(ids) { mutableIntStateOf(0) }
        var focused by remember { mutableStateOf(false) }
        val scroll = rememberScrollState()
        LaunchedEffect(ids) { scroll.scrollTo(0) }
        FocusFirstApp(requesters) { focused }
        val list = Modifier.onFocusChanged { focused = it.hasFocus }.appListFocus(apps, requesters) { selected }
        val item = { i: Int ->
            Modifier.focusRequester(requesters[i]).onFocusChanged { if (it.isFocused) selected = i }
                .carClickable(RoundedCornerShape(0.dp)) { selected = i; onOpen(apps[i]) }
        }
        val knob = look.shape == AppListShape.KNOB
        val fit = if (knob) MENU_ROW
            else ((maxWidth - 40.dp) / (maxWidth / 150.dp).toInt().coerceIn(2, 6)).coerceAtMost(maxHeight * 0.42f)
        // Whole pixels, as the apps are laid out: else the mark would be a little off at the end of a long list.
        val density = LocalDensity.current
        val slot = with(density) { fit.roundToPx().toDp() }
        val room = if (knob) maxHeight else maxWidth
        val ends = ((room - slot * apps.size) / 2).coerceAtLeast(if (knob) 24.dp else 20.dp)
        val mark = animateFloatAsState(selected.toFloat(), tween(140), label = "appMark")
        // With more apps than fit, the marked one stays in the middle and the list moves, except near its
        // ends. The list follows the mark's own movement, so the two never drift apart.
        LaunchedEffect(ids, slot, room) {
            snapshotFlow { mark.value }.collect { at -> scroll.scrollTo(with(density) { menuScroll(at, slot.toPx(), ends.toPx(), room.toPx()) }) }
        }
        // Dragged until the marked app is out of sight: the mark goes to the one nearest the middle.
        LaunchedEffect(scroll.isScrollInProgress) {
            if (scroll.isScrollInProgress || mark.value != selected.toFloat()) return@LaunchedEffect
            with(density) {
                val at = ends.toPx() + slot.toPx() * (selected + 0.5f) - scroll.value
                if (at < 0f || at > room.toPx()) {
                    selected = ((scroll.value + room.toPx() / 2 - ends.toPx()) / slot.toPx()).toInt().coerceIn(apps.indices)
                    if (focused) runCatching { requesters[selected].requestFocus() }
                }
            }
        }
        val still = remember { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f } }
        CompositionLocalProvider(LocalBringIntoViewSpec provides still) { OwnMark {
            if (knob) KnobMenu(apps, look.highlight, selected, { mark.value }, markStrength(focused), scroll, list, item, maxWidth, maxHeight, slot, ends)
            else CardMenu(apps, look.highlight, selected, { mark.value }, markStrength(focused), scroll, list, item, maxWidth, maxHeight, slot, ends)
        } }
    }
}

/** Where a menu is scrolled to for the app [at] (a fraction while the mark moves) to be in the middle, or as near as its start allows. */
internal fun menuScroll(at: Float, slot: Float, ends: Float, room: Float): Int = (ends + slot * (at + 0.5f) - room / 2).coerceAtLeast(0f).roundToInt()

/** Fades the list out where there's more of it. */
private fun Modifier.fadeEnds(scroll: ScrollState, vertical: Boolean): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val length = if (vertical) size.height else size.width
    val stops = arrayOf(0f to (if (scroll.canScrollBackward) Color.Transparent else Color.Black), 0.14f to Color.Black, 0.86f to Color.Black,
        1f to (if (scroll.canScrollForward) Color.Transparent else Color.Black))
    drawRect(if (vertical) Brush.verticalGradient(*stops, startY = 0f, endY = length) else Brush.horizontalGradient(*stops, startX = 0f, endX = length), blendMode = BlendMode.DstIn)
}

/** Room at the end of the names for the search button in the corner. */
private val MENU_END = 84.dp

/** Names only, beside a knob with the marked app's icon, tied to the mark by a line. */
@Composable
private fun KnobMenu(
    apps: List<CarAppEntry>, highlight: AppListHighlight, selected: Int, mark: () -> Float, strength: Float,
    scroll: ScrollState, list: Modifier, item: (Int) -> Modifier, width: Dp, height: Dp, slot: Dp, ends: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = LocalListColors.current
    val row = slot
    val top = ends
    val knob = (height * 0.15f).coerceAtMost(width * 0.11f)
    val edge = (height * 0.27f).coerceAtMost(width * 0.2f)
    val start = edge + knob + 64.dp
    // The light tray goes under the marked name, as wide as it is.
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.headlineSmall
    val room = with(LocalDensity.current) { (width - start - 24.dp - MENU_END - 12.dp).roundToPx().coerceAtLeast(0) }
    val name by animateFloatAsState(
        remember(apps, selected, style, room) { measurer.measure(apps[selected.coerceIn(apps.indices)].label, style, maxLines = 1).size.width.coerceAtMost(room).toFloat() },
        tween(140), label = "nameWidth")
    Box(Modifier.fillMaxSize().drawBehind {
        val centre = Offset(edge.toPx(), size.height / 2)
        knobPanel(centre, colors.back, scheme.surfaceContainerHigh, scheme.surfaceContainerLowest)
        val y = (top + row * (mark() + 0.5f)).toPx() - scroll.value
        // Nothing points at an app that a finger has scrolled away.
        val strength = if (y < 0f || y > size.height) 0f else strength
        if (scroll.canScrollBackward || scroll.canScrollForward) {
            placeMark(centre, knob.toPx() * 1.25f, if (apps.size < 2) 0f else mark() / (apps.size - 1), colors.mark)
            val x = (start + 6.dp).toPx()
            if (scroll.canScrollBackward) arrow(Offset(x, 10.dp.toPx()), up = true, scheme.onSurface)
            if (scroll.canScrollForward) arrow(Offset(x, size.height - 10.dp.toPx()), up = false, scheme.onSurface)
        }
        val accent = colors.mark.copy(alpha = strength)
        val left = start.toPx()
        // From the knob's edge towards the mark, then straight into it.
        val bend = Offset(left - 22.dp.toPx(), y)
        val away = hypot(bend.x - centre.x, bend.y - centre.y)
        val from = centre + (bend - centre) * (knob.toPx() / away)
        drawPath(Path().apply { moveTo(from.x, from.y); lineTo(bend.x, bend.y); lineTo(left, y) }, accent, style = Stroke(3.dp.toPx()))
        val corner = Offset(left, y - row.toPx() / 2 + 3.dp.toPx())
        val box = Size(size.width - left - MENU_END.toPx(), row.toPx() - 6.dp.toPx())
        when (highlight) {
            AppListHighlight.BOX -> {
                drawRect(colors.mark.copy(alpha = 0.12f * strength), corner, box)
                drawRect(accent, corner, box, style = Stroke(3.dp.toPx()))
            }
            AppListHighlight.BAR -> drawRect(Brush.horizontalGradient(listOf(colors.mark.copy(alpha = 0.75f * strength), Color.Transparent), corner.x, corner.x + box.width), corner, box)
            AppListHighlight.TRAY -> tray(Offset(left + 24.dp.toPx() + name / 2, y + row.toPx() * 0.36f), name / 2 + 22.dp.toPx(), row.toPx() * 0.17f, colors.mark, strength)
            AppListHighlight.NONE -> drawCircle(accent, 6.dp.toPx(), Offset(left, y))
        }
        knobBody(centre, knob.toPx(), colors.back)
    }) {
        Box(Modifier.offset(edge - knob, (height / 2) - knob).size(knob * 2), contentAlignment = Alignment.Center) {
            Crossfade(apps[selected.coerceIn(apps.indices)], animationSpec = tween(180), label = "knobIcon") { AppIcon(it, (knob.value * 0.95f).roundToInt()) }
        }
        Column(Modifier.fillMaxSize().padding(start = start).fadeEnds(scroll, vertical = true).then(list).verticalScroll(scroll).padding(top = top, bottom = top)) {
            apps.forEachIndexed { i, app ->
                key(app.id) {
                    Box(Modifier.fillMaxWidth().height(row).then(item(i)).padding(start = 24.dp, end = MENU_END + 12.dp), contentAlignment = Alignment.CenterStart) {
                        val bigger = i == selected && highlight == AppListHighlight.NONE
                        Text(app.label, style = if (bigger) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
                            color = scheme.onSurface.copy(alpha = if (i == selected) 1f else 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The panel the knob sits on: grooved, with a lit edge that bulges a little towards the list. */
private fun DrawScope.knobPanel(knob: Offset, accent: Color, light: Color, dark: Color) {
    val r = size.height * 1.5f
    val middle = Offset(knob.x - r, knob.y)
    val panel = Path().apply { addOval(androidx.compose.ui.geometry.Rect(middle, r)) }
    clipPath(panel) {
        drawRect(Brush.verticalGradient(listOf(dark, light, dark)), size = Size(knob.x, size.height))
        drawRect(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent), knob, size.height * 0.5f), size = Size(knob.x, size.height))
        for (i in 1..14) drawCircle(accent.copy(alpha = 0.16f), size.height * (0.16f + i * 0.045f), Offset(0f, size.height * 0.86f), style = Stroke(1.5.dp.toPx()))
    }
    val lit = Brush.verticalGradient(listOf(accent.copy(alpha = 0.25f), accent, accent.copy(alpha = 0.25f)))
    drawCircle(lit, r, middle, alpha = 0.25f, style = Stroke(14.dp.toPx()))
    drawCircle(lit, r, middle, style = Stroke(5.dp.toPx()))
}

/** How far through a long list the mark is: a short light along the inside of the panel's edge, above or below the knob's [space]. */
private fun DrawScope.placeMark(knob: Offset, space: Float, at: Float, color: Color) {
    val r = size.height * 1.5f - 16.dp.toPx()
    val middle = Offset(knob.x - size.height * 1.5f, knob.y)
    // The edge's angles at the top and bottom of the screen, a little short of them.
    val reach = Math.toDegrees(asin(size.height * 0.44f / r).toDouble()).toFloat()
    val near = Math.toDegrees(asin(space / r).toDouble()).toFloat()
    val angle = if (at < 0.5f) -reach + (reach - near) * at * 2 else near + (reach - near) * (at * 2 - 1)
    val box = Size(r * 2, r * 2)
    val corner = Offset(middle.x - r, middle.y - r)
    for ((w, a) in listOf(10.dp to 0.25f, 5.dp to 1f))
        drawArc(color.copy(alpha = a), angle - 1.4f, 2.8f, false, corner, box, style = Stroke(w.toPx(), cap = StrokeCap.Round))
}

private fun DrawScope.arrow(tip: Offset, up: Boolean, color: Color) {
    val w = 11.dp.toPx(); val h = if (up) 8.dp.toPx() else -8.dp.toPx()
    drawPath(Path().apply { moveTo(tip.x - w, tip.y + h); lineTo(tip.x, tip.y); lineTo(tip.x + w, tip.y + h); close() }, color.copy(alpha = 0.8f))
}

private fun DrawScope.knobBody(centre: Offset, r: Float, accent: Color) {
    drawCircle(Brush.radialGradient(0.75f to accent.copy(alpha = 0.5f), 1f to Color.Transparent, center = centre, radius = r * 1.3f), r * 1.3f, centre)
    drawCircle(Brush.linearGradient(listOf(Color(0xFFD8DADC), Color(0xFF55585B), Color(0xFF8E9194)), Offset(centre.x - r, centre.y - r), Offset(centre.x + r, centre.y + r)), r, centre)
    drawCircle(Brush.verticalGradient(listOf(Color(0xFF2B2D2F), Color(0xFF050606)), centre.y - r, centre.y + r), r * 0.82f, centre)
}

/** Glass cards side by side, turned a little towards the driver, with the names above them. */
@Composable
private fun CardMenu(
    apps: List<CarAppEntry>, highlight: AppListHighlight, selected: Int, mark: () -> Float, strength: Float,
    scroll: ScrollState, list: Modifier, item: (Int) -> Modifier, width: Dp, height: Dp, slot: Dp, ends: Dp,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = LocalListColors.current
    val card = slot
    val tall = (card * 1.35f).coerceAtMost(height * 0.5f)
    val side = ends
    val widthPx = with(LocalDensity.current) { width.toPx() }
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.fillMaxSize().drawBehind {
        // The light on the floor, under the marked card.
        val x = (side + card * (mark() + 0.5f)).toPx() - scroll.value
        val y = size.height * 0.5f + tall.toPx() * 0.5f + 64.dp.toPx()
        val half = card.toPx() * 0.95f
        for ((w, a) in listOf(14.dp to 0.15f, 7.dp to 0.35f, 2.5.dp to 1f)) drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, colors.mark.copy(alpha = a * strength), Color.Transparent), x - half, x + half),
            Offset(x - half, y), Offset(x + half, y), w.toPx(), StrokeCap.Round)
    }) {
        Row(
            Modifier.fillMaxSize().then(list).horizontalScroll(scroll).padding(horizontal = side),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            apps.forEachIndexed { i, app ->
                key(app.id) {
                    val on = i == selected
                    val grown by animateFloatAsState(if (on) 1.06f else 0.96f, tween(140), label = "card")
                    Column(
                        Modifier.width(card).then(item(i)).graphicsLayer {
                            // -1 at the left edge of the screen, 1 at the right one.
                            val t = (((side + card * (i + 0.5f)).toPx() - scroll.value) / widthPx * 2 - 1).coerceIn(-1f, 1f)
                            cameraDistance = 9f * density
                            rotationY = -t * 16f
                            scaleX = grown * (0.93f + 0.07f * t * t)
                            scaleY = scaleX
                        }.padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface.copy(alpha = if (on) 1f else 0.75f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        val lit = on && highlight == AppListHighlight.BAR
                        Box(
                            Modifier.fillMaxWidth().height(tall).drawBehind { if (on && highlight == AppListHighlight.BOX) glowFrame(colors.mark.copy(alpha = strength), 10.dp.toPx()) }.clip(shape)
                                .background(Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = 0.05f),
                                    if (lit) colors.mark.copy(alpha = 0.85f * strength) else colors.back.copy(alpha = 0.22f), scheme.onSurface.copy(alpha = 0.03f))))
                                .border(if (on && highlight == AppListHighlight.BOX) 3.dp else 1.5.dp,
                                    if (on && highlight == AppListHighlight.BOX) SolidColor(colors.mark.copy(alpha = strength))
                                    else Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = 0.55f), scheme.onSurface.copy(alpha = 0.15f))), shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on && highlight == AppListHighlight.TRAY) Spacer(Modifier.fillMaxSize().drawBehind {
                                tray(Offset(size.width / 2, size.height / 2 + card.toPx() * 0.27f), size.width * 0.5f, size.width * 0.09f, colors.mark, strength)
                            })
                            AppIcon(app, (card.value * 0.5f).roundToInt())
                        }
                        // Its reflection on the floor.
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(34.dp).clipToBounds().graphicsLayer { alpha = 0.16f }, contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.graphicsLayer { scaleY = -1f }) { AppIcon(app, (card.value * 0.46f).roundToInt()) }
                        }
                    }
                }
            }
        }
    }
}
