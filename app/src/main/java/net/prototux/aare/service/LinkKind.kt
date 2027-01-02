package net.prototux.aare.service

/**
 * What a session's link to the head unit is. One value instead of the booleans the service used to
 * pass around, whose names didn't say that the head unit server counted as "wireless" for some
 * questions and not for others.
 */
internal enum class LinkKind {
    USB,
    /** Bluetooth, then Wi-Fi, to a head unit the user bonded. */
    WIRELESS,
    /** A head unit that connected to the head unit server (adb, localhost or the LAN). */
    HEAD_UNIT_SERVER;

    /**
     * Anything but USB, the head unit server included: what [net.prototux.aare.car.CarSession] is
     * told as "wireless", and what keeps a session out of [replacesSession]. Not the same question
     * as `== WIRELESS`, hence the name.
     */
    val notUsb: Boolean get() = this != USB

    /** Only where the user bonded the head unit over Bluetooth: the others need a Trust tap for each new certificate. */
    val trustOnFirstUse: Boolean get() = this == WIRELESS

    /** Turning wireless off ends the session: USB and head unit server sessions stay. */
    val endedByWirelessOff: Boolean get() = this == WIRELESS

    /**
     * Whether the head unit's Bluetooth link is watched during the session. Asked of every link
     * that isn't USB: the head unit server's peer key ("tcp") is no address, which is what keeps
     * it out. [isAddress] is only asked for those links.
     */
    fun watchesBluetooth(peerKey: String, isAddress: (String) -> Boolean): Boolean = notUsb && isAddress(peerKey)
}

/**
 * The session that runs, or the last one that ran: it stays after the session ended, for what is
 * decided then (the reconnects, the next certificate).
 */
internal data class SessionInfo(
    val kind: LinkKind,
    /** Identifies the head unit among the trusted certificates: Bluetooth address, USB accessory, or "tcp". */
    val peerKey: String,
    /** When the session started (elapsedRealtime). */
    val startedAt: Long,
    /** The certificate offered to the head unit. */
    val certificateName: String,
    /**
     * It came in over the head unit server's LAN listener, which turns off after it; cleared once
     * that is settled. Only the head unit server's accept sets it: the type doesn't stop another
     * kind from carrying it, and nothing checks.
     */
    val lanOneShot: Boolean = false,
    /** Over USB, on an accessory that may be what Android still lists of a lost link ([net.prototux.aare.transport.UsbComeback]). */
    val maybeGone: Boolean = false,
) {
    /** What follows the LAN session is decided: the same session, without the flag. */
    fun settled(): SessionInfo = copy(lanOneShot = false)

    /**
     * Whether a wireless link may take its place: only while nothing shows that there is a head unit on the cable, or one
     * that [onlyChecked] the phone so far. That one may never start over the cable, and start wirelessly instead.
     */
    fun givesWay(reachedHeadUnit: Boolean, onlyChecked: Boolean = false): Boolean = onlyChecked || maybeGone && !reachedHeadUnit
}

/** [replacesSession] for two links: only USB replaces, and only USB is replaced. */
internal fun replacesSession(new: LinkKind, old: LinkKind?, oldReachedHeadUnit: Boolean, oldAgeMs: Long): Boolean =
    replacesSession(new.notUsb, old?.notUsb == true, oldReachedHeadUnit, oldAgeMs)

/**
 * Whether a downloaded certificate is tried at once by connecting again, when the last session was
 * a [last] link: only a wireless one, which can be dialled again over the still-bonded Bluetooth
 * link, and only while wireless is on. After a head unit server session the wireless address at
 * hand is an older session's, and USB waits for the user to plug in again.
 */
internal fun reconnectsAfterCertificateDownload(last: LinkKind?, wirelessOn: Boolean): Boolean =
    last == LinkKind.WIRELESS && wirelessOn

/**
 * Whether a new link takes over from the current session instead of being refused. After a USB
 * drop the retry may still hold the link the car already gave up; the head unit attaches again a
 * few seconds later, and refusing that live link would leave the car stuck until it times out. So
 * a new USB link replaces a USB session the head unit never answered (no version response). Not one
 * opened just now ([oldAgeMs]): the same head unit is announced twice when it comes back (its
 * re-attach, and the wait for it), and the second must not tear down the first's handshake.
 *
 * The service asks through the [LinkKind] overload; this one stays as the rule itself, and as what
 * the table in SessionReplaceTest compares the kinds with.
 */
internal fun replacesSession(newWireless: Boolean, oldWireless: Boolean, oldReachedHeadUnit: Boolean, oldAgeMs: Long): Boolean =
    !newWireless && !oldWireless && !oldReachedHeadUnit && oldAgeMs >= REPLACE_AFTER_MS

/** How long a USB session must have been waiting for the head unit before a new link may replace it. */
internal const val REPLACE_AFTER_MS = 2_000L
