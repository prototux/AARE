package net.prototux.aare.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.ui.layout.DashLayoutPhoneEditor
import net.prototux.aare.Settings
import net.prototux.aare.permissions.Capability
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashItem
import net.prototux.aare.ui.car.rotateOptions
import net.prototux.aare.ui.car.DashboardCardsEditor
import net.prototux.aare.ui.car.RailWidget
import net.prototux.aare.ui.car.RailWidgetsEditor
import net.prototux.aare.ui.car.StyleChoices
import net.prototux.aare.ui.car.WALLPAPER_NAMES
import net.prototux.aare.ui.car.styleSwatch
import net.prototux.aare.ui.theme.CarTextSize

@Composable
internal fun CarScreenSettings(settings: Settings, refresh: Int, openFaces: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { net.prototux.aare.faces.FaceStore.load(ctx) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LookSection(settings)
        DashboardSection(settings, openFaces)
        DrivingSection(settings)
        PhoneScreenSection(settings, refresh)
    }
}

@Composable
private fun LookSection(settings: Settings) {
    var theme by remember { mutableStateOf(settings.look.carTheme) }
    var nightSource by remember { mutableStateOf(settings.look.nightSource) }
    var themeId by remember { mutableStateOf(settings.look.carThemeId) }
    var layoutId by remember { mutableStateOf(settings.look.carLayoutId) }
    var accent by remember { mutableStateOf(settings.look.carAccent) }
    var rail by remember { mutableStateOf(settings.bar.railPosition) }
    var chrome by remember { mutableStateOf(settings.look.carChrome) }
    var darkBar by remember { mutableStateOf(settings.bar.darkBar) }
    var hideBar by remember { mutableStateOf(settings.bar.hideBar) }
    var splitScreen by remember { mutableStateOf(settings.look.splitScreen) }
    var railWidgets by remember { mutableStateOf(RailWidget.parse(settings.bar.railWidgets)) }
    var textSize by remember { mutableStateOf(settings.look.carTextSize) }
    var controlSize by remember { mutableStateOf(settings.look.carControlSize) }
    var appList by remember { mutableStateOf(settings.apps.appListStyle) }
    var appLook by remember { mutableStateOf(net.prototux.aare.ui.car.AppListLook.parse(settings.apps.appListLook)) }
    Section(stringResource(R.string.setup_section_look)) {
        StyleChoices(
            themeId, layoutId, accent,
            choice = { title, options, selected, onSelect -> Choices(title, options, selected, onSelect) },
            onChange = { t, l -> themeId = t; layoutId = l; settings.look.carThemeId = t; settings.look.carLayoutId = l },
            onAccent = { accent = it; settings.look.carAccent = it },
            select = { title, options, selected, onSelect -> Select(title, options, selected, ::styleSwatch, onSelect) },
        )
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_colors), listOf(LookPrefs.THEME_AUTO to stringResource(R.string.setup_choice_colors_auto), LookPrefs.THEME_DARK to stringResource(R.string.setup_choice_dark), LookPrefs.THEME_LIGHT to stringResource(R.string.setup_choice_light)), theme) {
            theme = it; settings.look.carTheme = it
        }
        // Only matters with "Car's day/night": a fixed theme has no night mode to source.
        if (theme == LookPrefs.THEME_AUTO) {
            Spacer(Modifier.height(12.dp))
            Choices(stringResource(R.string.setup_choice_night_source), listOf(
                LookPrefs.NIGHT_SOURCE_CAR to stringResource(R.string.setup_choice_night_source_car),
                LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR to stringResource(R.string.setup_choice_night_source_light_sensor),
            ), nightSource) { nightSource = it; settings.look.nightSource = it }
        }
        Spacer(Modifier.height(12.dp))
        Select(stringResource(R.string.setup_choice_bar), listOf(BarPrefs.RAIL_AUTO to stringResource(R.string.setup_choice_bar_auto), BarPrefs.RAIL_LEFT to stringResource(R.string.setup_choice_left), BarPrefs.RAIL_RIGHT to stringResource(R.string.setup_choice_right), BarPrefs.RAIL_BOTTOM to stringResource(R.string.setup_choice_bottom)), rail) {
            rail = it; settings.bar.railPosition = it
        }
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.app_list_style_title), listOf(net.prototux.aare.ui.car.AppListStyle.GRID.id to stringResource(R.string.app_list_style_grid), net.prototux.aare.ui.car.AppListStyle.LIST.id to stringResource(R.string.app_list_style_list)), appList) {
            appList = it; settings.apps.appListStyle = it
        }
        Text(stringResource(R.string.app_list_style_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (appList == net.prototux.aare.ui.car.AppListStyle.LIST.id) {
            Spacer(Modifier.height(12.dp))
            net.prototux.aare.ui.car.AppListLookChoices(appLook, parts = true, { title, options, selected, onSelect -> Select(title, options, selected, ::styleSwatch, onSelect) }) {
                appLook = it; settings.apps.appListLook = it.id
            }
            Text(stringResource(R.string.app_list_look_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_status_items), listOf(LookPrefs.CHROME_AUTO to stringResource(R.string.setup_choice_status_items_auto), LookPrefs.CHROME_SHOW to stringResource(R.string.setup_choice_status_items_show), LookPrefs.CHROME_HIDE to stringResource(R.string.setup_choice_status_items_hide)), chrome) {
            chrome = it; settings.look.carChrome = it
        }
        Text(stringResource(R.string.setup_hint_status_items), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Toggle(stringResource(R.string.setup_toggle_dark_bar_title), stringResource(R.string.setup_toggle_dark_bar_subtitle), darkBar) { darkBar = it; settings.bar.darkBar = it }
        Toggle(stringResource(R.string.setup_toggle_hide_bar_title), stringResource(R.string.setup_toggle_hide_bar_subtitle), hideBar) { hideBar = it; settings.bar.hideBar = it }
        Toggle(stringResource(R.string.setup_toggle_split_screen_title), stringResource(R.string.setup_toggle_split_screen_subtitle), splitScreen) {
            splitScreen = it; settings.look.splitScreen = it
        }
        Spacer(Modifier.height(12.dp))
        RailWidgetsEditor(railWidgets, 48.dp) { railWidgets = it; settings.bar.railWidgets = it.map(RailWidget::id) }
        Spacer(Modifier.height(12.dp))
        val sizeOptions = listOf(
            CarTextSize.SMALLEST.id to stringResource(R.string.setup_choice_size_smallest),
            CarTextSize.SMALLER.id to stringResource(R.string.setup_choice_size_smaller),
            CarTextSize.DEFAULT.id to stringResource(R.string.setup_choice_size_default),
            CarTextSize.LARGER.id to stringResource(R.string.setup_choice_size_larger),
            CarTextSize.LARGEST.id to stringResource(R.string.setup_choice_size_largest),
        )
        // Text and control size are independent settings (one changes the font scale, the
        // other CarDimens' touch targets), so a user who needs only one doesn't grow both.
        Choices(stringResource(R.string.setup_choice_text_size), sizeOptions, textSize) { textSize = it; settings.look.carTextSize = it }
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_control_size), sizeOptions, controlSize) { controlSize = it; settings.look.carControlSize = it }
    }
}

