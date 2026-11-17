package net.prototux.aare.mirror

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.Placeholder
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.ui.car.CarScreen

/**
 * The phone's screen on the car screen, for apps AARE can't host (Google Maps, Waze…). Touches
 * go back to the phone through [MirrorTouchService]. While driving it only shows a navigation
 * app, which needs [MirrorTouchService] to know the app in front. It is paused, with no frames
 * sent and no touch replayed, while the phone is locked.
 */
@Composable
internal fun MirrorScreen(runtime: CarRuntime, driving: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val guidance by CarNotificationListener.guidance.collectAsState()
    val foreground by MirrorTouchService.foregroundApp.collectAsState()
    val navApps = KNOWN_NAVIGATION + listOfNotNull(guidance?.packageName) + runtime.navigationPackages()
    // Driving: only when the app in front is known to be a navigation app. An unknown one (no
    // accessibility service) could be anything, a video included, even while a route is guiding.
    val locked = rememberKeyguardLocked()
    val allowed = !locked && (!driving || (foreground != null && foreground in navApps))
    var mirroring by remember { mutableStateOf(true) }
    // The screen-capture consent. Car audio through Shizuku, root or an audio policy never asks
    // for it, so the phone screen can be the only thing that needs it (#159).
    val consent = ProjectionService.state.collectAsState().value.audioCapture
    // The way out: this screen has no rail, so a touch anywhere brings up a floating button that
    // goes back to the menu. It fades away by itself when the driver stops touching the screen.
    var exitVisible by remember { mutableStateOf(false) }
    var lastTouchMs by remember { mutableLongStateOf(0L) }
    fun touched() {
        exitVisible = true
        lastTouchMs = SystemClock.elapsedRealtime()
    }
    LaunchedEffect(exitVisible, lastTouchMs) {
        if (exitVisible) {
            delay(EXIT_BALL_VISIBLE_MS)
            exitVisible = false
        }
    }

    DisposableEffect(Unit) {
        val back: () -> Boolean = { MirrorTouchService.instance?.back() == true }
        runtime.screenBack = back
        // The next screen installs its own handler before this one fades out: leave that one alone.
        onDispose {
            if (runtime.screenBack === back) runtime.screenBack = null
            PhoneMirror.detach()
        }
    }

    Box(modifier.background(Color.Black).pointerInput(Unit) {
        // Only reveals the floating button; the mirror's own handler below replays the touch.
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            touched()
        }
    }) {
        if (allowed) key(consent) {
            // A new view when the consent comes or goes, so the mirror starts as soon as it's given.
            AndroidView(
                factory = { ctx ->
                    var surface: Surface? = null
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                surface = Surface(st)
                                mirroring = PhoneMirror.attach(runtime.projection(), surface!!, w, h, runtime.densityDpi)
                            }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                surface?.let { mirroring = PhoneMirror.attach(runtime.projection(), it, w, h, runtime.densityDpi) }
                            }
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                PhoneMirror.detach()
                                surface?.release(); surface = null
                                return true
                            }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Touches are caught above the mirror and replayed on the phone.
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    touched()
                    val start = down.uptimeMillis
                    val points = arrayListOf(down.position)
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        points += c.position
                        c.consume()
                        if (!c.pressed) {
                            replay(context, size.width, size.height, points.map { it.x to it.y }, c.uptimeMillis - start, viewConfiguration.touchSlop)
                            break
                        }
                    }
                }
            })
        }
        when {
            locked -> Placeholder(stringResource(R.string.mirror_locked_placeholder),
                loading = false, icon = Icons.Rounded.Lock)
            !allowed -> Placeholder(
                if (MirrorTouchService.instance == null) stringResource(R.string.mirror_driving_no_accessibility)
                else stringResource(R.string.mirror_driving_nav_only),
                loading = false, icon = Icons.Rounded.PauseCircle)
            !mirroring -> Placeholder(stringResource(if (consent) R.string.mirror_capture_failed else R.string.mirror_need_screen_capture),
                loading = false, icon = Icons.Rounded.PhoneAndroid, modifier = Modifier.background(Color.Black))
            MirrorTouchService.instance == null -> Placeholder(stringResource(R.string.mirror_need_accessibility),
                loading = false, icon = Icons.Rounded.TouchApp, modifier = Modifier.fillMaxSize())
        }
        AnimatedVisibility(
            visible = exitVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp),
        ) {
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(Color(0xCC000000))
                    .clickable { runtime.ui.screen = CarScreen.Dashboard },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Home, stringResource(R.string.mirror_exit_to_menu),
                    tint = Color.White, modifier = Modifier.size(36.dp))
            }
        }
    }
}

