package net.prototux.aare.host

import android.content.pm.PackageManager
import android.os.Build
import android.os.IInterface
import android.util.Log
import androidx.car.app.IAppManager
import androidx.car.app.model.Header
import androidx.car.app.model.Template
import androidx.car.app.model.TemplateInfo
import androidx.car.app.model.TemplateWrapper
import androidx.car.app.navigation.model.MapTemplate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.core.content.pm.PackageInfoCompat
import net.prototux.aare.R

/** The app's screens: the template of the one on top, fetched when the app says it changed, and how many there are. */
internal class CarAppTemplates(
    shared: CarAppShared,
    private val calls: CarAppCalls,
    /** The app can't be shown: what the driver is told, and the reason for the log. */
    private val fail: (message: String, reason: String) -> Unit,
) : CarAppPart(shared) {
    /**
     * Every reply is applied, even one equal to the current template: CarIcon.equals finds all bitmaps equal (a new
     * maneuver arrow), and a refused toggle comes back unchanged but must still reset the optimistic UI state.
     */
    var template by mutableStateOf<Template?>(null, neverEqualPolicy())
        private set
    var templateId by mutableStateOf<String?>(null)
        private set
    private var appManager: IAppManager? = null
    /** Screen stack of the last template applied, top first (as ScreenManager lists it). */
    private var screenStack: List<TemplateInfo> = emptyList()
    /** How many screens the app has stacked: 1 on its first, where its Back does nothing. */
    val screens: Int get() = screenStack.size
    /** getTemplate calls started / the newest one applied: replies can come back out of order. */
    private var fetchSeq = 0
    private var appliedSeq = 0
    /** A MapTemplate with a new header title is a new screen for this app ([TemplateQuirks.mapHeaderStartsScreen]). */
    private val mapHeaderStartsScreen: Boolean by lazy { TemplateQuirks.mapHeaderStartsScreen(info.packageName, installedVersion()) }

    /** The session is up: [manager] is the app's answer to getManager("app"). */
    fun sessionStarted(manager: Any?) {
        appManager = (manager as? IInterface)?.let { IAppManager.Stub.asInterface(it.asBinder()) }
        screenStack = emptyList() // a new session: its first template is never a refresh
    }

    /** The session is over. Its last template stays, until the next session has one. */
    fun sessionEnded() { appManager = null }

    fun back() {
        val m = appManager ?: return
        calls.call("onBackPressed") { m.onBackPressed(it) }
    }

    fun fetch() {
        val m = appManager ?: return
        val seq = ++fetchSeq
        calls.call("getTemplate", onSuccess = { w ->
            val wrapper = w as? TemplateWrapper ?: return@call
            if (seq < appliedSeq) return@call
            appliedSeq = seq
            val (next, nextId) = contentOf(wrapper) ?: run {
                Log.w(TAG, "${info.packageName}: a template without its content")
                // The screen shown stays; with none yet it would wait for one for ever.
                if (template == null) fail(context.getString(R.string.carapp_error_start, info.label), "getTemplate: a template without its content")
                return@call
            }
            val stack = runCatching { wrapper.templateInfosForScreenStack }.getOrNull().orEmpty()
            val refresh = templateId != null && isRefresh(screenStack, stack) &&
                (!mapHeaderStartsScreen || keepsMapHeader(template, next))
            screenStack = stack
            template = next
            // A refresh of the same screen (search results while typing, a navigation update, a
            // toggled row) keeps the on-screen state: what's typed, pan mode, the scroll position.
            // For a few apps a MapTemplate with a new header title starts afresh too.
            if (!refresh) templateId = nextId
        }) { m.getTemplate(it) }
    }

    private fun installedVersion(): Long? = runCatching {
        val pi = if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(info.packageName, PackageManager.PackageInfoFlags.of(0))
            else @Suppress("DEPRECATION") context.packageManager.getPackageInfo(info.packageName, 0)
        PackageInfoCompat.getLongVersionCode(pi)
    }.getOrNull()
}

/**
 * Whether a template with the screen stack [new] refreshes the one with [old]. The library never sets
 * TemplateWrapper.isRefresh and wraps every template with a new id, so it is decided from the screen
 * stack: same depth, same screens below the top (class and id: their ids are stable) and the same
 * template class on top. The list is top first.
 */
internal fun isRefresh(old: List<TemplateInfo>, new: List<TemplateInfo>): Boolean =
    new.isNotEmpty() && new.size == old.size && new.drop(1) == old.drop(1) &&
        new[0].templateClass == old[0].templateClass

/**
 * Whether [new] keeps [old]'s header title, for an app whose MapTemplate header title tells its
 * screens apart ([TemplateQuirks.mapHeaderStartsScreen]). Any other pair of templates does.
 */
@Suppress("DEPRECATION") // MapTemplate: deprecated, still used
internal fun keepsMapHeader(old: Template?, new: Template?): Boolean =
    old !is MapTemplate || new !is MapTemplate || sameHeaderTitle(old.header, new.header)

/** Same title, or both without a header (a header and none differ, whatever its title). */
internal fun sameHeaderTitle(a: Header?, b: Header?): Boolean =
    if (a == null || b == null) a == null && b == null else a.title == b.title
