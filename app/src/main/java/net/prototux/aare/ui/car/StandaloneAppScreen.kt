package net.prototux.aare.ui.car

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
import net.prototux.aare.R
import net.prototux.aare.host.Assistants
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.host.projected.ProjectedApps
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.launch.AppField
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.launch.EnterKey
import net.prototux.aare.launch.FieldKeys
import net.prototux.aare.launch.Fingers
import net.prototux.aare.launch.LaunchEffect
import net.prototux.aare.launch.LaunchEvent
import net.prototux.aare.launch.LaunchFailure
import net.prototux.aare.launch.LaunchHelper
import net.prototux.aare.launch.LaunchModel
import net.prototux.aare.launch.LaunchPhase
import net.prototux.aare.launch.LaunchSession
import net.prototux.aare.launch.LaunchedApp
import net.prototux.aare.launch.MapDetail
import net.prototux.aare.launch.Picture
import net.prototux.aare.launch.PictureWatch
import net.prototux.aare.launch.StandaloneDisplay
import net.prototux.aare.launch.Typing
import net.prototux.aare.media.Placeholder
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.video.AppPictures

/**
 * Hosts an ordinary phone app on the car screen (NewPipe, an emulator, a browser app…). A
 * [TextureView] gives its surface to the privileged [AppLauncher], which puts a virtual display
 * there, launches [packageName] on it, and receives the car's touches we forward. Every call to
 * the launcher goes through a [LaunchSession], which makes it on a worker: nothing here waits.
 *
 * Not an Android Auto app, so — like the phone-screen mirror — it is paused while driving unless
 * its driving rule says otherwise: the caller decides, through [driving] (false for a navigation
 * app) and [audioOnly]. The privileged core is device-tested; here it just wires the surface,
 * touches, places to open and lifecycle.
 */
