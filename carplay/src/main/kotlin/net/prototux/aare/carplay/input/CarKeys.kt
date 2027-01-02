package net.prototux.aare.carplay.input

/** The buttons cars have, as Android's key codes (`KeyEvent`). */
internal object CarKeys {
    const val UP = 19
    const val DOWN = 20
    const val LEFT = 21
    const val RIGHT = 22
    private const val CENTER = 23

    private const val CONSUMER = 0x0C0000
    private const val TELEPHONY = 0x0B0000

    private val codes: Map<Int, Int> = buildMap {
        put(0x090001, CENTER)
        put(0x010090, UP); put(0x010091, DOWN); put(0x010092, RIGHT); put(0x010093, LEFT)
        put(CONSUMER or 0x41, CENTER)
        put(CONSUMER or 0x42, UP); put(CONSUMER or 0x43, DOWN); put(CONSUMER or 0x44, LEFT); put(CONSUMER or 0x45, RIGHT)
        put(CONSUMER or 0x46, 4); put(CONSUMER or 0x224, 4) // back
        put(CONSUMER or 0x223, 3) // home
        put(CONSUMER or 0xB0, 126); put(CONSUMER or 0xB1, 127); put(CONSUMER or 0xCD, 85) // play, pause, both
        put(CONSUMER or 0xB5, 87); put(CONSUMER or 0xB6, 88); put(CONSUMER or 0xB7, 86) // next, previous, stop
        put(CONSUMER or 0xCF, 84) // voice: the code the app knows from other cars
        put(TELEPHONY or 0x20, 5); put(TELEPHONY or 0x26, 6); put(TELEPHONY or 0x2F, 91) // answer, hang up, mute
        for (digit in 0..9) put(TELEPHONY or (0xB0 + digit), 7 + digit)
        put(TELEPHONY or 0xBA, 17); put(TELEPHONY or 0xBB, 18) // star, hash
    }

    fun codeOf(usage: Int): Int? = codes[usage]
}
