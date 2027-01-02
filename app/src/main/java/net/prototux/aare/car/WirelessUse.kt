package net.prototux.aare.car

/**
 * When AARE connects to a car wirelessly: the one choice a car's page has for it. Stored as the car's `wireless` quirk
 * and, next to it, whether it waits for the user (KnownHeadUnits.wirelessUse), so that a choice made before there was
 * [WHEN_ASKED] still counts. A cable isn't covered: which car it is, AARE only learns once it is connected.
 */
enum class WirelessUse(internal val quirk: QuirkChoice, internal val waits: Boolean) {
    /** As soon as the car is near, unless it is known not to work wirelessly (vehicles.json `wireless: false`). */
    BY_ITSELF(QuirkChoice.AUTOMATIC, waits = false),
    /** The same, even for a car known not to. */
    BY_ITSELF_ANYWAY(QuirkChoice.ON, waits = false),
    /** Only on the user's tap, which counts for a car known not to work as well, and until the end of that drive. */
    WHEN_ASKED(QuirkChoice.ON, waits = true),
    NEVER(QuirkChoice.OFF, waits = false);

    /**
     * [asked]: the user tapped Connect for this car. [sameDrive]: its screen was up and the link dropped. Else AARE
     * noticed it nearby.
     */
    fun allows(asked: Boolean, sameDrive: Boolean = false): Boolean = when (this) {
        NEVER -> false
        WHEN_ASKED -> asked || sameDrive
        BY_ITSELF, BY_ITSELF_ANYWAY -> true
    }

    companion object {
        fun of(quirk: QuirkChoice, waits: Boolean): WirelessUse = when {
            quirk == QuirkChoice.OFF -> NEVER
            waits -> WHEN_ASKED
            quirk == QuirkChoice.ON -> BY_ITSELF_ANYWAY
            else -> BY_ITSELF
        }

        /** What a car's page offers: trying anyway only makes sense for a car [knownNotToWork], or where it is already chosen ([now]). */
        fun offered(now: WirelessUse, knownNotToWork: Boolean): List<WirelessUse> =
            entries.filter { it != BY_ITSELF_ANYWAY || knownNotToWork || it == now }
    }
}
