package net.prototux.aare.ui.theme

import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.CarStyles
import net.prototux.aare.ui.car.store

/**
 * The first minute of an own theme, on the phone's pictures and then in the car: if AARE stops in it, the theme that was
 * there before comes back. Otherwise it would stop again at every start, and in the car nobody could do anything about it.
 */
internal class ThemeTrial(private val look: LookPrefs) {
    /** [next] is about to replace the theme in use: that one is what to go back to, if it has shown that it works. */
    fun choosing(next: String) {
        val now = look.carThemeId
        if (now == next) return
        if (!isOwn(now) || key(now, inCar = true) in look.themesTried) look.themeBefore = now
        look.themeTrying = null
    }

    /** [id] is on a screen. True when its first minute starts now: [lasted] has to be told when it is over. */
    fun shown(id: String, inCar: Boolean, now: Long): Boolean {
        if (!isOwn(id)) return false
        val key = key(id, inCar)
        val tried = look.themesTried
        if (key in tried || key(id, inCar = true) in tried || look.themeTrying?.substringBeforeLast(SINCE) == key) return false
        look.themeTrying = "$key$SINCE$now"
        return true
    }

    fun lasted(id: String, inCar: Boolean) {
        val key = key(id, inCar)
        if (look.themeTrying?.substringBeforeLast(SINCE) != key) return
        look.themesTried += key
        look.themeTrying = null
    }

    /**
     * AARE starts. Goes back if the last start ended in a theme's first minute with a crash, or if [failed] says that it
     * was a failure (told when the minute had begun, and whether it was in the car).
     */
    fun started(failed: (since: Long, inCar: Boolean) -> Boolean) {
        val trying = look.themeTrying ?: return
        look.themeTrying = null
        val crashed = trying.endsWith(CRASHED)
        val since = trying.removeSuffix(CRASHED).substringAfterLast(SINCE).toLongOrNull() ?: return
        val id = trying.substringBefore(PLACE)
        if (crashed || failed(since, trying.startsWith(key(id, inCar = true)))) goBack(id, ThemeNotice.Stopped(CarThemes.find(id)?.name.orEmpty()))
    }

    /** AARE crashes now. */
    fun crashed() { look.themeTrying?.let { if (!it.endsWith(CRASHED)) look.themeTrying = it + CRASHED } }

    /** Stops using [id], in every car, and says why. */
    fun goBack(id: String, why: ThemeNotice) {
        val cars = look.carThemes.filterValues { it != id }
        val used = cars.size != look.carThemes.size || look.carThemeId == id
        look.carThemes = cars
        if (look.carThemeId == id) look.store(CarStyles.of(look.themeBefore?.takeIf { it != id && CarThemes.knows(it) } ?: AareTheme.id))
        if (used) look.themeNotice = why.stored
    }

    /** [id] is gone, or isn't what it was: it has to show again that it works. */
    fun forget(id: String) {
        look.themesTried = look.themesTried.filterNotTo(HashSet()) { it.substringBefore(PLACE) == id }
    }

    private fun isOwn(id: String) = id.startsWith(ThemeFolder.PREFIX)

    companion object {
        const val FIRST_MS = 60_000L

        /** What [LookPrefs.themesTried] has for a theme that had its first minute there. */
        fun key(id: String, inCar: Boolean) = id + PLACE + if (inCar) "car" else "phone"
        private const val PLACE = '@'
        private const val SINCE = '/'
        private const val CRASHED = "!"
    }
}

/** Something the phone says once about the theme in use, until it is read. */
internal sealed interface ThemeNotice {
    val stored: String

    /** What the user had changed is now the theme [name]. */
    data class Kept(val name: String) : ThemeNotice { override val stored get() = "kept\n$name" }

    /** AARE stopped while [name] was new: another theme is in use again. No name: its file is broken too. */
    data class Stopped(val name: String) : ThemeNotice { override val stored get() = "stopped\n$name" }

    /** The file of [name] can't be read any more, because of [reason]. */
    data class Unreadable(val name: String, val reason: String) : ThemeNotice { override val stored get() = "unreadable\n$name\n$reason" }

    companion object {
        fun of(stored: String?): ThemeNotice? {
            val parts = stored?.split('\n', limit = 3) ?: return null
            val name = parts.getOrNull(1) ?: return null
            return when (parts[0]) {
                "kept" -> Kept(name)
                "stopped" -> Stopped(name)
                "unreadable" -> Unreadable(name, parts.getOrNull(2).orEmpty())
                else -> null
            }
        }
    }
}
