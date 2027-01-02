package net.prototux.aare.transport.wireless

/**
 * Reconnecting a wireless session whose link dropped: mid-drive (Wi-Fi interference, the phone
 * roaming off the car's network, a head unit that reset its Wi-Fi), or before the car screen was up
 * (some cars close their first session while they are still starting). Only one that ended without
 * a bye-bye from either side: Disconnect on the phone, the car's own bye-bye and the phone's stop
 * all say goodbye first. Turning the ignition off drops the link too, but it also takes the car's
 * Bluetooth down, which ends the reconnecting.
 *
 * Its own budget, apart from the initial connect's "car not ready yet" retries: [ATTEMPTS]
 * attempts, the n-th after n × [STEP_MS]. Fewer for a car that is [gone], more for one that is
 * still there ([delayWhileThere]).
 */
internal object WirelessReconnect {
    const val ATTEMPTS = 5
    const val STEP_MS = 3_000L
    /** After the budget, a car that is still there is dialled this often... */
    const val THERE_EVERY_MS = 20_000L
    /** ...until this long after the link dropped: one that isn't back by then needs the driver. */
    const val THERE_FOR_MS = 10 * 60_000L
    /** A session that ran this long had recovered: its drop starts a fresh budget. */
    const val BUDGET_RESET_MS = 60_000L

    /**
     * An ignition off takes the car's Bluetooth down within seconds of its Wi-Fi, before or after
     * the phone notices the dropped link: a Bluetooth disconnect this long before the drop, or any
     * time after it, ends the reconnecting. An adapter that hangs up its Bluetooth link right after
     * the bootstrap did so long before.
     */
    const val BLUETOOTH_DROP_WINDOW_MS = 20_000L

    /** Whether the car's Bluetooth disconnected (last at [disconnectedAtMs], null never) in a way that ends reconnecting a link dropped at [droppedAtMs]. */
    fun bluetoothWentDown(disconnectedAtMs: Long?, droppedAtMs: Long): Boolean =
        disconnectedAtMs != null && disconnectedAtMs >= droppedAtMs - BLUETOOTH_DROP_WINDOW_MS

    /**
     * Whether a session's end looks like a dropped link rather than someone ending it: it failed,
     * at any point, without the car's [goodbye] (one that comes before the car screen fails the
     * session too), and neither side [refused] the other's certificate (which needs the user, not
     * another try).
     */
    fun linkDropped(error: Throwable?, goodbye: Boolean, refused: Boolean): Boolean = error != null && !goodbye && !refused

    /**
     * Whether to (go on trying to) reconnect: the link dropped, the user didn't end it, wireless is
     * still on, the car is still bonded and its Bluetooth didn't disconnect.
     */
    fun shouldReconnect(
        linkDropped: Boolean,
        userEnded: Boolean,
        wirelessEnabled: Boolean,
        bonded: Boolean,
        bluetoothDisconnected: Boolean,
    ): Boolean = linkDropped && !userEnded && wirelessEnabled && bonded && !bluetoothDisconnected

    /** How long to wait before the [attempt]-th reconnect (1-based), or null when the budget is spent. */
    fun delayBefore(attempt: Int): Long? = if (attempt in 1..ATTEMPTS) STEP_MS * attempt else null

    /**
     * How long to wait before an attempt beyond the budget, or null to give up. [connected]: whether
     * the car's Bluetooth link is up, null when Android won't say. [mayPass]: the last attempt failed
     * in a way that a later one may not. Not after a session: a car that closes each one gets no more
     * than the budget.
     */
    fun delayWhileThere(connected: Boolean?, mayPass: Boolean, sinceDropMs: Long): Long? =
        if (connected == true && mayPass && sinceDropMs < THERE_FOR_MS) THERE_EVERY_MS else null

    /**
     * Whether the car is gone after an attempt: nothing took the Bluetooth connection ([unreachable]) and its
     * link is down. That the link is down isn't enough: some cars and adapters drop it during a session and
     * still take a dial. When a car that is gone comes back, its Bluetooth starts AARE anew. [overWifiToo]: this
     * car may be connected to without Bluetooth, so what that says doesn't count.
     */
    fun gone(unreachable: Boolean, connected: Boolean?, overWifiToo: Boolean): Boolean =
        unreachable && connected == false && !overWifiToo

    /**
     * Attempts already used when a session that lasted [sessionMs] drops: none if it had recovered,
     * which takes the car screen ([onCarScreen]). One that only took long to fail goes on counting.
     */
    fun usedAfter(sessionMs: Long, onCarScreen: Boolean, used: Int): Int = if (onCarScreen && sessionMs >= BUDGET_RESET_MS) 0 else used
}
