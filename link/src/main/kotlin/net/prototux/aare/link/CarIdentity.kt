package net.prototux.aare.link

/**
 * Who a head unit says it is, and the version of its protocol it asked for. Empty strings for what
 * it doesn't report; [protocol] is null when unknown.
 */
data class HeadUnitIdentity(
    val make: String,
    val model: String,
    /** The connection log's `head unit:` string: make, model, head unit make and model. */
    val name: String,
    val year: String = "",
    val headUnitMake: String = "",
    val headUnitModel: String = "",
    val headUnitBuild: String = "",
    val protocol: Pair<Int, Int>? = null,
)

/** What a car says about itself before it opens anything. */
class CarIntroduction(
    val identity: HeadUnitIdentity,
    val about: CarAbout,
    /** The name it goes by, blank when it gives none. */
    val displayName: String,
    /** The Bluetooth address it announces, as it wrote it; null without one. */
    val bluetoothAddress: String?,
    val rightHandDrive: Boolean,
)

/** A car whose certificate the user hasn't trusted: [fingerprint] is its SHA-256, [peerKey] where it was met. */
class UntrustedCar(
    val peerKey: String,
    val fingerprint: String,
    /** The user trusts other certificates for [peerKey], and this is not one of them. */
    val changed: Boolean,
    /** Who signed the certificate, for the log. */
    val issuer: String,
)

/** The car turned down who the phone says it is. */
class PhoneRefused(
    /** The car said so. Otherwise it only hung up at that moment, which a pulled cable looks like too. */
    val explicit: Boolean,
    /** The car takes the phone's certificate for one that isn't valid yet: usually its clock is behind. */
    val notYetValid: Boolean = false,
    /** ...or for one that no longer is: it has expired, or the car's clock is ahead. */
    val expired: Boolean = false,
    private val words: String,
) {
    /** For the connection log, after "head unit". */
    override fun toString() = words
}
