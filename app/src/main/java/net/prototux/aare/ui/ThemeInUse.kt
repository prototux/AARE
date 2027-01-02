package net.prototux.aare.ui

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.style
import net.prototux.aare.ui.car.styleIn
import net.prototux.aare.ui.theme.CarThemeSpec
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.OwnTheme
import net.prototux.aare.ui.theme.ThemeException
import net.prototux.aare.ui.theme.ThemeFile
import net.prototux.aare.ui.theme.ThemeStore

/** The theme in use as a file: [own], or a built-in one without a change. */
internal class ThemeInUse(val style: CarStyle, val own: OwnTheme?) {
    val file: ThemeFile = own?.file ?: ThemeFile("", base = style.themeId, home = style.layout)
    val base: CarThemeSpec = CarThemes.byId(file.base)
    /** As it is drawn, but for the phone's own colours. */
    val spec: CarThemeSpec get() = own?.spec ?: base
}

/** The theme in use, in the car called [car] if that has one of its own. Follows what is chosen anywhere else. */
@Composable
internal fun rememberThemeInUse(settings: Settings, car: String? = null): ThemeInUse {
    val own by ThemeStore.own.collectAsState()
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(settings) {
        // No key: everything was cleared.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == null || key.startsWith("style_") || key == "car_themes") changes++ }
        settings.registerListener(listener)
        onDispose { settings.unregisterListener(listener) }
    }
    return remember(own, changes, car) {
        val style = if (car == null) settings.look.style else settings.look.styleIn(car)
        ThemeInUse(style, ThemeStore.find(style.themeId))
    }
}

/** Changes the theme in use ([ThemeStore.edit]), on the phone's pages and in the car's settings. Says when that made a copy, with Undo. */
internal class ThemeEdits(private val context: Context, private val scope: CoroutineScope, private val undo: UndoOffer?, private val car: String?) {
    fun change(edited: (file: ThemeFile, start: ThemeFile) -> ThemeFile) {
        scope.launch {
            tryOrSay(context) { ThemeStore.edit(context, car, edited) }?.let { offerUndo(context, scope, undo, R.string.theme_copied, it) }
        }
    }

    fun accent(id: String) = change { file, start -> file.inAccent(id, start) }
}

@Composable
internal fun rememberThemeEdits(car: String? = null): ThemeEdits {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undo = LocalUndoOffer.current
    return remember(context, scope, undo, car) { ThemeEdits(context, scope, undo, car) }
}

/** [text] has the name of the theme that came into use. */
internal fun offerUndo(context: Context, scope: CoroutineScope, undo: UndoOffer?, text: Int, added: ThemeStore.Added) {
    undo?.show(context.getString(text, added.theme.file.name)) { scope.launch { ThemeStore.takeBack(context, added) } }
}

/** [block], or null with a short message when there are too many themes, or no room on the phone. */
internal suspend fun <T> tryOrSay(context: Context, block: suspend () -> T): T? = try {
    block()
} catch (e: ThemeException) {
    say(context, e.message.orEmpty())
} catch (e: IOException) {
    say(context, context.getString(R.string.theme_share_failed))
} catch (e: IllegalStateException) {
    // ThemeFolder can't put the file in its place.
    say(context, context.getString(R.string.theme_share_failed))
}

private fun say(context: Context, why: String): Nothing? {
    DiagLog.add("theme: $why")
    Toast.makeText(context, context.getString(R.string.theme_not_done, why), Toast.LENGTH_LONG).show()
    return null
}
