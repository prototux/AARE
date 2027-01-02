package net.prototux.aare.host

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.car.app.model.Alert
import androidx.car.app.model.AlertCallback
import androidx.car.app.model.CarIcon
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapTemplate
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.PlaceListNavigationTemplate
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.host.templates.ActionLook
import net.prototux.aare.host.templates.ActionView
import net.prototux.aare.host.templates.CarIconView
import net.prototux.aare.host.templates.LocalCompactMap
import net.prototux.aare.host.templates.LocalTemplateHost
import net.prototux.aare.host.templates.RenderTemplate
import net.prototux.aare.host.templates.TemplateHost
import net.prototux.aare.host.templates.clearOfCards
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.LocalCardOutline
import net.prototux.aare.ui.car.LocalInSplitPane
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.theme.OverMap

/**
 * One hosted car app on the car screen: its current template, its alerts, and loading/error
 * states. [compact] is the dashboard card version (a navigation app's map and next turn): no
 * buttons or panels over the map, so the app gets the whole card as its visible area, and a
 * tap calls [onOpen] (the app full screen) instead of going to the map.
 */
@Composable
fun CarAppScreen(conn: CarAppConnection, runtime: CarRuntime, modifier: Modifier = Modifier, compact: Boolean = false, onOpen: (() -> Unit)? = null) {
    // Another app in the same place (picked in the dock, put in the second pane, a new navigation app
    // on the dashboard's map card) is a new screen. The map surface reports to the app it was made
    // for: kept for the next one, that app never got a surface and its cards sat on the old map.
    key(conn) { CarAppContent(conn, runtime, modifier, compact, onOpen) }
}

/** [CarAppScreen] for one app: everything in it belongs to [conn]. */
@Composable
private fun CarAppContent(conn: CarAppConnection, runtime: CarRuntime, modifier: Modifier, compact: Boolean, onOpen: (() -> Unit)?) {
    DisposableEffect(conn) {
        runtime.acquireVisible(conn)
        onDispose { runtime.releaseVisible(conn) }
    }
    val host = remember(conn) { ConnectionTemplateHost(conn, runtime) }
    // Remembered: a new lambda reports again, and a screen fading out would then put its size back
    // over the one of the slot the app has moved to.
    val slotSized = remember(conn) { { size: IntSize -> conn.setSlot(size.width, size.height) } }
    Box(modifier.onSizeChanged(slotSized)) {
        val template = conn.template
        // The map surface outlives template changes: recreating it with each new template (as a
        // navigation app sends them every second or so) blanks the map until the app redraws.
        // Only an app with a SurfaceCallback draws on it; otherwise (PlaceListMapTemplate expects
        // the host to draw the map, which AARE can't) a plain background instead of a black hole.
        if (usesMap(template)) {
            if (conn.wantsSurface) host.MapSurface(Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer))
        }
        when {
            conn.status == CarAppConnection.Status.FAILED -> AppMessage(conn, conn.error ?: stringResource(R.string.common_something_went_wrong),
                retry = if (conn.mayRetry) { { conn.connect() } } else null)
            template == null -> AppMessage(conn, null, retry = null)
            // A new screen (new template id) starts fresh; refreshes keep scroll position and input.
            // Over the app's map, a glass theme's cards are made solid (OverMap): readable on a day map.
            else -> {
                // Knob: a press in the app usually brings a new template, and the item that had the
                // focus goes with the old one, so the focus would fall to the rail. Instead it goes to
                // the new template's first item, as in the official app: also through a template with
                // nothing to focus (a search's "loading" before its results), until the knob is used
                // or REFOCUS_WINDOW_MS has passed. A refresh while the template keeps its focus (a
                // navigation app's, every second) moves nothing.
                val entry = remember { FocusRequester() }
                val focus = remember { TemplateFocus() }
                remember(template) { if (focus.held) focus.wantedAt = SystemClock.elapsedRealtime() }
                LaunchedEffect(template) {
                    val wanted = focus.wantedAt
                    if (wanted == 0L || !CarFocusVisibility.rotary) return@LaunchedEffect
                    withFrameNanos { } // the new template laid out
                    when {
                        focus.held -> focus.wantedAt = 0L
                        // The knob moved it on purpose meanwhile (a tilt to the rail), or too long ago.
                        CarFocusVisibility.inputAt > wanted || SystemClock.elapsedRealtime() - wanted > REFOCUS_WINDOW_MS -> focus.wantedAt = 0L
                        else -> runCatching { entry.requestFocus() }
                    }
                }
                // A focus group: hasFocus is any item's, and the entry lands on the first one.
                Box(Modifier.fillMaxSize().focusRequester(entry).onFocusChanged {
                    focus.held = it.hasFocus
                    if (it.hasFocus) focus.wantedAt = 0L
                }.focusGroup()) {
                    androidx.compose.runtime.key(conn.templateId) {
                        val render: @Composable () -> Unit = {
                            CompositionLocalProvider(LocalCompactMap provides compact) { RenderTemplate(template, host, if (usesMap(template)) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearOfCards()) }
                        }
                        if (usesMap(template)) OverMap(render) else render()
                    }
                }
            }
        }
        if (compact && onOpen != null) {
            val card = LocalCardOutline.current
            Box(Modifier.fillMaxSize().carClickable(card ?: RectangleShape, card = card != null, onClick = onOpen))
        }
        conn.alert?.let {
            Box(Modifier.fillMaxSize().clearOfCards()) {
                OverMap { CompositionLocalProvider(LocalTemplateHost provides host) { AlertCard(it, conn, host, Modifier.align(Alignment.TopCenter)) } }
            }
        }
    }
}

