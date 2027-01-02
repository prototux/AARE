package net.prototux.aare.ui.theme

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.CarStyles
import net.prototux.aare.ui.car.store
import net.prototux.aare.ui.car.style
import org.json.JSONObject

/**
 * People's own themes, in the app's private files ([ThemeFolder]): copies made by changing a theme, and theme files
 * opened on the phone. All are in memory once [start] has read them, so that the car's screen can ask at any time.
 */
internal object ThemeStore {
    const val MAX_THEMES = 50
    /** The longer side of a background picture as it is kept: no car's screen has more. */
    private const val PICTURE_PX = 1920
    /** What the pictures may take in a settings file, as text. */
    private const val BACKUP_PICTURES = 6 * 1024 * 1024

    private val _own = MutableStateFlow<List<OwnTheme>>(emptyList())
    /** Oldest first. */
    val own: StateFlow<List<OwnTheme>> = _own
    private val _broken = MutableStateFlow<List<BrokenTheme>>(emptyList())
    /** Those whose file can't be read any more. */
    val broken: StateFlow<List<BrokenTheme>> = _broken
    @Volatile private var loaded = false

    fun find(id: String?): OwnTheme? = _own.value.firstOrNull { it.id == id }

    /** The names a new theme can't have. */
    fun names(): List<String> = _own.value.map { it.file.name }

    /**
     * AARE starts, before anything is drawn: reads the themes, goes back to the last one that worked if it has to
     * ([ThemeTrial]), and makes a theme of what was mixed from a theme, a layout and an accent before they were one choice.
     */
    fun start(context: Context) {
        load(context)
        val look = Settings(context).look
        val trial = ThemeTrial(look)
        trial.started { since -> failedSince(context, since) }
        for (b in _broken.value) trial.goBack(b.id, ThemeNotice.Unreadable(b.name, b.reason))
        keepMix(context, look)
    }

