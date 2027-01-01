package net.prototux.aare.ui.car

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.CarTextField
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.launch.FieldKeys
import net.prototux.aare.media.Placeholder
import java.io.ByteArrayInputStream

/**
 * A plain web browser on the car screen: a [WebView] rendered inside AARE's own projection. A
 * toolbar on top drives it (back, forward, reload, home and an address field), and because the
 * phone's IME can't appear on the car's virtual display, the address field uses AARE's own
 * [CarKeyboard]. Typing a URL opens it; anything else is a DuckDuckGo search. Tapping a text
 * field in the page opens the same keyboard for that field ([PageInput]).
 *
 * Plain http:// pages are blocked (only https:// is loaded), because the app's network security
 * config allows cleartext for Jellyfin on a user-chosen home network.
 *
 * AARE is not a certified Android Auto app, so this is a parked convenience: like the phone-screen
 * mirror it is paused while driving.
 */
/** Over the page's black: a glass theme's translucent toolbar and keyboard made solid (see OverMap). */
@Composable
internal fun BrowserScreen(runtime: CarRuntime, driving: Boolean, startUrl: String, modifier: Modifier) =
    OverMap { BrowserContent(runtime, driving, startUrl, modifier) }

@Composable
private fun BrowserContent(runtime: CarRuntime, driving: Boolean, startUrl: String, modifier: Modifier) {
    val home = startUrl.ifBlank { Settings.BROWSER_DEFAULT_URL }
    var web by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(home) }
    var canBack by remember { mutableStateOf(false) }
    var canForward by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    // The keyboard for the page's focused text field, or null (#148).
    var pageField by remember { mutableStateOf<FieldKeys?>(null) }
    var blockedUrl by remember { mutableStateOf<String?>(null) }
    // The page's own process died (a heavy page, or the phone low on memory) and took the WebView
    // with it: nothing is loaded until the user opens a page again, which makes a new WebView.
    var stopped by remember { mutableStateOf(false) }
    var firstUrl by remember { mutableStateOf(home) }

    fun openUrl(url: String) {
        if (stopped && !isPlainHttpUrl(url)) {
            blockedUrl = null
            currentUrl = url
            firstUrl = url
            stopped = false
        } else if (isPlainHttpUrl(url)) {
            blockedUrl = url
            currentUrl = url
            pageField = null
        } else {
            blockedUrl = null
            web?.loadUrl(url)
        }
    }

    fun go(query: String) {
        openUrl(toUrl(query))
        editing = false
    }

    fun closePageField() {
        if (pageField != null) web?.evaluateJavascript(PageInput.BLUR, null)
        pageField = null
    }

    // After a tap on the page: the keyboard for the field it focused, if any.
    fun checkPageField() {
        web?.evaluateJavascript(PageInput.FOCUSED_FIELD) { result ->
            pageField = PageInput.keyboardFor(PageInput.unquote(result))
            if (pageField != null) web?.postDelayed({ web?.evaluateJavascript(PageInput.SHOW_FIELD, null) }, SHOW_FIELD_DELAY_MS)
        }
    }

    fun canDismissBlocked(): Boolean {
        val loaded = web?.url
        return blockedUrl != null && !loaded.isNullOrBlank() && !isPlainHttpUrl(loaded)
    }

    fun navigateBack() {
        if (canDismissBlocked()) {
            blockedUrl = null
            currentUrl = web?.url ?: home
        } else {
            blockedUrl = null
            web?.goBack()
        }
    }

    DisposableEffect(Unit) {
        // Back closes a keyboard first, then dismisses a blocked-http overlay or walks page history.
        val back: () -> Boolean = {
            when {
                editing -> { editing = false; true }
                pageField != null -> { closePageField(); true }
                canDismissBlocked() -> { blockedUrl = null; currentUrl = web?.url ?: home; true }
                web?.canGoBack() == true -> { blockedUrl = null; web?.goBack(); true }
                else -> false
            }
        }
        runtime.registerScreenBack(CarRuntime.BROWSER_ID, back)
        onDispose { runtime.unregisterScreenBack(CarRuntime.BROWSER_ID, back) }
    }

    Box(modifier.background(Color.Black)) {
        if (driving) {
            Placeholder(stringResource(R.string.browser_paused_driving), loading = false, icon = Icons.Rounded.PauseCircle)
            return@Box
        }
        Column(Modifier.fillMaxSize()) {
            // Toolbar
            Row(
                // Its own knob pane: a tilt goes between the bar, the page and the rail.
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 6.dp, vertical = 6.dp).rotaryArea(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), canBack || canDismissBlocked()) { navigateBack() }
                ToolButton(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.browser_forward), canForward) { blockedUrl = null; web?.goForward() }
                ToolButton(Icons.Rounded.Refresh, stringResource(R.string.browser_reload)) {
                    val u = blockedUrl
                    if (stopped) openUrl(currentUrl)
                    else if (u != null && (web?.url.isNullOrBlank() || isPlainHttpUrl(web?.url))) openUrl(u)
                    else { blockedUrl = null; web?.reload() }
                }
                CarTextField(
                    value = if (editing) address else currentUrl,
                    hint = stringResource(R.string.browser_address_hint),
                    editing = editing,
                    onFocus = { closePageField(); address = currentUrl; editing = true },
                    onClear = { address = "" },
                    leadingIcon = Icons.Rounded.Public,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                ToolButton(Icons.Rounded.Home, stringResource(R.string.browser_home)) { openUrl(home) }
            }
            // The page; on a car with a knob and no touch, a cursor stands in for the finger.
            CursorPane(Modifier.fillMaxWidth().weight(1f)) {
                if (stopped) {
                    Placeholder(stringResource(R.string.browser_page_stopped), loading = false, icon = Icons.Rounded.Refresh)
                } else AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val u = request.url?.toString()
                                    if (isPlainHttpUrl(u)) {
                                        if (request.isForMainFrame) {
                                            blockedUrl = u
                                            currentUrl = u!!
                                            pageField = null
                                        }
                                        return true
                                    }
                                    if (request.isForMainFrame) blockedUrl = null
                                    return false
                                }

                                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                                    val u = request.url?.toString()
                                    if (isPlainHttpUrl(u)) {
                                        if (request.isForMainFrame) {
                                            view.post {
                                                blockedUrl = u
                                                currentUrl = u!!
                                                pageField = null
                                            }
                                        }
                                        return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                                    }
                                    return null
                                }

                                // Without this Android ends all of AARE, and the drive's session with it.
                                @RequiresApi(Build.VERSION_CODES.O)
                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    DiagLog.add("browser: the page's process ended (${if (detail.didCrash()) "crashed" else "killed by Android"})")
                                    if (web === view) {
                                        web = null
                                        canBack = false; canForward = false
                                        pageField = null
                                        stopped = true
                                    }
                                    return true
                                }

                                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                    if (!isPlainHttpUrl(url)) blockedUrl = null
                                    url?.let { currentUrl = it }
                                    canBack = view.canGoBack(); canForward = view.canGoForward()
                                    pageField = null
                                }
                            }
                            // Touching the page ends typing in the address bar; a tap (not a scroll)
                            // then checks whether it focused a text field, once the page has handled it.
                            val slop = ViewConfiguration.get(ctx).scaledTouchSlop
                            var downX = 0f
                            var downY = 0f
                            @SuppressLint("ClickableViewAccessibility")
                            setOnTouchListener { v, e ->
                                when (e.actionMasked) {
                                    MotionEvent.ACTION_DOWN -> { editing = false; downX = e.x; downY = e.y }
                                    MotionEvent.ACTION_UP -> if (kotlin.math.hypot(e.x - downX, e.y - downY) <= slop) {
                                        v.postDelayed({ checkPageField() }, FIELD_CHECK_DELAY_MS)
                                    }
                                }
                                false
                            }
                            web = this
                            openUrl(firstUrl)
                        }
                    },
                    onRelease = { it.destroy() },
                    modifier = Modifier.fillMaxSize(),
                )
                if (blockedUrl != null) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        Placeholder(stringResource(R.string.browser_http_blocked), loading = false, icon = Icons.Rounded.Lock)
                    }
                }
            }
            // Car keyboard for the address field or the page (the phone IME can't show on the car display).
            val field = pageField
            if (editing) {
                val sink = object : KeyboardSink {
                    override fun type(text: String) { address += text }
                    override fun backspace() { address = address.dropLast(1) }
                    override fun submit() { go(address) }
                    override fun hide() { editing = false }
                }
                CarKeyboard(KeyboardMode.Web, sink, submitIcon = Icons.Rounded.Public)
            } else if (field != null) {
                val sink = object : KeyboardSink {
                    override fun type(text: String) { web?.evaluateJavascript(PageInput.insert(text), null) }
                    override fun backspace() { web?.evaluateJavascript(PageInput.BACKSPACE, null) }
                    override fun submit() { web?.evaluateJavascript(PageInput.SUBMIT, null); pageField = null }
                    override fun hide() { closePageField() }
                }
                CarKeyboard(field.mode, sink, submitIcon = Icons.AutoMirrored.Rounded.KeyboardReturn, latin = field.latin)
            }
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        ButtonIcon(icon, desc, tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
    }
}

/** The page handles a tap (focus, click) before we ask it what has the focus. */
private const val FIELD_CHECK_DELAY_MS = 150L

/** Time for the keyboard to take its place before the field is scrolled back into view. */
private const val SHOW_FIELD_DELAY_MS = 300L

/** True when [url] uses plain cleartext http:// (blocked in the car browser). */
internal fun isPlainHttpUrl(url: String?): Boolean {
    val u = url?.trim() ?: return false
    return u.startsWith("http://", ignoreCase = true)
}

/** A URL to open: an address as-is (adding https:// when it has no scheme), or a DuckDuckGo search. */
internal fun toUrl(query: String): String {
    val q = query.trim()
    return when {
        q.startsWith("http://", ignoreCase = true) || q.startsWith("https://", ignoreCase = true) -> q
        q.isNotEmpty() && !q.contains(' ') && q.contains('.') -> "https://$q"
        else -> "https://duckduckgo.com/?q=" + Uri.encode(q)
    }
}
