package net.prototux.aare.ui.home

import android.content.Context
import android.provider.Settings.Global
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.Settings

/**
 * The home screen's big card: a picture (the logo until there's a car, then the car's own screen), what's going on in
 * two lines, and its [buttons]. With several [cars] their screens take turns until the user picks one.
 */
@Composable
internal fun HomeHero(
    words: HeroWords, cars: List<HomeCar>, settings: Settings, refresh: Int, steps: Pair<Int, Int>?,
    onOpenCar: (HomeCar?) -> Unit, modifier: Modifier = Modifier, buttons: @Composable ColumnScope.() -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val sky = HomeSky.of(dark)
    val ground = if (dark) sky.nearHill else Color.White
    val backdrop = if (cars.isEmpty()) Brush.verticalGradient(0f to sky.top, 0.62f to sky.bottom)
        else Brush.verticalGradient(0f to sky.top, 0.3f to (if (dark) sky.bottom else sky.top), 0.6f to ground)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(backdrop)) {
        val show = rememberCarShow(cars)
        if (cars.isEmpty()) LogoScene(dark, Modifier.weight(1f, fill = false).roomy(LOGO_LOWEST, LOGO_HEIGHT).fillMaxWidth())
            else CarShow(cars, show, settings, refresh, Modifier.weight(1f, fill = false), onOpenCar)
        Column(
            Modifier.fillMaxWidth().then(if (cars.isEmpty()) Modifier.background(ground) else Modifier).padding(20.dp, if (cars.isEmpty()) 20.dp else 8.dp, 20.dp, 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (cars.size > 1) CarPicker(cars, show)
            if (cars.isEmpty() && steps != null) Steps(steps.first, steps.second)
            Text(words.title, Modifier.semantics { heading() }, fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.Medium)
            Text(words.text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 21.sp)
            buttons()
        }
    }
}

/** The card's button; [quiet]: a second one next to or under it. */
@Composable
internal fun HeroButton(label: Int, quiet: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    if (quiet) TextButton(onClick, Modifier.heightIn(min = 52.dp), enabled = enabled) { Text(stringResource(label)) }
    else Button(onClick, Modifier.padding(top = 6.dp).heightIn(min = 52.dp), enabled = enabled) { Text(stringResource(label), fontSize = 16.sp) }
}

/** Which car's picture shows, and whether they still take turns. */
internal class CarTurns(shown: Int, private val count: Int, private val onShow: (Int) -> Unit) {
    var shown by mutableIntStateOf(shown)
        private set
    var auto by mutableStateOf(true)
        private set

    fun next() = show((shown + 1) % count)

    /** The user's own pick: they stop taking turns. */
    fun pick(i: Int) { auto = false; show(i.coerceIn(0, count - 1)) }

    private fun show(i: Int) { shown = i; onShow(i) }
}

@Composable
private fun rememberCarShow(cars: List<HomeCar>): CarTurns {
    var last by rememberSaveable { mutableIntStateOf(0) }
    val show = remember(cars) { CarTurns(last.coerceIn(0, maxOf(0, cars.size - 1)), maxOf(1, cars.size)) { last = it } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val moving = animationsOn(LocalContext.current)
    LaunchedEffect(show, show.auto, moving) {
        if (cars.size < 2 || !show.auto || !moving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(TURN_MS); show.next() } }
    }
    return show
}

/** The cars' screens, one at a time. A tap opens the shown one large, a swipe picks the next one. */
@Composable
private fun CarShow(cars: List<HomeCar>, show: CarTurns, settings: Settings, refresh: Int, modifier: Modifier, onOpen: (HomeCar?) -> Unit) {
    val shown = cars[show.shown.coerceIn(cars.indices)]
    val label = stringResource(R.string.home_car_picture, shown.name)
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
    val turns by rememberUpdatedState(show)
    BoxWithConstraints(modifier.roomy(SHOW_LOWEST, SHOW_HEIGHT).fillMaxWidth()) {
        val picture = maxHeight - AROUND_PICTURE
        cars.forEachIndexed { i, car ->
            val alpha by animateFloatAsState(if (i == show.shown) 1f else 0f, tween(FADE_MS), label = "car")
            // Drawn: the one shown, the one fading out, and the next one, ready before its turn.
            if (alpha > 0f || i == show.shown || show.auto && i == (show.shown + 1) % cars.size) key(car.name) {
                CarPicture(car, settings, refresh, picture, Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp).graphicsLayer { this.alpha = alpha })
            }
        }
        // Over the pictures, so that nothing in them gets the touch.
        Box(Modifier.fillMaxSize()
            .pointerInput(cars.size) {
                if (cars.size < 2) return@pointerInput
                var moved = 0f
                detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragEnd = {
                    if (abs(moved) > SWIPE.toPx()) turns.pick(turns.shown + if (moved * forward > 0) 1 else -1)
                }) { _, dx -> moved += dx }
            }
            .clickable(interactionSource = null, indication = null, role = Role.Button) { onOpen(shown) }
            .semantics { contentDescription = label })
    }
}

/** The shown car's name, and a dot for each. */
@Composable
private fun CarPicker(cars: List<HomeCar>, show: CarTurns) {
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(cars[show.shown.coerceIn(cars.indices)].name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // More would not fit next to a name; a swipe reaches them all.
        if (cars.size <= MAX_DOTS) cars.forEachIndexed { i, car ->
            val on = i == show.shown
            val width by animateFloatAsState(if (on) 20f else 8f, label = "dot")
            Box(Modifier.size(32.dp, 40.dp).selectable(on, role = Role.Tab) { show.pick(i) }.semantics { contentDescription = car.name }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(width.dp, 8.dp).clip(RoundedCornerShape(4.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
            }
        }
    }
}

@Composable
private fun Steps(step: Int, of: Int) {
    val label = stringResource(R.string.home_step, step, of)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(of) { i ->
            Spacer(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                .background(if (i < step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest))
        }
    }
}

/** Off in Android's settings (or its accessibility ones): then nothing here moves by itself either. */
private fun animationsOn(context: Context): Boolean = Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

private val SHOW_HEIGHT = 196.dp
private val SHOW_LOWEST = 96.dp
private val AROUND_PICTURE = 26.dp
private val LOGO_HEIGHT = 180.dp
private val LOGO_LOWEST = 90.dp
private val SWIPE = 40.dp
private const val TURN_MS = 5_000L
private const val FADE_MS = 1_100
private const val MAX_DOTS = 6