@Composable
internal fun StandaloneAppScreen(
    runtime: CarRuntime,
    driving: Boolean,
    packageName: String,
    modifier: Modifier,
    /** While [driving], the app keeps playing under the card ("audio only"), rather than being paused. */
    audioOnly: Boolean = false,
    /** Handles the car's Back instead of the launched app (true if handled), e.g. to close a media app's video. */
    onBack: (() -> Boolean)? = null,
    /**
     * After a drive, hand the app (still running on its display) the new surface instead of
     * relaunching it: for a media app's video, where a relaunch would end playback. Other launched
     * apps keep the relaunch they always had on parking again ("audio only" ones resume too, see below).
     */
    resumeAfterDrive: Boolean = false,
    /** The car app this is the screen of, which Back is looked up by: a media app's video is its media app's. */
    appId: String = CarRuntime.standaloneId(packageName),
    /**
     * Whose helper this screen binds: one per app and role, so a screen that closes never ends
     * another's. Must follow from [packageName] alone, which the session below is remembered by.
     */
    helperKey: String = AppLauncher.appKey(packageName),
    /**
     * The running app this is a screen of, kept by [runtime] (a navigation app, or one that shares
     * the screen with the map): it goes on when this screen closes, and the next one gets its display
     * as it is. Null: this screen's own app, which ends with it.
     */
    kept: LaunchedApp? = null,
    /** A navigation app, used on the road: with nothing over it, and its controls off the edges. */
    navigation: Boolean = false,
) {
    val context = LocalContext.current
    val latestRuntime by rememberUpdatedState(runtime)
    val app = remember(packageName, kept) {
        kept ?: LaunchedApp.open(context, helperKey, packageName) { latestRuntime.noticeDestinationNotOpened() }
    }
    val model = app.model
    val session = app.session
    val started = model.started

    val backOverride by rememberUpdatedState(onBack)
    DisposableEffect(app) {
        // Hardware / head-unit Back goes to the launched app, unless the caller takes it.
        val back: () -> Boolean = {
            backOverride?.invoke() ?: run {
                val t = android.os.SystemClock.uptimeMillis()
                session.key(t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
                session.key(t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
                session.connected
            }
        }
        runtime.registerScreenBack(appId, back)
        onDispose {
            runtime.unregisterScreenBack(appId, back)
            // A place that never made it (no launcher) mustn't come back on the next, unrelated open.
            runtime.standaloneViews.remove(packageName)
            if (kept == null) app.release()
        }
    }

    // A destination for a navigation app ("navigate to"), opened on its display once that is up.
    // (The model answers from "started" as it is when the effect runs, not as it was composed:
    // they differ only when the helper dies in between, and then nothing is sent to it.)
    val pendingView = runtime.standaloneViews[packageName]
    LaunchedEffect(started, pendingView) {
        for (effect in model.send(LaunchEvent.PendingDestination(pendingView))) if (effect is LaunchEffect.View) {
            // Taking the place off the list restarts this effect, which mustn't drop the place: the
            // session has it by then, and tells the driver itself when the helper did not open it.
            runtime.standaloneViews.remove(packageName)
            session.view(effect.uri)
        }
    }

    KeyboardPlace(runtime, app)
    val typing = typingIn(runtime, app)
    var keyboardHeight by remember { mutableIntStateOf(0) }

    Box(modifier.background(Color.Black)) {
        if (!driving) {
            LaunchedAppPane(runtime, app, packageName, resumeAfterDrive = resumeAfterDrive, audioOnly = audioOnly, edgeMargin = navigation,
                keyboardHeight = if (typing != null) keyboardHeight else 0, modifier = Modifier.aboveKeyboard(app.field, if (typing != null) keyboardHeight else 0))
            // A quiet reminder that this isn't an Android Auto app. Not over a navigation app, which
            // is used on the road, and has its next turn and its buttons there; nor over a field being typed in.
            if (!navigation && typing == null) Text(
                stringResource(R.string.standalone_not_native),
                style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 12.dp, vertical = 3.dp),
            )
            LaunchStatus(model, packageName)
            AppKeyboard(app, typing, Modifier.align(Alignment.BottomCenter)) { keyboardHeight = it }
        } else {
            if (audioOnly) Placeholder(stringResource(R.string.standalone_audio_only_driving), loading = false, icon = Icons.Rounded.Headphones)
            else Placeholder(stringResource(R.string.standalone_paused_driving), loading = false, icon = Icons.Rounded.PauseCircle)
        }
    }
}

/**
 * The dashboard's map card of a launched navigation app: [app], the same running app its full
 * screen shows, laid out at the card's size. Its touches go to the app, as they do full screen, so
 * a report or a search needs no other screen; the bar's icon opens it full screen. [onOpen] does
 * too, from a card whose app isn't running, which starts it again.
 */
@Composable
internal fun StandaloneMapCard(runtime: CarRuntime, app: LaunchedApp, packageName: String, modifier: Modifier, onOpen: () -> Unit) {
    KeyboardPlace(runtime, app)
    // With cards around it there is no room for a keyboard: that is for the full screen, and ends with it.
    typingIn(runtime, app)
    val open by rememberUpdatedState(onOpen)
    // Laid out anew for this place, an app that was typed in full screen asks for its keyboard once more. That is no wish to type:
    // the driver just left, and was back full screen at once. A touch here is one.
    var touched by remember(app) { mutableStateOf(false) }
    LaunchedEffect(app) {
        app.closeKeyboard()
        snapshotFlow { app.field.keys != null && !runtime.ui.drivingRestricted }.collect { if (it) { if (touched) open() else app.closeKeyboard() } }
    }
    val touches = Modifier.pointerInput(app) { awaitPointerEventScope { awaitPointerEvent(PointerEventPass.Initial); touched = true } }
    Box(modifier.background(Color.Black).then(touches)) {
        LaunchedAppPane(runtime, app, packageName, resumeAfterDrive = true, edgeMargin = true, place = "home")
        LaunchStatus(app.model, packageName)
        if (app.model.phase == LaunchPhase.DIED || app.model.phase == LaunchPhase.FAILED) {
            Box(Modifier.fillMaxSize().carClickable(LocalCardOutline.current ?: RectangleShape, card = LocalCardOutline.current != null, onClick = onOpen))
        }
    }
}

/**
 * [app] on a card over the map, or the map itself on one while another app is big: its picture alone,
 * going on as it was. A touch is not for the app but brings it back (the card's own), so it is laid out
 * larger than it's shown, and shows as much as a phone would ([ON_CARD_WIDTH]).
 */
@Composable
internal fun StandaloneOnCard(runtime: CarRuntime, app: LaunchedApp, packageName: String, navigation: Boolean, display: StandaloneDisplay, modifier: Modifier) {
    KeyboardPlace(runtime, app)
    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (display == StandaloneDisplay.SHOWN) {
            LaunchedAppPane(runtime, app, packageName, resumeAfterDrive = true, edgeMargin = navigation, enlarged = (ON_CARD_WIDTH / maxWidth).coerceIn(1f, 2.5f), place = "card")
            when (app.model.phase) {
                LaunchPhase.STARTED -> Unit
                LaunchPhase.STARTING -> OnCard(stringResource(R.string.standalone_starting), null)
                LaunchPhase.DIED -> OnCard(stringResource(R.string.carapp_error_stopped, appLabel(packageName)), null)
                LaunchPhase.FAILED -> OnCard(stringResource(failureText(app.model.failure), appLabel(packageName)), null)
            }
        } else if (display == StandaloneDisplay.AUDIO_ONLY) OnCard(stringResource(R.string.standalone_audio_only_driving), Icons.Rounded.Headphones)
        else OnCard(stringResource(R.string.standalone_paused_driving), Icons.Rounded.PauseCircle)
    }
}

