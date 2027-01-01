package net.prototux.aare.car

/**
 * When to ask the car for the music's sound again once the phone's call ended: at once, or after
 * [VehicleOverride.askAfterCallDelayMs] for a car that hands it back by itself a few seconds later
 * (asked at once, a Mazda answers LOSS and then never does). The car handing the sound back, the
 * car taking it, a new call or the session ending cancels an ask still waiting.
 */
internal class AfterCallAsk(
    private val schedule: (Runnable, Long) -> Unit,
    private val unschedule: (Runnable) -> Unit,
    private val ask: () -> Unit,
) {
    private val task = Runnable { ask() }

    fun callEnded(delayMs: Int) {
        unschedule(task)
        if (delayMs <= 0) ask() else schedule(task, delayMs.toLong())
    }

    fun cancel() = unschedule(task)
}