@Composable
private fun DashboardSection(settings: Settings, openFaces: () -> Unit) {
    val ctx = LocalContext.current
    var cards by remember { mutableStateOf(DashCard.parse(settings.dashboard.dashboardCards)) }
    var mapBig by remember { mutableStateOf(settings.dashboard.dashboardMapBig) }
    var takeTurns by remember { mutableStateOf(settings.dashboard.dashboardTakeTurns) }
    var rotate by remember { mutableIntStateOf(settings.dashboard.dashboardRotateSeconds) }
    val own by net.prototux.aare.faces.FaceStore.own.collectAsState()
    val ownCards = remember(own) { own.mapNotNull { f -> f.spec?.let { net.prototux.aare.ui.car.FaceCard(f.id).id to it.name } }.toMap() }
    var dashCustom by remember { mutableStateOf(settings.dashboard.dashboardCustom) }
    var layoutPreview by remember { mutableStateOf(settings.dashboard.dashboardLayoutPreview) }
    var layoutHold by remember { mutableStateOf(settings.dashboard.dashboardLayoutHold) }
    var weather by remember { mutableStateOf(settings.look.showWeather) }
    var agendaCount by remember { mutableStateOf(settings.dashboard.calendarAgendaCount) }
    var cardButtonsSink by remember { mutableStateOf(settings.dashboard.mediaCardButtonsSink) }
    var wallpaper by remember { mutableStateOf(settings.look.wallpaper) }
    var mapInset by remember { mutableStateOf(settings.look.mapCardBottomInset) }
    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { saveWallpaper(ctx, uri) }
            if (ok) {
                // Through "none", so the car reloads the photo even if one was already set.
                settings.look.wallpaper = "none"; settings.look.wallpaper = LookPrefs.WALLPAPER_CUSTOM
                wallpaper = LookPrefs.WALLPAPER_CUSTOM
            } else {
                Toast.makeText(ctx, R.string.setup_wallpaper_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    Section(stringResource(R.string.setup_section_dashboard)) {
        Select(stringResource(R.string.setup_choice_wallpaper), listOf("none" to stringResource(R.string.setup_wallpaper_none)) + WALLPAPER_NAMES.map { it to it.replaceFirstChar(Char::uppercase) } +
            listOf(LookPrefs.WALLPAPER_CUSTOM to stringResource(R.string.setup_wallpaper_photo)), wallpaper) { choice ->
            if (choice == LookPrefs.WALLPAPER_CUSTOM) photoPicker.launch("image/*")
            else { wallpaper = choice; settings.look.wallpaper = choice }
        }
        Spacer(Modifier.height(8.dp))
        Toggle(stringResource(R.string.setup_toggle_weather_title), stringResource(R.string.setup_toggle_weather_subtitle), weather) {
            weather = it; settings.look.showWeather = it
        }
        // Automatic (the cards in order and the big map) or the layouts made in the layout editor;
        // the switch picks what the car shows, and the options for it.
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.dash_mode_title), listOf("auto" to stringResource(R.string.dash_mode_auto), "custom" to stringResource(R.string.dash_mode_custom)),
            if (dashCustom) "custom" else "auto") { dashCustom = it == "custom"; settings.dashboard.dashboardCustom = dashCustom }
        Text(stringResource(if (dashCustom) R.string.dash_mode_custom_hint else R.string.dash_mode_auto_hint),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        // How the car switches between saved layouts (see DashLayoutSwitch).
        Toggle(stringResource(R.string.dash_layout_preview_title), stringResource(R.string.dash_layout_preview_subtitle), layoutPreview) {
            layoutPreview = it; settings.dashboard.dashboardLayoutPreview = it
        }
        Toggle(stringResource(R.string.dash_layout_hold_title), stringResource(R.string.dash_layout_hold_subtitle), layoutHold) {
            layoutHold = it; settings.dashboard.dashboardLayoutHold = it
        }
        Spacer(Modifier.height(8.dp))
        if (dashCustom) {
            DashLayoutPhoneEditor(settings)
        } else {
            DashboardCardsEditor(cards, 48.dp, own = ownCards, mapBig = mapBig, takeTurns = takeTurns) { cards = it; settings.dashboard.dashboardCards = it.map(DashItem::id) }
            Spacer(Modifier.height(8.dp))
            Toggle(stringResource(R.string.dash_map_big_title), stringResource(R.string.dash_map_big_subtitle), mapBig) {
                mapBig = it; settings.dashboard.dashboardMapBig = it
            }
            Spacer(Modifier.height(8.dp))
            Toggle(stringResource(R.string.dash_take_turns_title), stringResource(R.string.dash_take_turns_subtitle), takeTurns) {
                takeTurns = it; settings.dashboard.dashboardTakeTurns = it
            }
            if (takeTurns) {
                Spacer(Modifier.height(8.dp))
                Select(stringResource(R.string.dash_rotate_title), rotateOptions(rotate), rotate.toString()) { rotate = it.toInt(); settings.dashboard.dashboardRotateSeconds = rotate }
            }
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.dash_settings_card_options_title), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().clickable(onClick = openFaces).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.faces_page_title), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.faces_page_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Choices(stringResource(R.string.setup_choice_map_inset), listOf("0" to stringResource(R.string.setup_map_inset_none), "24" to stringResource(R.string.setup_map_inset_small),
            "40" to stringResource(R.string.setup_map_inset_medium), "56" to stringResource(R.string.setup_map_inset_large)), mapInset.toString()) {
            mapInset = it.toInt(); settings.look.mapCardBottomInset = mapInset
        }
        Text(stringResource(R.string.setup_hint_map_inset),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_agenda_count), (1..5).map { it.toString() to it.toString() }, agendaCount.toString()) {
            agendaCount = it.toInt(); settings.dashboard.calendarAgendaCount = it.toInt()
        }
        Text(stringResource(R.string.setup_agenda_count_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Toggle(stringResource(R.string.dash_media_buttons_sink_title), stringResource(R.string.dash_media_buttons_sink_subtitle), cardButtonsSink) {
            cardButtonsSink = it; settings.dashboard.mediaCardButtonsSink = it
        }
    }
}

@Composable
private fun DrivingSection(settings: Settings) {
    var passenger by remember { mutableStateOf(settings.driving.ignoreDriving) }
    Section(stringResource(R.string.setup_section_driving)) {
        Toggle(stringResource(R.string.setup_toggle_passenger_title), stringResource(R.string.setup_toggle_passenger_subtitle), passenger) {
            passenger = it; settings.driving.ignoreDriving = it
        }
    }
}

@Composable
private fun PhoneScreenSection(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    var phoneScreen by remember { mutableStateOf(settings.apps.phoneScreen) }
    @Suppress("UNUSED_EXPRESSION") refresh
    val touch = Capability.ACCESSIBILITY_TOUCH.granted(ctx)
    Section(stringResource(R.string.phone_section_title)) {
        Toggle(stringResource(R.string.phone_toggle_enable_title), stringResource(R.string.phone_toggle_enable_subtitle), phoneScreen) {
            phoneScreen = it; settings.apps.phoneScreen = it
        }
        if (phoneScreen) {
            Check(stringResource(R.string.phone_check_touch_title), stringResource(R.string.phone_check_touch_subtitle), touch) {
                ctx.openFix(Capability.ACCESSIBILITY_TOUCH)
            }
            Text(stringResource(R.string.phone_hint_touch_capture),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Copies the chosen photo into AARE's files, at most 1920 pixels on its longest side, as the car's wallpaper. */
private fun saveWallpaper(context: android.content.Context, uri: Uri): Boolean {
    // Written to a temporary file and renamed over the current one only once complete, so a photo
    // that can't be read or written (a full disk) leaves the current wallpaper alone.
    val tmp = java.io.File(context.filesDir, LookPrefs.WALLPAPER_FILE + ".tmp")
    val ok = runCatching {
        val bmp = decodeWallpaper(context, uri, 1920)
        tmp.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        check(tmp.renameTo(java.io.File(context.filesDir, LookPrefs.WALLPAPER_FILE)))
    }.isSuccess
    if (!ok) tmp.delete()
    return ok
}

/**
 * Decodes [uri] upright (cameras store portrait photos sideways with an EXIF orientation tag) and
 * already scaled down towards [maxPx], so a 200 MP photo is never decoded at full size.
 */
internal fun decodeWallpaper(context: android.content.Context, uri: Uri, maxPx: Int): Bitmap {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // ImageDecoder applies the EXIF orientation itself.
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // compress() needs a software bitmap
            val (w, h) = info.size.width to info.size.height
            val scale = maxPx.toFloat() / maxOf(w, h)
            if (scale < 1f) decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
        }
    }
    // Android 8: a power-of-two sample size, then the exact scale and the EXIF rotation in one matrix.
    // Each pass opens its own stream: a content stream can be read only once.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
    val src = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: error("can't decode the photo")
    // Android 6 reads EXIF from files only: a photo taken sideways stays sideways there.
    val orientation = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) ExifInterface.ORIENTATION_NORMAL else runCatching {
        resolver.openInputStream(uri)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val scale = minOf(1f, maxPx.toFloat() / maxOf(src.width, src.height))
    val m = Matrix().apply {
        postScale(scale, scale)
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(-90f)
        }
    }
    val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    if (out !== src) src.recycle()
    return out
}