/** How wide an app on a card is laid out: a phone's width when it is on its side. */
private val ON_CARD_WIDTH = 600.dp

@Composable
private fun OnCard(text: String, icon: ImageVector?) =
    Column(Modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) Icon(icon, null, Modifier.padding(bottom = 8.dp).size(32.dp), tint = Color.White.copy(alpha = 0.7f))
        FitText(text, MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, minSize = 13.sp, maxLines = 2)
    }

/**
 * An app allowed while driving (a navigation app) stays on its display: its keyboard goes back
 * to the phone once driving starts, and to the car screen when parked again.
 */
@Composable
private fun KeyboardPlace(runtime: CarRuntime, app: LaunchedApp) {
    val started = app.model.started
    val restricted = runtime.ui.drivingRestricted
    LaunchedEffect(app, started, restricted) {
        for (effect in app.model.send(LaunchEvent.DrivingRestricted(restricted))) if (effect is LaunchEffect.KeyboardInCar) {
            app.session.keyboardInCar(effect.inCar)
        }
    }
}

/** The keyboard that [app] wants now, null while nobody may type: the driver is told so instead. */
@Composable
private fun typingIn(runtime: CarRuntime, app: LaunchedApp): FieldKeys? {
    val keys = app.field.keys ?: return null
    if (!runtime.ui.drivingRestricted) return keys
    LaunchedEffect(Unit) {
        runtime.noticeTypingWhenParked()
        app.closeKeyboard()
    }
    return null
}

/** AARE's own keyboard for a text field of [app], above the bar. [onHeight]: so much of the screen it takes, in pixels. */
@Composable
private fun AppKeyboard(app: LaunchedApp, keys: FieldKeys?, modifier: Modifier, onHeight: (Int) -> Unit) {
    if (keys == null) return
    OverMap {
        // A phone app puts its keyboard away itself where Enter is the end of it: in a chat it isn't.
        FieldKeyboard(app.session, keys, closesOnEnter = app.projected, onHide = app::closeKeyboard,
            modifier.blocksTouch().onSizeChanged { onHeight(it.height) }, floor = LocalMapRoom.current?.bottom ?: 0.dp)
    }
}

/** The car's keyboard, typing into the text field of [session]'s app that asked for [keys]. */
@Composable
internal fun FieldKeyboard(session: LaunchSession, keys: FieldKeys, closesOnEnter: Boolean, onHide: () -> Unit, modifier: Modifier, floor: Dp = 0.dp) {
    val hide by rememberUpdatedState(onHide)
    val sink = remember(session, closesOnEnter) {
        object : KeyboardSink {
            override fun type(text: String) = session.type(Typing.Text(text))
            override fun backspace() = session.type(Typing.Backspace)
            override fun submit() { session.type(Typing.Enter); if (closesOnEnter) hide() }
            override fun hide() = hide.invoke()
        }
    }
    val enter = when (keys.enter) {
        EnterKey.SEARCH -> Icons.Rounded.Search
        EnterKey.SEND -> Icons.AutoMirrored.Rounded.Send
        EnterKey.GO, EnterKey.NEXT -> Icons.AutoMirrored.Rounded.ArrowForward
        EnterKey.DONE -> Icons.Rounded.Check
        EnterKey.NEW_LINE -> Icons.AutoMirrored.Rounded.KeyboardReturn
    }
    CarKeyboard(keys.mode, sink, submitIcon = enter, modifier, latin = keys.latin, floor = floor)
}