/** Whether the phone is locked (lock screen up or screen off), kept current from the screen and unlock broadcasts. */
@Composable
private fun rememberKeyguardLocked(): Boolean {
    val context = LocalContext.current
    val keyguard = remember { context.getSystemService(KeyguardManager::class.java) }
    var locked by remember { mutableStateOf(keyguard.isKeyguardLocked) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { locked = keyguard.isKeyguardLocked }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        locked = keyguard.isKeyguardLocked
        onDispose { context.unregisterReceiver(receiver) }
    }
    return locked
}

/** Replays a car gesture on the phone: car pixels to phone pixels, through the letterboxing. */
private fun replay(context: android.content.Context, viewW: Int, viewH: Int, points: List<Pair<Float, Float>>, durationMs: Long, slop: Float) {
    val touch = MirrorTouchService.instance ?: return
    val phone = PhoneMirror.phoneScreenSize(context)
    // The mirror keeps the phone's aspect ratio, centered.
    val scale = minOf(viewW.toFloat() / phone.x, viewH.toFloat() / phone.y)
    val ox = (viewW - phone.x * scale) / 2
    val oy = (viewH - phone.y * scale) / 2
    val mapped = points.map { (x, y) -> (x - ox) / scale to (y - oy) / scale }
        .filter { (x, y) -> x in 0f..phone.x.toFloat() && y in 0f..phone.y.toFloat() }
    if (mapped.isEmpty()) return
    val (x0, y0) = points.first()
    val moved = points.any { (x, y) -> kotlin.math.hypot(x - x0, y - y0) > slop }
    if (moved) touch.swipe(mapped.filterIndexed { i, _ -> i % 3 == 0 || i == mapped.lastIndex }, durationMs)
    else if (durationMs > 500) touch.swipe(listOf(mapped.first()), durationMs) // long press
    else touch.tap(mapped.first().first, mapped.first().second)
}

/**
 * Navigation apps that can't be hosted, recognised even before they post guidance: while driving,
 * the phone screen shows only these (or the app guiding). Many have no Android Auto support, or
 * only Google's, so the phone screen is how they reach the car.
 */
internal val KNOWN_NAVIGATION = setOf(
    "com.google.android.apps.maps",
    "com.google.android.apps.mapslite", // Google Maps Go
    "com.waze",
    "com.here.app.maps",
    "com.sygic.aura",
    "com.tomtom.gplay.navapp",
    "com.generalmagic.magicearth",
    "com.mapfactor.navigator",
    "cz.seznam.mapy", // Mapy.com
    "com.huawei.maps.app", // Petal Maps, on phones without Google services
    // China (#150)
    "com.autonavi.minimap", // Amap (Gaode)
    "com.autonavi.amapauto", // Amap Auto
    "com.baidu.BaiduMap",
    "com.tencent.map",
    // Russia and neighbours
    "ru.yandex.yandexnavi",
    "ru.yandex.yandexmaps",
    "ru.dublgis.dgismobile", // 2GIS
    "com.navitel",
    // South Korea
    "com.nhn.android.nmap", // Naver Map
    "net.daum.android.map", // KakaoMap
    "com.locnall.KimGiSa", // Kakao Navi
    "com.skt.tmap.ku", // TMAP
)

/** How long the floating way out stays on screen after the last touch. */
private const val EXIT_BALL_VISIBLE_MS = 4_000L
