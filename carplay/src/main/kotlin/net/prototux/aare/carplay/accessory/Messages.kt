package net.prototux.aare.carplay.accessory

/** The [ControlMessage]s AARE knows. */
internal object Messages {
    const val START_IDENTIFICATION = 0x1D00
    const val IDENTITY = 0x1D01
    const val IDENTITY_ACCEPTED = 0x1D02

    const val ASK_CERTIFICATE = 0xAA00
    const val CERTIFICATE = 0xAA01
    const val CHALLENGE = 0xAA02
    const val CHALLENGE_ANSWER = 0xAA03
    const val AUTHENTICATED = 0xAA05

    const val DEVICE_NAME = 0x4E09
    const val LANGUAGE = 0x4E0A
    const val TIME = 0x4E0B
    const val DEVICE_ID = 0x4E0C
    const val WIRELESS_STATUS = 0x4E0D
    const val TRANSPORTS = 0x4E0E

    const val ASK_WIFI = 0x5702
    const val WIFI = 0x5703

    const val AVAILABILITY = 0x4300
    const val START_SESSION = 0x4301

    const val ASK_SONG = 0x5000
    const val SONG = 0x5001
    const val NO_MORE_SONG = 0x5002
    const val ASK_ROUTE = 0x5200
    const val ROUTE = 0x5201
    const val TURN = 0x5202
    const val NO_MORE_ROUTE = 0x5203
}