/**
 * The car app's focus, read during composition (not state: no recomposition). [held]: the template
 * has it. [wantedAt]: when a new template took it away (elapsedRealtime), 0 once it's back or given up.
 */
private class TemplateFocus { var held = false; var wantedAt = 0L }

/** How long the focus keeps waiting for a template it can land on (a slow search's results). */
private const val REFOCUS_WINDOW_MS = 5_000L

/** Templates drawn over the app's own map surface (see MapScaffold). */
private fun usesMap(t: Template?): Boolean = t is NavigationTemplate || t is MapWithContentTemplate || t is PlaceListMapTemplate ||
    t is PlaceListNavigationTemplate || t is RoutePreviewNavigationTemplate || t is MapTemplate

/** Loading spinner or error with the app's icon. */
@Composable
private fun AppMessage(conn: CarAppConnection, message: String?, retry: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().clearOfCards().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        conn.info.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(72.dp).clip(CircleShape)) }
        Spacer(Modifier.height(20.dp))
        if (message == null) {
            CircularProgressIndicator()
        } else {
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp))
            if (retry != null) {
                Spacer(Modifier.height(20.dp))
                Text(
                    stringResource(R.string.common_try_again), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.clip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.primary)
                        .carClickable(MaterialTheme.shapes.extraLarge, onClick = retry).padding(horizontal = 32.dp, vertical = 18.dp),
                )
            }
        }
    }
}

