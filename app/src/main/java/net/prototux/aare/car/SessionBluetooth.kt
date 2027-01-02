package net.prototux.aare.car

import android.bluetooth.BluetoothAdapter
import android.os.Build
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.Settings
import net.prototux.aare.link.CarBluetooth
import net.prototux.aare.link.CarBluetoothListener
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.service.ServiceNotifications
import kotlin.concurrent.thread

/**
 * The car's Bluetooth in a [CarSession]: pairing with it, telling it who the phone is ([onAnswered] when it answered,
 * main thread), and where calls are heard.
 */
internal class SessionBluetooth(shared: SessionShared, private val onAnswered: () -> Unit) : SessionPart(shared) {

    /** Answers the car's Bluetooth passkey or PIN while it pairs; null without a Bluetooth service. */
    @Volatile private var btPairing: BluetoothPairing? = null
    /** Moves calls to the phone's speaker while connected (Settings.calls.callsOnPhoneSpeaker); null when off. */
    private var callSpeaker: CallSpeaker? = null
    /** Logs call-route timing and, with Settings.calls.callsToCar, moves calls to the car's hands-free link (Android 12+). */
    private var callToCar: CallToCar? = null
    /** The Bluetooth address the car announced on its Bluetooth channel, to tell its hands-free device from another. */
    @Volatile private var carBtAddress: String? = null
    /** Whether the hands-free link to that address is up, for the connection log; null when the car gave none. */
    @Volatile private var handsFree: CarHandsFree? = null
    /** Turns the phone's Bluetooth on for the drive (Settings.calls.bluetoothOnInCar, main thread); null when off. */
    private var bluetoothPower: PhoneBluetoothPower? = null

    /** Opt-in automatic pairing with this car's Bluetooth (main thread), see [maybeAutoPair]. */
    private var autoPair: BluetoothAutoPair? = null

    /**
     * The car answered our pairing request: if the phone isn't paired with it yet and the user
     * opted in, pair through Shizuku instead of Android's dialog ([BluetoothAutoPair]). Only the
     * address the car announced on its Bluetooth channel.
     */
    @android.annotation.SuppressLint("MissingPermission") // wrapped: without BLUETOOTH_CONNECT the bond state reads as unknown
    private fun maybeAutoPair(carAddress: String, alreadyPaired: Boolean) {
        if (closed || autoPair != null) return
        val bonded = runCatching {
            context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                .any { it.address.equals(carAddress, ignoreCase = true) }
        }.getOrDefault(false)
        val shizuku = Privileged.now(context).bluetoothPairing
        if (!AutoPairing.shouldStart(settings.link.autoPairCarBluetooth, shizuku, carAddress, alreadyPaired, bonded)) {
            if (settings.link.autoPairCarBluetooth && !alreadyPaired && !bonded) {
                DiagLog.add("car bluetooth: not pairing automatically (${AutoPairing.whyNot(Build.VERSION.SDK_INT, shizuku)})")
            }
            return
        }
        DiagLog.add("car bluetooth: not paired with $carAddress yet; pairing through Shizuku")
        // The checks stay BluetoothPairing's (#229): this only answers, through Shizuku, what they accepted.
        autoPair = BluetoothAutoPair(context, carAddress).also { p ->
            btPairing?.privileged = p
            p.start()
        }
    }

    /** The car's Bluetooth service, to announce the phone again once the session runs (vehicles.json `pairAgainWhenRunning`). */
    @Volatile private var bluetooth: CarBluetooth? = null

    /** For the car's pairing handshake: without it we skip that rather than send junk. */
    private fun phoneBtAddress(): String? = PhoneBluetoothAddress.find(context, settings)
        ?: settings.link.phoneBluetoothAddressRead.takeIf { PhoneBluetoothAddress.isReal(it) && KnownHeadUnits(context).tellsPhoneAddress(carKey) }

    /**
     * Bluetooth came on during the session (it was off when the car connected, or was switched off
     * and on again): the car's hands-free link is down, so ask the car again to connect.
     */
    private fun announceAgain() {
        if (!closed && bluetooth?.announceAgain() == true) DiagLog.add("car bluetooth: announcing the phone again, Bluetooth is on")
    }

    /** Asks a car that put the pairing off again (main thread). */
    private val delayed = DelayedPairing({ again, ms -> main.postDelayed(again, ms) }, { main.removeCallbacks(it) }) {
        if (!closed && bluetooth?.announceAgain() == true) DiagLog.add("car bluetooth: announcing the phone again, the car had put it off")
    }

