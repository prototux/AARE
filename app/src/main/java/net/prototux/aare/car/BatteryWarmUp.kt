package net.prototux.aare.car

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.prototux.aare.DiagLog

/**
 * "Warm up the battery": an electric car warms its battery by itself on the way to a fast charger,
 * which it learns from the phone's navigation (Google Maps names a charging stop with its power).
 * There is no message that asks for the warming itself, so this says what Google Maps says for a
 * route to a fast charger (docs/decisions.md), one a quarter of an hour away, every second as it
 * does, for as long as the user wants the battery warm.
 *
 * What the car makes of it is the car's own decision, and it doesn't say: the connection log gets
 * the battery's temperature and charge, for the cars that give them, closely at first (a car that
 * takes it starts within seconds) and then every few minutes.
 *
 * One per car session, on the main thread; [current] is the running one's, for the screens.
 */
class BatteryWarmUp(
    private val scope: CoroutineScope,
    /** Names the charger to the car (true, again and again) or takes it back (false). */
    private val announce: (Boolean) -> Unit,
    private val car: () -> CarData.State = { CarData.state.value },
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val log: (String) -> Unit = DiagLog::add,
    private val repeatMs: Long = REPEAT_MS,
) {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on
    private var job: Job? = null

    fun set(on: Boolean) = if (on) start() else stop("by the user")

    private fun start() {
        if (_on.value) return
        tooLow()?.let { log("battery warm-up: not started, $it"); return }
        _on.value = true
        log("battery warm-up: naming a fast charger to the car, ${reading()}")
        job = scope.launch {
            val started = clock()
            var next = started + FIRST_LOG_MS
            while (isActive) {
                announce(true)
                delay(repeatMs)
                val now = clock()
                val why = tooLow() ?: "on for ${LONGEST_MS / 60_000} min".takeIf { now - started >= LONGEST_MS }
                if (why != null) { stop(why); break }
                if (now >= next) {
                    next = now + if (now - started < CLOSELY_MS) FIRST_LOG_MS else LOG_MS
                    val seconds = (now - started) / 1000
                    log("battery warm-up: on for ${if (seconds < 120) "$seconds s" else "${seconds / 60} min"}, ${reading()}")
                }
            }
        }
    }

    fun stop(why: String) {
        if (!_on.value) return
        _on.value = false
        job?.cancel()
        job = null
        announce(false)
        log("battery warm-up: over ($why), ${reading()}")
    }

    private fun percent(): Float? = car().run { energyModel?.value?.batteryPercent ?: fuel?.value?.levelPercent?.toFloat() }

    private fun tooLow(): String? = percent()?.takeIf { it < LOWEST_PERCENT }?.let { "battery at ${it.toInt()}%" }

    private fun reading(): String {
        val model = car().energyModel?.value ?: return "battery at ${percent()?.toInt() ?: "?"}%"
        return model.summary()
    }

    companion object {
        /** The running session's, when its car can be told: null otherwise. */
        val current = MutableStateFlow<BatteryWarmUp?>(null)

        /** The warming takes a few kW from the battery: not when it's nearly empty, and not forgotten for hours. */
        const val LOWEST_PERCENT = 15
        const val LONGEST_MS = 45 * 60_000L
        const val REPEAT_MS = 1_000L
        const val CLOSELY_MS = 2 * 60_000L
        const val FIRST_LOG_MS = 20_000L
        const val LOG_MS = 2 * 60_000L
    }
}