/** An app's picture, raised as far as its cursor would be behind the keyboard, which covers [keyboardHeight] pixels ([AppField.lift]). */
@Composable
internal fun Modifier.aboveKeyboard(field: AppField, keyboardHeight: Int): Modifier {
    var height by remember { mutableIntStateOf(0) }
    val margin = with(LocalDensity.current) { ABOVE_KEYBOARD.roundToPx() }
    val lift by animateIntAsState(if (keyboardHeight == 0) 0 else field.lift(height, keyboardHeight, margin), label = "above the keyboard")
    return clipToBounds().onSizeChanged { height = it.height }.offset { IntOffset(0, -lift) }
}

/** Room for the rest of the field the cursor is in. */
private val ABOVE_KEYBOARD = 24.dp

/**
 * Between a navigation app's controls and the edges of its picture. A phone app counts on the
 * phone's bars and rounded corners to keep them off the edge: with none, Waze's buttons touch it.
 */
internal val EDGE_MARGIN = 16.dp

/**
 * [app]'s picture, filling its parent, with its controls [EDGE_MARGIN] from the edges if
 * [edgeMargin]. On a car with a knob and no touch, a cursor stands in for the finger.
 *
 * An Android Auto screen is told of what floats over it here ([LocalMapRoom]), and of the car's dark colors.
 */
@Composable
private fun LaunchedAppPane(
    runtime: CarRuntime,
    app: LaunchedApp,
    packageName: String,
    resumeAfterDrive: Boolean,
    audioOnly: Boolean = false,
    edgeMargin: Boolean = false,
    /** Laid out this many times larger than it is shown, and then only to look at: touches aren't for it. */
    enlarged: Float? = null,
    place: String = "full screen",
    /** In pixels, from the bottom, with what floats there. */
    keyboardHeight: Int = 0,
    modifier: Modifier = Modifier,
) {
    if (app.projected) {
        val room = LocalMapRoom.current.takeIf { enlarged == null }
        val (right, bottom) = with(LocalDensity.current) { (room?.right ?: 0.dp).roundToPx() to (room?.bottom ?: 0.dp).roundToPx() }
        val here = remember { Any() }
        DisposableEffect(app) { app.places += here; onDispose { app.places -= here } }
        // Not from the place it's leaving, which would have the last word when the keyboard goes there.
        val newest = app.places.lastOrNull() === here
        LaunchedEffect(app, newest, right, bottom, keyboardHeight) {
            if (newest) app.session.covered((right * app.detail).roundToInt(), (maxOf(bottom, keyboardHeight) * app.detail).roundToInt())
        }
        val night = runtime.ui.night
        LaunchedEffect(app, night) { app.session.night(night) }
    }
    // The display's own density, which the app is laid out in: finer, but nothing on it is larger or smaller.
    val dpi = (runtime.densityDpi * app.detail).roundToInt()
    val margin = if (edgeMargin) (EDGE_MARGIN.value * dpi / 160).roundToInt() else 0
    val surface: @Composable () -> Unit = {
        LaunchedAppSurface(app.model, app.session, packageName, dpi, Modifier.fillMaxSize(),
            start = { helper, surface, w, h ->
                helper.keyboardInCar(!runtime.ui.drivingRestricted)
                helper.edgeMargin(margin)
                helper.start(surface, w, h, dpi, packageName, runtime.settings.standaloneKeepScreenAwake)
            },
            resumeAfterDrive = resumeAfterDrive, audioOnly = audioOnly, detail = app.detail, enlarged = enlarged, place = place)
    }
    if (enlarged == null) CursorPane(modifier.fillMaxSize()) { surface() } else surface()
}

/** What a launched app's screen says over its picture: that it is starting, or why it isn't there. */
@Composable
private fun LaunchStatus(model: LaunchModel, packageName: String) {
    when (model.phase) {
        LaunchPhase.DIED -> NotRunning(R.string.carapp_error_stopped, packageName)
        LaunchPhase.FAILED -> NotRunning(failureText(model.failure), packageName)
        LaunchPhase.STARTING -> Placeholder(stringResource(R.string.standalone_starting), loading = true)
        LaunchPhase.STARTED -> Unit
    }
}

