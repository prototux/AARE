package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.car.QuirkChoice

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

    /**
     * The cars whose page says whether to connect to them again over USB once they ended the connection: "name\ton". By
     * the car's name, unlike the other choices on its page (KnownHeadUnits), so that a settings backup can have them.
     */
    private var reconnects: Set<String> by prefs.texts("reconnect_after_goodbye")

    fun reconnectAfterGoodbye(name: String): QuirkChoice =
        QuirkChoice.of(reconnects.firstOrNull { carOf(it) == name }?.substringAfterLast('\t'))

    fun setReconnectAfterGoodbye(name: String, choice: QuirkChoice) {
        val others = reconnects.filterTo(HashSet()) { carOf(it) != name }
        reconnects = if (choice == QuirkChoice.AUTOMATIC) others else others + "$name\t${choice.pref}"
    }

    /** The cars AARE knew before that was a choice: it always connected to them again, and still does. */
    private var knownBefore: Set<String> by prefs.texts("reconnect_known_cars")

    fun reconnectedBefore(name: String): Boolean = name in knownBefore

    /** Settles, once, which cars those are: whatever is met from now on is a new one. */
    fun settleReconnects() {
        if (!prefs.contains("reconnect_known_cars")) knownBefore = knownCars.keys
    }

    internal fun forgetReconnect(name: String) {
        setReconnectAfterGoodbye(name, QuirkChoice.AUTOMATIC)
        knownBefore = knownBefore - name
    }

    /** The head unit connected last, by its KnownHeadUnits key: the one a search or *Fix a problem* opens the page of. */
    var lastHeadUnit: String? by prefs.textOrNull("last_head_unit")

    companion object {
        /** The settings with an entry for each car: a restored file adds its cars to this phone's. */
        internal val BY_CAR = setOf("reconnect_after_goodbye", "reconnect_known_cars")

        private fun carOf(entry: String) = entry.substringBeforeLast('\t')

        /** The entries of [restored], and those in [here] of other cars. */
        internal fun merged(here: Set<String>, restored: Set<String>): Set<String> {
            val theirs = restored.mapTo(HashSet(), ::carOf)
            return here.filterTo(HashSet(restored)) { carOf(it) !in theirs }
        }
    }
}
