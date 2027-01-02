package net.prototux.aare.service

import net.prototux.aare.aap.wireless.WppStartReason

/** Which of the car's requests to start, sent over the setup link of a session, are taken (#537). The rules only; [CarConnectButton] runs them. */
internal object CarStart {
    /** A session younger than this is still coming up: the car's request is an echo of the setup. */
    const val SETTLED_MS = 10_000L
    /** So soon after a Disconnect on the phone, a request is the car's reaction to it, whatever reason it gives. */
    const val REACTION_MS = 5_000L
    /** At most one request is taken in this time: a car that asks again and again must not restart the session each time. */
    const val BETWEEN_MS = 30_000L

    /** Why a request during a session isn't taken; null: it is, whatever its reason. */
    fun refusedInSession(ageMs: Long, pictureShown: Boolean, sinceTakenMs: Long?): String? = when {
        pictureShown -> "the car shows AARE"
        ageMs < SETTLED_MS -> "the session only just started"
        else -> tooSoon(sinceTakenMs)
    }

    /** The same after a Disconnect on the phone, [sinceMs] ago: only the person may undo that. [reason]: a [WppStartReason], null for none. */
    fun refusedAfterDisconnect(reason: Int?, sinceMs: Long, sinceTakenMs: Long?): String? = when {
        reason != WppStartReason.USER_REQUEST -> "the car asks by itself, and AARE was disconnected on the phone"
        sinceMs < REACTION_MS -> "AARE was only just disconnected on the phone"
        else -> tooSoon(sinceTakenMs)
    }

    private fun tooSoon(sinceTakenMs: Long?): String? =
        if (sinceTakenMs != null && sinceTakenMs < BETWEEN_MS) "one was taken ${sinceTakenMs / 1000} s ago" else null
}
