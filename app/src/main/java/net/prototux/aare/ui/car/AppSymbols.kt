package net.prototux.aare.ui.car

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.host.CarAppInfo

/** What an app is for, for a theme that draws symbols instead of the apps' own icons. */
internal enum class AppSymbol {
    NAVIGATION, MUSIC, RADIO, BOOKS, VIDEO, PHONE, MESSAGES, CALENDAR, CHARGING, WEATHER, PLACE, BROWSER,
    SETTINGS, NOTIFICATIONS, CAR, GAUGE, HOME, PHONE_SCREEN, VOICE, EXIT, OTHER,
}

internal val AppSymbol.icon: ImageVector
    get() = when (this) {
        AppSymbol.NAVIGATION -> Icons.Rounded.Navigation
        AppSymbol.MUSIC -> Icons.Rounded.MusicNote
        AppSymbol.RADIO -> Icons.Rounded.GraphicEq
        AppSymbol.BOOKS -> Icons.Rounded.Headphones
        AppSymbol.VIDEO -> Icons.Rounded.Movie
        AppSymbol.PHONE -> Icons.Rounded.Call
        AppSymbol.MESSAGES -> Icons.Rounded.Forum
        AppSymbol.CALENDAR -> Icons.Rounded.CalendarMonth
        AppSymbol.CHARGING -> Icons.Rounded.Bolt
        AppSymbol.WEATHER -> Icons.Rounded.Cloud
        AppSymbol.PLACE -> Icons.Rounded.Place
        AppSymbol.BROWSER -> Icons.Rounded.Public
        AppSymbol.SETTINGS -> Icons.Rounded.Settings
        AppSymbol.NOTIFICATIONS -> Icons.Rounded.Notifications
        AppSymbol.CAR -> Icons.Rounded.DirectionsCar
        AppSymbol.GAUGE -> Icons.Rounded.Speed
        AppSymbol.HOME -> Icons.Rounded.Home
        AppSymbol.PHONE_SCREEN -> Icons.Rounded.Smartphone
        AppSymbol.VOICE -> Icons.Rounded.Mic
        AppSymbol.EXIT -> Icons.Rounded.Clear
        AppSymbol.OTHER -> Icons.Rounded.Apps
    }

/**
 * The symbol for an app: by its [kind] on the car screen for the built-in ones, then by what its
 * package name says (neither Android nor the car has a category for podcasts or a calendar), what
 * it declared itself to the car as ([carCategories]) and to Android ([category], from its
 * ApplicationInfo).
 */
internal fun appSymbol(
    kind: CarAppKind,
    isNavigation: Boolean,
    packageName: String,
    carCategories: Set<String> = emptySet(),
    category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
): AppSymbol = when (kind) {
    CarAppKind.PHONE -> AppSymbol.PHONE
    CarAppKind.SETTINGS -> AppSymbol.SETTINGS
    CarAppKind.NOTIFICATIONS -> AppSymbol.NOTIFICATIONS
    CarAppKind.BROWSER -> AppSymbol.BROWSER
    CarAppKind.CAR_DATA -> AppSymbol.CAR
    CarAppKind.OBD -> AppSymbol.GAUGE
    CarAppKind.VIDEOS -> AppSymbol.VIDEO
    CarAppKind.HOME -> AppSymbol.HOME
    CarAppKind.PHONE_SCREEN -> AppSymbol.PHONE_SCREEN
    CarAppKind.EXIT -> AppSymbol.EXIT
    CarAppKind.ASSISTANT -> AppSymbol.VOICE
    CarAppKind.MESSAGING -> AppSymbol.MESSAGES
    CarAppKind.NAVIGATION -> AppSymbol.NAVIGATION
    CarAppKind.MEDIA, CarAppKind.TEMPLATED, CarAppKind.STANDALONE ->
        if (isNavigation) AppSymbol.NAVIGATION
        else symbolByName(packageName)
            ?: AppSymbol.MUSIC.takeIf { kind == CarAppKind.MEDIA }
            ?: symbolByCarCategory(carCategories)
            ?: symbolByCategory(category)
            ?: AppSymbol.OTHER
}

/** What a package name says an app is for, or null. */
private fun symbolByName(packageName: String): AppSymbol? {
    val name = packageName.lowercase()
    return NAME_WORDS.firstOrNull { (word, _) -> word in name }?.second
}