/** Says, over the black screen, why [packageName] isn't on it: [message] with the app's name. */
@Composable
private fun NotRunning(message: Int, packageName: String) = Placeholder(stringResource(message, appLabel(packageName)), loading = false)

@Composable
private fun appLabel(packageName: String): String {
    val context = LocalContext.current
    return remember(packageName) { Assistants.label(context, packageName) ?: packageName }
}

/** The car screen's line for a start that failed: short, as it may be read at a glance. */
private fun failureText(failure: LaunchFailure?) = when (failure) {
    LaunchFailure.NO_HELPER -> R.string.standalone_failed_no_helper
    LaunchFailure.NO_DISPLAY -> R.string.standalone_failed_no_display
    LaunchFailure.NOT_STARTED, null -> R.string.standalone_failed_not_started
}

/**
 * Shows an app's picture, and has a new one drawn in the UI's next own frame. By itself the view would draw the
 * car's screen again on whatever beat of the phone's the picture comes, often the one right after the UI's: a video
 * and the map together did that 10 times a second, and of two frames so close the encoder drops one.
 */
private class AppPictureView(context: Context) : TextureView(context) {
    /** Null while the view is being made, when it already asks to be drawn. */
    var onChange: (() -> Unit)? = null
    /** Its size is about to change: it still has the picture of the old one, given here. */
    var beforeResize: ((width: Int, height: Int) -> Unit)? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (oldw > 0 && oldh > 0) beforeResize?.invoke(oldw, oldh)
        super.onSizeChanged(w, h, oldw, oldh)
    }

    override fun invalidate() { onChange?.invoke() ?: super.invalidate() }

    fun redraw() = super.invalidate()
}