    /** Reads the themes, the first time. A small file each: their pictures are only read to be drawn. */
    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        val content = folder(context).read()
        for (b in content.broken) DiagLog.add("theme ${b.id} can't be read: ${b.reason}")
        _broken.value = content.broken
        _own.value = content.themes
        loaded = true
    }

    /** What the settings had as three choices is one theme from here on. Nothing looks different. */
    private fun keepMix(context: Context, look: LookPrefs) {
        if (find(look.carThemeId) == null) {
            val (theme, layout) = look.style
            val name = freeName(context.getString(R.string.theme_my_look), names())
            keptLook(name, theme, layout, look.carAccent)?.let { file ->
                // Without room on the phone it stays a mix, which still works.
                val kept = runCatching { add(context, file) }.onFailure { DiagLog.add("the look isn't kept as a theme: ${it.javaClass.simpleName}") }.getOrNull() ?: return
                // It was on the car's screen all along.
                look.themesTried += ThemeTrial.key(kept.id, inCar = true)
                look.store(kept.style)
                look.themeNotice = ThemeNotice.Kept(file.name).stored
            }
        }
        if (look.carAccent != CarAccents.THEME) look.carAccent = CarAccents.THEME
    }

    /** Adds [file] under an id of its own. Throws when there are too many, or no room on the phone. */
    @Synchronized
    fun add(context: Context, file: ThemeFile, pictures: ThemePictures = ThemePictures(), id: String = ThemeFolder.newId()): OwnTheme {
        load(context)
        if (find(id) == null && _own.value.size >= MAX_THEMES) throw ThemeException("there are already $MAX_THEMES themes")
        val theme = OwnTheme(id, file, hasPicture = !pictures.none)
        folder(context).run { writePictures(id, pictures); write(theme) }
        _own.value = (_own.value.filterNot { it.id == id } + theme).sortedBy { it.id }
        _broken.value = _broken.value.filterNot { it.id == id }
        return theme
    }

    /** Adds the theme in [read], [ReadTheme.checked] before, with pictures no larger than a car's screen. Reads and writes files. */
    suspend fun open(context: Context, read: ReadTheme): OwnTheme = withContext(Dispatchers.IO) {
        add(context, read.file.copy(name = freeName(read.file.name, names())), read.pictures.fitted())
    }

    /** [id] is [file] now: on the screens at once, in its file soon after. */
    suspend fun change(context: Context, id: String, file: ThemeFile) {
        val old = find(id) ?: return
        val theme = OwnTheme(id, file, old.hasPicture)
        _own.value = _own.value.map { if (it.id == id) theme else it }
        Settings(context).look.run { if (carThemeId == id || id in carThemes.values) themeEdits++ }
        withContext(Dispatchers.IO) { writeNow(context, id) }
    }

    /** Whatever [id] is by now: of two quick changes the later one stays. */
    @Synchronized
    private fun writeNow(context: Context, id: String) {
        find(id)?.let { theme -> runCatching { folder(context).write(theme) }.onFailure { DiagLog.add("theme not saved: ${it.javaClass.simpleName}") } }
    }

    /** A theme that was deleted, with what it takes to bring it back. */
    class Deleted(val theme: OwnTheme, val pictures: ThemePictures, val inUse: Boolean, val cars: Set<String>)

    /** Deletes [id]. Where it was in use, the theme it was made from is, or the one of every car. */
    suspend fun delete(context: Context, id: String): Deleted? {
        val look = Settings(context).look
        val theme = find(id) ?: return null
        val cars = look.carThemes.filterValues { it == id }.keys
        val inUse = look.carThemeId == id
        if (inUse) look.style = CarStyles.of(theme.file.base)
        if (cars.isNotEmpty()) look.carThemes -= cars
        ThemeTrial(look).forget(id)
        return withContext(Dispatchers.IO) { Deleted(theme, remove(context, id), inUse, cars) }
    }

    /** Deletes the file of a theme that can't be read. */
    suspend fun deleteBroken(context: Context, id: String) { withContext(Dispatchers.IO) { remove(context, id) } }

    @Synchronized
    private fun remove(context: Context, id: String): ThemePictures {
        val pictures = folder(context).pictures(id)
        folder(context).delete(id)
        _own.value = _own.value.filterNot { it.id == id }
        _broken.value = _broken.value.filterNot { it.id == id }
        return pictures
    }

    suspend fun undelete(context: Context, was: Deleted) {
        withContext(Dispatchers.IO) { add(context, was.theme.file, was.pictures, was.theme.id) }
        val look = Settings(context).look
        if (was.inUse) look.style = was.theme.style
        if (was.cars.isNotEmpty()) look.carThemes += was.cars.associateWith { was.theme.id }
    }

    /** [id] as a file to share, with its pictures. Reads files. */
    fun toFile(context: Context, id: String): String? = find(id)?.file?.toJson(folder(context).pictures(id))?.toString(2)

    /** The picture of theme [id] for behind the dashboard, if it brings one. */
    fun picture(context: Context, id: String, night: Boolean): File? =
        if (find(id)?.hasPicture != true) null else folder(context).picture(id, night).takeIf { it.exists() }

    // ------------------------------------------------------------ the settings file

    /** Every own theme for [net.prototux.aare.SettingsBackup.export], by its id. Reads files. */
    fun forBackup(context: Context): Map<String, JSONObject> {
        var room = BACKUP_PICTURES
        return _own.value.associate { theme ->
            val pictures = if (theme.hasPicture) folder(context).pictures(theme.id) else ThemePictures()
            val size = listOfNotNull(pictures.night, pictures.day).sumOf { it.size } / 3 * 4
            theme.id to if (size > room) theme.file.toJson() else theme.file.toJson(pictures).also { room -= size }
        }
    }

    /** Puts back the themes of a settings file, then its settings with [restoreSettings], an older file's as [start] does. */
    suspend fun restore(context: Context, themes: Map<String, ReadTheme>, restoreSettings: () -> Unit) {
        withContext(Dispatchers.IO) {
            for ((id, read) in themes) runCatching { add(context, read.file, read.pictures.fitted(), id) }
                .onFailure { DiagLog.add("theme of the settings file not added: ${it.javaClass.simpleName}") }
        }
        val look = Settings(context).look
        ThemeTrial(look).let { trial -> for (id in themes.keys) trial.forget(id) }
        val before = look.carThemeId
        restoreSettings()
        if (look.carThemeId != before && CarThemes.builtIn(before) != null) look.themeBefore = before
        withContext(Dispatchers.IO) { keepMix(context, look) }
    }

    // ------------------------------------------------------------ the first minute

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** The theme in use is on a screen: the car's, or only on a picture of it. */
    fun shown(settings: Settings, id: String, inCar: Boolean) {
        val trial = ThemeTrial(settings.look)
        if (trial.shown(id, inCar, System.currentTimeMillis())) main.postDelayed({ trial.lasted(id, inCar) }, ThemeTrial.FIRST_MS)
    }

    /**
     * Whether AARE's last end, after [since], was its own fault. Before Android 11 nobody knows, and any end counts:
     * going back once too often is better than never.
     */
    private fun failedSince(context: Context, since: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        val ends = runCatching { context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 5) }.getOrNull() ?: return true
        return ends.any { it.timestamp >= since && it.reason in FAILURES }
    }

    private val FAILURES by lazy {
        setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE)
    }

    // ------------------------------------------------------------ files

    private fun folder(context: Context) = ThemeFolder(File(context.filesDir, "themes"))

    private fun ThemePictures.fitted() = ThemePictures(night?.let { inKeptSize(it) }, day?.let { inKeptSize(it) })

    /** [picture] at the size it is kept in. Its size was checked when it was read ([pictureSize]). */
    private fun inKeptSize(picture: ByteArray): ByteArray {
        val (width, height) = pictureSize(picture) ?: throw ThemeException("a picture can't be read")
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= PICTURE_PX) sample *= 2
        val read = BitmapFactory.decodeByteArray(picture, 0, picture.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw ThemeException("a picture can't be read")
        val scale = PICTURE_PX.toFloat() / maxOf(read.width, read.height)
        val small = if (scale >= 1f) read
            else Bitmap.createScaledBitmap(read, (read.width * scale).toInt().coerceAtLeast(1), (read.height * scale).toInt().coerceAtLeast(1), true)
        return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
}
