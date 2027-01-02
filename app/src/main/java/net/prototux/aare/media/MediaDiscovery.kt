package net.prototux.aare.media

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

/**
 * Finds media apps: services answering the media3 MediaLibraryService or the legacy
 * MediaBrowserService action, one per package (media3 preferred). Rescans on package changes.
 */
internal class MediaDiscovery(private val context: Context, private val scope: CoroutineScope) {
    private val _apps = MutableStateFlow<List<MediaApp>>(emptyList())
    val apps: StateFlow<List<MediaApp>> = _apps.asStateFlow()

    private val _carMedia = MutableStateFlow<List<MediaApp>>(emptyList())

    /** The subset that declares `<uses name="media"/>` in its Android Auto descriptor. */
    val carMediaApps: StateFlow<List<MediaApp>> = _carMedia.asStateFlow()

    private var scan: Job? = null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = refresh()
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            // system broadcasts still reach a non-exported receiver
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
        }
        refresh()
    }

    /** Rescans after a short debounce: an app update sends several broadcasts in a row. */
    fun refresh() {
        scan?.cancel()
        scan = scope.launch {
            delay(250)
            val (all, car) = withContext(Dispatchers.IO) { scan() }
            _apps.value = all
            _carMedia.value = all.filter { it.packageName in car }
        }
    }

    fun release() {
        scan?.cancel()
        if (registered) runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    private fun scan(): Pair<List<MediaApp>, Set<String>> {
        val pm = context.packageManager
        val services = LinkedHashMap<String, ResolveInfo>()
        for (action in listOf(ACTION_MEDIA3_LIBRARY, ACTION_LEGACY_BROWSER)) {
            for (ri in pm.services(Intent(action))) {
                val si = ri.serviceInfo ?: continue
                if (si.packageName == context.packageName || !si.exported) continue
                if (si.packageName !in services) services[si.packageName] = ri
            }
        }
        val car = HashSet<String>()
        val apps = services.values.mapNotNull { ri ->
            val si = ri.serviceInfo
            try {
                val appInfo = pm.appInfo(si.packageName)
                if (declaresCarMedia(pm, appInfo)) car += si.packageName
                MediaApp(
                    packageName = si.packageName,
                    service = ComponentName(si.packageName, si.name),
                    label = appInfo.loadLabel(pm).toString(),
                    icon = runCatching { iconBitmap(appInfo.loadIcon(pm), si.packageName, ICON_PX) }.getOrNull(),
                )
            } catch (e: Exception) {
                Log.w(TAG, "skipping ${si.packageName}: $e")
                null
            }
        }.sortedBy { it.label.lowercase() }
        return apps to car
    }

    /** Reads the `com.google.android.gms.car.application` descriptor and looks for `<uses name="media"/>`. */
    private fun declaresCarMedia(pm: PackageManager, appInfo: ApplicationInfo): Boolean {
        val res = appInfo.metaData?.getInt(META_CAR_APPLICATION, 0)?.takeIf { it != 0 } ?: return false
        return try {
            pm.getResourcesForApplication(appInfo).getXml(res).use { xml ->
                var type = xml.eventType
                while (type != XmlPullParser.END_DOCUMENT) {
                    if (type == XmlPullParser.START_TAG && xml.name == "uses" && xml.getAttributeValue(null, "name") == "media") return true
                    type = xml.next()
                }
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun PackageManager.services(intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= 33) queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        else @Suppress("DEPRECATION") queryIntentServices(intent, 0)

    private fun PackageManager.appInfo(pkg: String): ApplicationInfo =
        if (Build.VERSION.SDK_INT >= 33) getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
        else @Suppress("DEPRECATION") getApplicationInfo(pkg, PackageManager.GET_META_DATA)

    /**
     * Spotify's adaptive icon ships with no background layer, so compositing it as is leaves the
     * foreground floating on nothing; give it the same solid black backing it gets elsewhere, with
     * the system's own adaptive-icon mask rather than a hand-drawn shape.
     */
    private fun iconBitmap(icon: Drawable, packageName: String, sizePx: Int): Bitmap {
        // AdaptiveIconDrawable needs Android 8; below that Spotify's icon is used as is (no black backing).
        val drawable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageName == SPOTIFY_PACKAGE && icon is AdaptiveIconDrawable)
            AdaptiveIconDrawable(ColorDrawable(Color.BLACK), icon.foreground) else icon
        return drawable.toBitmap(sizePx, sizePx)
    }

    companion object {
        private const val TAG = "AareMediaApps"
        const val ACTION_MEDIA3_LIBRARY = "androidx.media3.session.MediaLibraryService"
        const val ACTION_LEGACY_BROWSER = "android.media.browse.MediaBrowserService"
        private const val META_CAR_APPLICATION = "com.google.android.gms.car.application"
        private const val SPOTIFY_PACKAGE = "com.spotify.music"
        private const val ICON_PX = 128
    }
}