/** Laid out [step] times larger than it is shown, and drawn that large first ([MapDetail.step]). */
private fun Modifier.shrunk(step: Float): Modifier = if (step == 1f) this else layout { measurable, constraints ->
    val (width, height) = constraints.maxWidth to constraints.maxHeight
    val large = measurable.measure(Constraints.fixed((width * step).roundToInt(), (height * step).roundToInt()))
    layout(width, height) {
        large.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = width.toFloat() / large.width
            scaleY = height.toFloat() / large.height
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

/**
 * A launched app's picture and touches: a [TextureView] whose surface [start] hands to the helper
 * (once [session] connected it, on its worker), and the car's touches forwarded to the app's
 * display. [model] decides each step and [session] makes it; [onStarted] gets whether it started,
 * on the main thread.
 *
 * The connection can finish after this left the screen (the app closed, or driving began), and
 * after its owner released [session]: then nothing is started, or what was started is released
 * again, and [onStarted] isn't called.
 */
@Composable
internal fun LaunchedAppSurface(
    model: LaunchModel,
    session: LaunchSession,
    packageName: String,
    /** The display's density: the car screen's, times [detail]. */
    dpi: Int,
    modifier: Modifier,
    /** Creates the display into the surface (width, height) and launches the app: its id, or a [net.prototux.aare.launch.LaunchCode]. On the session's worker. */
    start: (LaunchHelper, Surface, Int, Int) -> Int,
    onStarted: (Boolean) -> Unit = {},
    /** Hand a new surface to the app already running on its display instead of starting it again. */
    resumeAfterDrive: Boolean = false,
    audioOnly: Boolean = false,
    /** The display's pixels for one of the car's screen ([LaunchedApp.detail]). */
    detail: Float = 1f,
    /** Times the display is larger than the view, which then takes no touches; null: as large, and it does. */
    enlarged: Float? = null,
    /** Where on the car's screen this is, for the connection log. */
    place: String = "full screen",
) {
    // This surface's number: what a view that outlived it sends still belongs to it, not to the next.
    val number = remember(model) { AtomicInteger() }
    val latestStart by rememberUpdatedState(start)
    val latestOnStarted by rememberUpdatedState(onStarted)
    val latestDpi by rememberUpdatedState(dpi)
    val latestResumeAfterDrive by rememberUpdatedState(resumeAfterDrive)
    val latestAudioOnly by rememberUpdatedState(audioOnly)
    val latestScale by rememberUpdatedState((enlarged ?: 1f) * detail)
    val latestStep by rememberUpdatedState(MapDetail.step((enlarged ?: 1f) * detail))
    /** The display's picture for a view of [w] x [h]. The view draws it to its own size, whatever that of the picture. */
    fun picture(st: SurfaceTexture, w: Int, h: Int): Picture {
        val times = latestScale / latestStep
        val (width, height) = (w * times).roundToInt() to (h * times).roundToInt()
        if (times != 1f) st.setDefaultBufferSize(width, height)
        return Picture(Surface(st), width, height)
    }
    val shown = remember { arrayOfNulls<AppPictureView>(1) }
    /** Opens the app on a new display, into the surface it has now. */
    val startOver = remember(model) { arrayOf({}) }
    val watch = remember(model) {
        val handler = Handler(Looper.getMainLooper())
        PictureWatch("$packageName, $place", SystemClock::elapsedRealtime, { ms, check -> handler.postDelayed(check, ms) }, askAgain = {
            // The same surface once more: the helper has the display draw into it.
            shown[0]?.let { view -> view.surfaceTexture?.let { session.surfaceResized(picture(it, view.width, view.height), latestDpi) } }
        }, startOver = { startOver[0]() }, runningMs = if (ProjectedApps.known(packageName)) PictureWatch.REBUILDING_MS else PictureWatch.RUNNING_MS)
    }
    /** Gives the app's display [st], the texture of this surface's view, [w] x [h] on the screen. With [anew], a new display, whatever the app does. */
    fun handOver(st: SurfaceTexture, w: Int, h: Int, anew: Boolean = false) {
        val event = LaunchEvent.SurfaceAvailable(number.get(), latestResumeAfterDrive && !anew, latestAudioOnly && !anew)
        val picture = picture(st, w, h)
        watch.handed(picture.width, picture.height, starting = anew || !model.started)
        session.surfaceAvailable(event, picture, latestDpi,
            start = { helper, it -> latestStart(helper, it.surface, it.width, it.height) },
            onStarted = { latestOnStarted(it) })
    }
    startOver[0] = { shown[0]?.let { view -> view.surfaceTexture?.let { if (model.isLatest(number.get())) handOver(it, view.width, view.height, anew = true) } } }
    DisposableEffect(model) {
        number.set(model.show(onBack = { again ->
            number.set(again)
            shown[0]?.let { view -> view.surfaceTexture?.let { handOver(it, view.width, view.height) } }
        }))
        onDispose {
            watch.gone()
            model.hide(number.get())
        }
    }
    val scope = rememberCoroutineScope()
    val held = remember(model) { HeldPicture(scope) }
    val changed = remember { Channel<AppPictureView>(Channel.CONFLATED) }
    LaunchedEffect(changed) { for (view in changed) withFrameNanos { view.redraw(); AppPictures.drawn(it) } }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            AppPictureView(ctx).apply {
                shown[0] = this
                onChange = { watch.frameArrived(); changed.trySend(this) }
                beforeResize = { w, h -> if (model.started) held.hold { getBitmap((w / latestStep).roundToInt(), (h / latestStep).roundToInt())?.asImageBitmap() } }
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    // A new Surface at each callback: the session releases it when the next one replaces it.
                    // None from a view on its way out: the app's display is the next one's by then.
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        if (!model.isLatest(number.get())) return
                        handOver(st, w, h)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        if (!model.isLatest(number.get())) return
                        val picture = picture(st, w, h)
                        if (model.started) watch.handed(picture.width, picture.height, starting = false)
                        session.surfaceResized(picture, latestDpi)
                    }
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        model.send(LaunchEvent.SurfaceDestroyed)
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = watch.drawn()
                }
            }
        },
        modifier = held.over(modifier, LocalPictureReach.current).shrunk(MapDetail.step((enlarged ?: 1f) * detail)),
    )
    // The car's touches go to the launched app's display, all the fingers: a map is zoomed with two.
    if (enlarged == null) Box(modifier.pointerInput(session, detail) {
        val fingers = Fingers(session::touch)
        try {
            awaitPointerEventScope {
                while (true) {
                    val changes = awaitPointerEvent().changes
                    val reports = changes.map { Fingers.Report(it.id.value, it.position.x * detail, it.position.y * detail, it.pressed, it.changedToDownIgnoreConsumed()) }
                    if (fingers.take(changes.first().uptimeMillis, reports)) changes.forEach { it.consume() }
                }
            }
        } finally { fingers.cancel(SystemClock.uptimeMillis()) }
    })
}
