package net.prototux.aare.car

import android.bluetooth.BluetoothAdapter
import android.os.Build
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import net.prototux.aare.link.CarBluetooth
import net.prototux.aare.link.CarBluetoothListener
import net.prototux.aare.privileged.Privileged

/** The car's Bluetooth in a [CarSession]: pairing with it, telling it who the phone is, and where calls are heard. */
internal class SessionBluetooth(shared: SessionShared) : SessionPart(shared) {

    /** Answers the car's Bluetooth passkey or PIN while it pairs; null without a Bluetooth service. */
    @Volatile private var btPairing: BluetoothPairing? = null
    /** Moves calls to the phone's speaker while connected (Settings.callsOnPhoneSpeaker); null when off. */
    private var callSpeaker: CallSpeaker? = null
    /** Logs call-route timing and, with Settings.callsToCar, moves calls to the car's hands-free link (Android 12+). */
    private var callToCar: CallToCar? = null
    /** The Bluetooth address the car announced on its Bluetooth channel, to tell its hands-free device from another. */
    @Volatile private var carBtAddress: String? = null
    /** Turns the phone's Bluetooth on for the drive (Settings.bluetoothOnInCar, main thread); null when off. */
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
        if (!AutoPairing.shouldStart(settings.autoPairCarBluetooth, shizuku, carAddress, alreadyPaired, bonded)) {
            if (settings.autoPairCarBluetooth && !alreadyPaired && !bonded) {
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

    /**
     * The phone's own Bluetooth MAC for the car's pairing handshake, or null if unknown. Prefer the
     * user-set value; else try to read it (Android hides it from apps on most devices, returning
     * null or the 02:00:00:00:00:00 placeholder — then we skip the handshake rather than send junk).
     */
    private fun phoneBtAddress(): String? {
        val set = settings.phoneBluetoothAddress.trim()
        val fromSecure = runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, "bluetooth_address")
        }.getOrNull()
        val fromAdapter = runCatching {
            if (context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.address else null
        }.getOrNull()
        return listOf(set, fromSecure, fromAdapter).firstOrNull(::isValidBtMac)
    }

    /**
     * Bluetooth came on during the session (it was off when the car connected, or was switched off
     * and on again): the car's hands-free link is down, so ask the car again to connect.
     */
    private fun announceAgain() {
        if (!closed && bluetooth?.announceAgain() == true) DiagLog.add("car bluetooth: announcing the phone again, Bluetooth is on")
    }

    private fun isValidBtMac(s: String?): Boolean =
        !s.isNullOrBlank() && s != "02:00:00:00:00:00" && s.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}"))

    /** What the car says while it pairs (reader thread). */
    val listener = object : CarBluetoothListener {
        override fun onPairingAnswer(alreadyPaired: Boolean, ok: Boolean) {
            DiagLog.add("car bluetooth: pairing ${if (ok) "accepted" else "refused"}${if (alreadyPaired) " (already paired)" else ""}")
            val carAddress = bluetooth?.carAddress?.trim()?.uppercase() ?: return
            main.post { maybeAutoPair(carAddress, alreadyPaired) }
        }
        override fun onDigits(digits: String) { btPairing?.onAuthenticationData(digits) }
    }

    /** The phone's address for a car with Bluetooth, null when it isn't known (reader thread). */
    fun addressForCar(): String? {
        val address = phoneBtAddress()
        // Then the car isn't told which phone this is, and some cars keep a black screen.
        if (address == null) DiagLog.add("car bluetooth: not announcing the phone to the car, its Bluetooth address isn't known. " +
            "If the car's screen stays black or calls don't reach it, type the address in AARE's settings: Connection, \"Phone Bluetooth address\"")
        return address
    }

    /** The car has Bluetooth, about to open (reader thread). */
    fun open(car: CarBluetooth) {
        carBtAddress = car.carAddress.trim().uppercase().takeIf { BluetoothAdapter.checkBluetoothAddress(it) }
        bluetooth = car
        btPairing = BluetoothPairing(context, car, main).apply { start() }
        main.post { if (!closed && settings.bluetoothOnInCar) bluetoothPower = PhoneBluetoothPower(context, settings) { announceAgain() }.also { it.start() } }
    }

    /** The session runs: some cars need to hear about the phone once more now (vehicles.json `pairAgainWhenRunning`). Reader thread. */
    fun onRunning() {
        if (vehicleOverride?.pairAgainWhenRunning == true && bluetooth?.announceAgain() == true)
            DiagLog.add("car bluetooth: announcing the phone again, session running (vehicles.json)")
    }

    fun startCalls() {
        if (settings.callsOnPhoneSpeaker) callSpeaker = CallSpeaker(context).also { it.start() }
        // Always on for the timing log; it only routes with the setting on and the speaker option off.
        callToCar = CallToCar(context, route = settings.callsToCar && !settings.callsOnPhoneSpeaker) { carBtAddress }.also { it.start() }
    }

    fun stop() {
        btPairing?.privileged = null
        autoPair?.stop(); autoPair = null
        btPairing?.stop(); btPairing = null
        callSpeaker?.stop(); callSpeaker = null
        callToCar?.stop(); callToCar = null
        bluetoothPower?.stop(); bluetoothPower = null
    }
}
