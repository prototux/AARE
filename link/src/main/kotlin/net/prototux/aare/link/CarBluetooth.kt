package net.prototux.aare.link

/** The car's Bluetooth, as far as the connection deals with it: pairing the two. */
interface CarBluetooth {
    /** As the car wrote it. */
    val carAddress: String
    /**
     * Tells the car again which phone this is, so that it connects to it. False when it can't be told:
     * not open yet, or the phone's address isn't known.
     */
    fun announceAgain(): Boolean
    /** Whether the digits the car sent [match] the phone's: once for each time it sent some. False when the car can't be told. */
    fun answerDigits(match: Boolean): Boolean
}

/** Called on the connection's own thread. */
interface CarBluetoothListener {
    fun onPairingAnswer(alreadyPaired: Boolean, ok: Boolean)
    /** The car can't pair now: to be told again later ([CarBluetooth.announceAgain]). */
    fun onPairingDelayed()
    /** The passkey or PIN the car shows for the pairing in progress. */
    fun onDigits(digits: String)
}
