package net.prototux.aare.carplay.session

internal enum class Owner(val code: Int) { NOBODY(0), PHONE(1), CAR(2) }

/** What only one side can have at a time. */
internal enum class Resource(val code: Int) { SCREEN(1), SOUND(2) }

/** What an app of either side is doing. */
internal enum class Activity(val code: Int) { SPEECH(1), CALL(2), GUIDANCE(3) }

/**
 * Who has the screen and the main sound. The car asks for them or lends them back; the phone says how
 * it is after every change ([state], sent as "modesChanged"), and some cars take no picture before
 * they heard it once.
 *
 * The car always gets what it asks for: it may be the reversing camera. One thread.
 */
internal class Ownership {
    private class Share(var owner: Owner = Owner.PHONE) {
        /** What the car borrowed it for. It's returned when the last of them ended. */
        val loans = LinkedHashSet<String>()
        val now: Owner get() = if (loans.isEmpty()) owner else Owner.CAR
    }

    private val shares = Resource.entries.associateWith { Share() }
    private val activities = Activity.entries.associateWithTo(LinkedHashMap()) { Owner.NOBODY }
    private var speechMode = NO_SPEECH

    fun owner(of: Resource): Owner = shares.getValue(of).now
    /** The car has it for a moment only, and gives it back by itself. */
    fun borrowed(of: Resource): Boolean = shares.getValue(of).loans.isNotEmpty()
    fun owner(of: Activity): Owner = activities.getValue(of)

    /** The car's "changeModes". [state] is the answer. */
    fun carAsks(params: Dict) {
        for (r in params.dicts("resources")) {
            val share = shares[Resource.entries.firstOrNull { it.code == r.int("resourceID") }] ?: continue
            val loan = r.string("borrowID").orEmpty()
            when (r.int("transferType")) {
                TAKE -> share.owner = Owner.CAR
                GIVE_UP -> share.owner = Owner.PHONE
                BORROW -> share.loans += loan
                // Not every car ends it under the name it began with.
                RETURN -> if (!share.loans.remove(loan)) share.loans.lastOrNull()?.let(share.loans::remove)
            }
        }
        for (a in params.dicts("appStates")) {
            val activity = Activity.entries.firstOrNull { it.code == a.int("appStateID") } ?: continue
            val active = a.bool("state") ?: continue
            if (active) activities[activity] = Owner.CAR else if (activities[activity] == Owner.CAR) activities[activity] = Owner.NOBODY
            if (activity == Activity.SPEECH) speechMode = if (active) a.int("speechMode") ?: NO_SPEECH else NO_SPEECH
        }
    }

    /** One of the phone's apps started or stopped. Whether that is news for the car. */
    fun phoneDoes(activity: Activity, active: Boolean): Boolean {
        val before = activities[activity]
        if (active) activities[activity] = Owner.PHONE else if (before == Owner.PHONE) activities[activity] = Owner.NOBODY
        if (activity == Activity.SPEECH && activities[activity] != Owner.CAR) speechMode = if (active) LISTENING else NO_SPEECH
        return activities[activity] != before
    }

    /** The phone has [what] again although the car didn't say so: it asked for the phone's screen, or its touches arrive. */
    fun backToPhone(what: Resource) = shares.getValue(what).run { owner = Owner.PHONE; loans.clear() }

    /** The phone leaves both to the car, as the session ends. */
    fun allToCar() = shares.values.forEach { it.owner = Owner.CAR; it.loans.clear() }

    /** How it is now, as both "modesChanged" and the answer to the car say it. */
    fun state(): Map<String, Any> = mapOf(
        "appStates" to activities.map { (activity, owner) ->
            mapOf("appStateID" to activity.code, "entity" to owner.code, "speechMode" to if (activity == Activity.SPEECH) speechMode else NO_SPEECH)
        },
        "resources" to shares.map { (resource, share) ->
            mapOf("resourceID" to resource.code, "entity" to share.now.code, "permanentEntity" to share.owner.code)
        },
    )

    private companion object {
        const val TAKE = 1
        const val GIVE_UP = 2
        const val BORROW = 3
        const val RETURN = 4
        const val NO_SPEECH = -1
        /** The phone's assistant hears the driver. What it says itself is only sound to the car. */
        const val LISTENING = 2
    }
}