/** Car app alerts (e.g. "Accept new route?"): a card with up to two actions and an optional timeout. */
@Composable
private fun AlertCard(alert: Alert, conn: CarAppConnection, host: TemplateHost, modifier: Modifier) {
    LaunchedEffect(alert) {
        if (alert.durationMillis > 0) {
            delay(alert.durationMillis)
            runCatching { alert.callbackDelegate?.sendCancel(AlertCallback.REASON_TIMEOUT, host.done) }
            conn.dismissAlert()
        }
    }
    Column(
        modifier.padding(16.dp).widthIn(max = 640.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            alert.icon?.let { CarIconView(it, 48.dp); Spacer(Modifier.width(16.dp)) }
            Column(Modifier.weight(1f)) {
                Text(alert.title.toString(), style = MaterialTheme.typography.titleMedium)
                alert.subtitle?.let { Text(it.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (alert.actions.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                alert.actions.forEach { ActionView(it, ActionLook.Alert, afterClick = conn::dismissAlert) }
            }
        }
    }
}

/**
 * A navigation app's instrument-cluster session: only its map surface, as the official app shows it
 * on the cluster (the app draws the map and its own turn hints on it).
 */
@Composable
fun CarAppClusterScreen(conn: CarAppConnection, runtime: CarRuntime, modifier: Modifier = Modifier) {
    DisposableEffect(conn) {
        runtime.acquireVisible(conn)
        onDispose { runtime.releaseVisible(conn) }
    }
    val host = remember(conn) { ConnectionTemplateHost(conn, runtime) }
    // Another navigation app on the cluster gets its own surface, as in CarAppScreen.
    Box(modifier) { key(conn) { host.MapSurface(Modifier.fillMaxSize()) } }
}

/** Bridges the renderer to one app connection. */
private class ConnectionTemplateHost(val conn: CarAppConnection, val runtime: CarRuntime) : TemplateHost {
    override val driving: Boolean get() = runtime.ui.drivingRestricted
    override val night: Boolean get() = runtime.ui.night
    override val touchscreen: Boolean get() = runtime.touchscreen
    override val appLabel: String get() = conn.info.label
    override val forceIconTint: Boolean = AppQuirks.FORCE_ICON_TINT.matches(conn.info.packageName, conn.info.versionCode)
    override fun contentLimit(type: Int): Int = runtime.contentLimit(type)
    override val done = CarAppConnection.templateDone
    override fun back() = conn.back()
    override val mediaPlayer: (@Composable (Modifier) -> Unit)?
        get() = conn.mediaSession?.let { session -> { modifier -> runtime.media.SessionPlayer(session, driving, modifier, onBrowse = ::back) } }
    override fun loadIcon(icon: CarIcon, sizePx: Int): ImageBitmap? =
        if (icon.type == CarIcon.TYPE_APP_ICON) appIcon(sizePx) else runtime.icons.load(icon, sizePx, conn.info.packageName)

    /** CarIcon.APP_ICON (Action.APP_ICON headers): the launcher icon we already have, scaled. */
    private fun appIcon(sizePx: Int): ImageBitmap? {
        val b = conn.info.icon ?: return null
        val scale = sizePx.toFloat() / maxOf(b.width, b.height)
        return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * scale).toInt()), maxOf(1, (b.height * scale).toInt()), true).asImageBitmap()
    }
    override fun showParkedOnlyMessage() = runtime.notice(runtime.context.getString(R.string.notif_parked_only_title), runtime.context.getString(R.string.notif_parked_only_text))
    override val appColors get() = conn.themeColors
    override val timedActionParams = TemplateQuirks.timedActionParams(conn.info.packageName)

    @Composable
    override fun MapSurface(modifier: Modifier) {
        // A new surface for a new size (a pane resized, or back to full screen): an app given its
        // old surface at another size may crash or keep drawing at the old one. Each surface has
        // its own owner, so the old one going away can't take the new one with it.
        // Only in a split pane: elsewhere the app is told of a new size on the same surface.
        if (!LocalInSplitPane.current) SizedMapSurface(modifier)
        else BoxWithConstraints(modifier) { key(constraints.maxWidth, constraints.maxHeight) { SizedMapSurface(Modifier.fillMaxSize()) } }
    }

    @Composable
    private fun SizedMapSurface(modifier: Modifier) {
        val owner = remember { Any() }
        val dpi = runtime.densityDpi
        val currentDpi = rememberUpdatedState(dpi)
        // The surface as last offered, so a density change (a layout with its own) offers it again at the new one.
        val offered = remember { OfferedSurface() }
        LaunchedEffect(dpi) {
            val s = offered.surface ?: return@LaunchedEffect
            if (s.isValid) conn.surfaceAvailable(owner, s, offered.width, offered.height, dpi)
        }
        AndroidView(
            // Clipped: up to Android 10 a SurfaceView punches its hole by clearing the whole canvas
            // clip, which without this erases everything drawn before it (a bar on the left, the
            // background), leaving it black.
            modifier = modifier.clipToBounds(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = Unit
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            offered.surface = holder.surface; offered.width = width; offered.height = height
                            conn.surfaceAvailable(owner, holder.surface, width, height, currentDpi.value)
                        }
                        override fun surfaceDestroyed(holder: SurfaceHolder) { offered.surface = null; conn.surfaceDestroyed(owner) }
                    })
                }
            },
        )
        DisposableEffect(owner) { onDispose { conn.surfaceDestroyed(owner) } }
    }

    override val mapCardBottomInsetDp: Int get() = runtime.settings.look.mapCardBottomInset
    override fun setVisibleArea(left: Int, top: Int, right: Int, bottom: Int) = conn.setVisibleArea(Rect(left, top, right, bottom))
    override fun setStableArea(left: Int, top: Int, right: Int, bottom: Int) = conn.setStableArea(Rect(left, top, right, bottom))
    override fun mapScroll(dx: Float, dy: Float) { conn.scroll(dx, dy) }
    override fun mapFling(vx: Float, vy: Float) { conn.fling(vx, vy) }
    override fun mapScale(focusX: Float, focusY: Float, factor: Float) { conn.scale(focusX, focusY, factor) }
    override fun mapClick(x: Float, y: Float) { conn.click(x, y) }
}

/**
 * The dashboard card of a navigation app that runs full screen only: for
 * versions older than the one it knows works on its dashboard ([AppQuirks.dashboardNavigationSupported]):
 * the app's icon and name, and a tap opens it.
 */
@Composable
fun CarAppLauncherCard(info: CarAppInfo, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer).carClickable(LocalCardOutline.current ?: RectangleShape, card = LocalCardOutline.current != null, onClick = onOpen).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        info.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(72.dp).clip(CircleShape)) }
        Spacer(Modifier.height(16.dp))
        Text(info.label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** A map surface as last offered to the app, with its size. */
private class OfferedSurface(var surface: android.view.Surface? = null, var width: Int = 0, var height: Int = 0)
