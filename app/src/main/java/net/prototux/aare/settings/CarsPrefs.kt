package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit

/** The cars AARE has met. */
class CarsPrefs internal constructor(private val prefs: SharedPreferences) {
    /** Cars AARE connected to: name to the last connection time (ms). */
    val knownCars: Map<String, Long>
        get() = prefs.getStringSet("known_cars", emptySet()).orEmpty().mapNotNull { e ->
            val i = e.lastIndexOf('\t')
            if (i <= 0) null else e.substring(0, i) to (e.substring(i + 1).toLongOrNull() ?: 0L)
        }.toMap()

    fun rememberCar(name: String) {
        if (name.isBlank()) return
        val cars = knownCars + (name to System.currentTimeMillis())
        prefs.edit { putStringSet("known_cars", cars.map { (n, t) -> "$n\t$t" }.toSet()) }
    }

    /** The head unit connected last, by its KnownHeadUnits key: the one a search or *Fix a problem* opens the page of. */
    var lastHeadUnit: String? by prefs.textOrNull("last_head_unit")
}