private val NAME_WORDS = listOf(
    "podcast" to AppSymbol.RADIO, "radio" to AppSymbol.RADIO, "audiobook" to AppSymbol.BOOKS,
    "calendar" to AppSymbol.CALENDAR, "weather" to AppSymbol.WEATHER, "charging" to AppSymbol.CHARGING,
    "browser" to AppSymbol.BROWSER, "dialer" to AppSymbol.PHONE, "messag" to AppSymbol.MESSAGES, "mail" to AppSymbol.MESSAGES,
)

private fun symbolByCarCategory(categories: Set<String>): AppSymbol? {
    fun declares(name: String) = CarAppInfo.CATEGORY_PREFIX + name in categories
    return when {
        declares("MESSAGING") -> AppSymbol.MESSAGES
        declares("CALLING") -> AppSymbol.PHONE
        declares("CHARGING") -> AppSymbol.CHARGING
        declares("WEATHER") -> AppSymbol.WEATHER
        declares("IOT") -> AppSymbol.HOME
        declares("POI") || declares("PARKING") -> AppSymbol.PLACE
        else -> null
    }
}

private fun symbolByCategory(category: Int): AppSymbol? = when (category) {
    ApplicationInfo.CATEGORY_MAPS -> AppSymbol.NAVIGATION
    ApplicationInfo.CATEGORY_AUDIO -> AppSymbol.MUSIC
    ApplicationInfo.CATEGORY_VIDEO -> AppSymbol.VIDEO
    ApplicationInfo.CATEGORY_SOCIAL -> AppSymbol.MESSAGES
    else -> null
}

/** What the phone knows of an app that its entry on the car screen doesn't carry. [oneColor]: its own one-colour icon, if it has one. */
@Immutable
internal class AppIconFacts(val category: Int, val carCategories: Set<String>, val oneColor: ImageBitmap?)

/** [AppIconFacts] by package, read once: only a theme that draws symbols asks for them. */
private object KnownAppIcons {
    private val known = ConcurrentHashMap<String, AppIconFacts>()

    fun now(packageName: String): AppIconFacts? = known[packageName]

    suspend fun of(context: Context, packageName: String): AppIconFacts = known[packageName]
        ?: withContext(Dispatchers.IO) { read(context.packageManager, packageName) }.also { known[packageName] = it }

    private fun read(pm: PackageManager, packageName: String): AppIconFacts {
        val info = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
        return AppIconFacts(
            category = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) info?.category ?: ApplicationInfo.CATEGORY_UNDEFINED else ApplicationInfo.CATEGORY_UNDEFINED,
            carCategories = runCatching { carCategories(pm, packageName) }.getOrDefault(emptySet()),
            oneColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && info != null) runCatching { oneColor(pm.getApplicationIcon(info)) }.getOrNull() else null,
        )
    }

    private fun carCategories(pm: PackageManager, packageName: String): Set<String> {
        val intent = Intent(CarAppInfo.SERVICE_ACTION).setPackage(packageName)
        val flags = PackageManager.GET_RESOLVED_FILTER
        val found = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
            else @Suppress("DEPRECATION") pm.queryIntentServices(intent, flags)
        return buildSet { found.forEach { service -> service.filter?.categoriesIterator()?.forEach { add(it) } } }
    }

    /** The one-colour layer of an adaptive icon, as much of it as an icon's mask shows: a layer is half as large again as that. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun oneColor(icon: Drawable): ImageBitmap? {
        val layer = (icon as? AdaptiveIconDrawable)?.monochrome ?: return null
        val bitmap = createBitmap(ICON_PX, ICON_PX)
        layer.setBounds(-ICON_PX / 4, -ICON_PX / 4, ICON_PX + ICON_PX / 4, ICON_PX + ICON_PX / 4)
        layer.draw(Canvas(bitmap))
        return bitmap.asImageBitmap()
    }

    /** As large as the apps' own icons are loaded. */
    private const val ICON_PX = 128
}

/** [AppIconFacts] of [app]; null until they are read, and for AARE's own screens, which need none. */
@Composable
internal fun rememberAppIconFacts(app: CarAppEntry): AppIconFacts? {
    val context = LocalContext.current
    if (app.packageName.isEmpty() || app.packageName == context.packageName) return null
    val facts by produceState(KnownAppIcons.now(app.packageName), app.packageName) {
        value = KnownAppIcons.of(context, app.packageName)
    }
    return facts
}