    /** What the car says while it pairs (reader thread). */
    val listener = object : CarBluetoothListener {
        override fun onPairingAnswer(alreadyPaired: Boolean, ok: Boolean) {
            DiagLog.add("car bluetooth: pairing ${if (ok) "accepted" else "refused"}${if (alreadyPaired) " (already paired)" else ""}")
            main.post {
                delayed.stop()
                onAnswered()
            }
            pairUnasked(alreadyPaired)
        }
        override fun onPairingDelayed() {
            DiagLog.add("car bluetooth: the car puts the pairing off, asking again in ${DelayedPairing.AGAIN_MS / 60_000} minutes")
            main.post { if (!closed) delayed.onDelayed() }
            pairUnasked(alreadyPaired = false)
        }
        override fun onDigits(digits: String) { btPairing?.onAuthenticationData(digits) }

        private fun pairUnasked(alreadyPaired: Boolean) {
            val carAddress = bluetooth?.carAddress?.trim()?.uppercase() ?: return
            main.post { maybeAutoPair(carAddress, alreadyPaired) }
        }
    }

    /**
     * The car shows the picture, or still doesn't well after it was asked to ([SessionVideo]): then it may be waiting to
     * hear which phone this is (#476, #656). AARE reads the address itself if it can and tells the car at once; only
     * the user can help otherwise. Main thread.
     */
    fun onPicture(shown: Boolean) {
        if (shown) return ServiceNotifications.phoneAddressNotNeeded(context)
        if (carBtAddress == null || phoneBtAddress() != null) return
        // Shizuku's helper takes a moment to start, and a root manager may ask the user first.
        thread(isDaemon = true, name = "aare-phone-address") {
            val address = PhoneBluetoothAddress.own(context, settings)
            main.post { if (!closed) if (address != null) tell(address) else askUser() }
        }
    }

    /** The car is told from the start of its next sessions, too. */
    private fun tell(address: String) {
        KnownHeadUnits(context).markTellsPhoneAddress(carKey, carName)
        val told = bluetooth?.announce(address) == true
        DiagLog.add("car bluetooth: the car doesn't show the picture; AARE read the phone's Bluetooth address itself and " +
            if (told) "told the car" else "tells the car at the next connection")
    }

    private fun askUser() {
        val cars = KnownHeadUnits(context)
        if (!needsPhoneAddress(carHasBluetooth = carBtAddress != null, known = phoneBtAddress() != null, asked = cars.askedPhoneAddress(carKey))) return
        DiagLog.add("car bluetooth: the car doesn't show the picture and wasn't told which phone this is; asking for the phone's Bluetooth address")
        cars.markAskedPhoneAddress(carKey, carName)
        ServiceNotifications.askPhoneAddress(context)
    }

    /** The phone's address for a car with Bluetooth, null when it isn't known (reader thread). */
    fun addressForCar(): String? {
        val address = phoneBtAddress()
        // Then the car isn't told which phone this is, and some cars keep a black screen.
        if (address == null) DiagLog.add("car bluetooth: not announcing the phone to the car, its Bluetooth address isn't known. " +
            "AARE looks for it if the car's screen stays black. If calls don't reach the car, type it in AARE's settings: Connection, \"Phone Bluetooth address\"")
        return address
    }

    /** The car has Bluetooth, about to open (reader thread). */
    fun open(car: CarBluetooth) {
        carBtAddress = car.carAddress.trim().uppercase().takeIf { BluetoothAdapter.checkBluetoothAddress(it) }
        bluetooth = car
        btPairing = BluetoothPairing(context, car, main).apply { start() }
        carBtAddress?.let { address -> main.post { if (!closed) handsFree = CarHandsFree(context, address).also { it.start() } } }
        main.post { if (!closed && settings.calls.bluetoothOnInCar) bluetoothPower = PhoneBluetoothPower(context, settings) { announceAgain() }.also { it.start() } }
    }

    /** AARE asked the car for its screen, or got it ([given]). Any thread. */
    fun onScreen(given: Boolean) {
        handsFree?.note(if (given) HandsFreeNotes.Moment.GIVEN else HandsFreeNotes.Moment.ASKED)
    }

    /** The session runs: some cars need to hear about the phone once more now (vehicles.json `pairAgainWhenRunning`). Reader thread. */
    fun onRunning() {
        if (vehicleOverride?.pairAgainWhenRunning == true && bluetooth?.announceAgain() == true)
            DiagLog.add("car bluetooth: announcing the phone again, session running (vehicles.json)")
    }

    fun startCalls() {
        if (settings.calls.callsOnPhoneSpeaker) callSpeaker = CallSpeaker(context).also { it.start() }
        // Always on for the timing log; it only routes with the setting on and the speaker option off.
        callToCar = CallToCar(context, route = settings.calls.callsToCar && !settings.calls.callsOnPhoneSpeaker) { carBtAddress }.also { it.start() }
    }

    fun stop() {
        delayed.stop()
        btPairing?.privileged = null
        autoPair?.stop(); autoPair = null
        btPairing?.stop(); btPairing = null
        callSpeaker?.stop(); callSpeaker = null
        callToCar?.stop(); callToCar = null
        bluetoothPower?.stop(); bluetoothPower = null
        handsFree?.stop(); handsFree = null
    }
}

/** Whether to ask the user for the phone's Bluetooth address, for a car that doesn't show the picture: once for each car. */
internal fun needsPhoneAddress(carHasBluetooth: Boolean, known: Boolean, asked: Boolean): Boolean = carHasBluetooth && !known && !asked
