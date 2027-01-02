package net.prototux.aare.car

/**
 * A car that puts the phone's pairing request off ("delayed") wants to be asked again later: every [AGAIN_MS], for as
 * long as it keeps putting it off. The session gives the clock ([post], [drop]) and what to [ask]. One thread (main).
 */
internal class DelayedPairing(private val post: (Runnable, Long) -> Unit, private val drop: (Runnable) -> Unit, ask: () -> Unit) {
    private val again = Runnable { ask() }

    fun onDelayed() {
        drop(again)
        post(again, AGAIN_MS)
    }

    /** The car gave its answer, or the session ends. */
    fun stop() = drop(again)

    companion object {
        const val AGAIN_MS = 120_000L
    }
}
