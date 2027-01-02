package net.prototux.aare.car;

/**
 * The Bluetooth helper Shizuku runs with adb (shell) rights (ShellBluetoothService), for pairing
 * with the connected car and turning Bluetooth on for a drive: only what an app can't do itself.
 * Each call but phoneAddress returns null when done, else what went wrong. The app only ever passes the address the
 * car announced on its Bluetooth channel, and only for a pairing PairingCheck accepted.
 */
interface IShellBluetooth {
    /** Accepts the numeric comparison of the pairing under way with [address]. */
    String confirmPairing(String address) = 2;

    String setPin(String address, String pin) = 3;

    /** Turns the phone's Bluetooth on (PhoneBluetoothPower: a car connected and it was off). */
    String enableBluetooth() = 4;

    /** Turns it off again after the drive, when AARE turned it on. */
    String disableBluetooth() = 5;

    /** The phone's own Bluetooth address, which Android keeps from apps; null if it can't be read. */
    String phoneAddress() = 6;

    /** Shizuku's user-service teardown call. */
    void destroy() = 16777114;
}
