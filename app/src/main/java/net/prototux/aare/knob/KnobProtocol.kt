package net.prototux.aare.knob

import android.view.KeyEvent
import net.prototux.aare.link.CarKeyCodes
import java.util.UUID

/** One input from a Bluetooth knob: a key going down or up, or the knob turning [steps] detents. */
internal sealed interface KnobEvent {
    data class Key(val code: Int, val down: Boolean) : KnobEvent
    /** Negative: to the left, the previous item. */
    data class Rotate(val steps: Int) : KnobEvent
}

/**
 * The BLE knob protocol, version 1 (docs/ble-knob.md). The knob is a GATT server and AARE
 * subscribes to one characteristic, whose notifications are 4-byte packets:
 * - `01 kk kk kk` / `03 kk kk kk`: a key down / up; `kk kk kk` is its code, little endian: an
 *   Android key code, or one of the car keys past 65535 (MEDIA, NAVIGATION, TEL…).
 * - `02 dd 00 00`: a turn; `dd` is the signed number of detents (int8), at most [MAX_STEPS] each way.
 */
internal object KnobProtocol {
    val SERVICE: UUID = UUID.fromString("4e179f0f-476c-44d7-befb-715f5bb30b9d")
    val EVENTS: UUID = UUID.fromString("c8afb5f6-c58b-4469-9810-add7b2990256")
    /** The Client Characteristic Configuration descriptor, written to turn notifications on. */
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private const val KIND_KEY_DOWN = 0x01
    private const val KIND_ROTATE = 0x02
    private const val KIND_KEY_UP = 0x03
    const val PACKET_SIZE = 4
    /**
     * The most detents one turn packet moves: a knob sends a packet per detent or a few, so more
     * is a broken or hostile one, and 127 TAB keys would sweep the focus across the whole screen.
     */
    const val MAX_STEPS = 10

    /**
     * The keys a knob may send: the ones a car's knob and buttons send too (with the car's own
     * MEDIA, NAVIGATION, RADIO and TEL buttons, which open the music, the map, the phone or hand
     * the screen back to the car), and the generic
     * BUTTON_1 to BUTTON_16 for buttons with no key of their own (a car controller's NAV, AUDIO,
     * OPTION…), each given an action on the "Car buttons" page. Anything else is dropped: a knob
     * is not a keyboard.
     */
    val KEYS: Set<Int> = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL,
        KeyEvent.KEYCODE_MUSIC, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
        CarKeyCodes.KEYCODE_MEDIA, CarKeyCodes.KEYCODE_NAVIGATION, CarKeyCodes.KEYCODE_RADIO, CarKeyCodes.KEYCODE_TEL,
    ) + (KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16)

    /** The event in [packet], or null for one that is short, of an unknown kind, or a key not in [KEYS]. */
    fun parse(packet: ByteArray?): KnobEvent? {
        if (packet == null || packet.size < PACKET_SIZE) return null
        return when (packet[0].toInt() and 0xff) {
            KIND_KEY_DOWN, KIND_KEY_UP -> {
                val code = (packet[1].toInt() and 0xff) or ((packet[2].toInt() and 0xff) shl 8) or ((packet[3].toInt() and 0xff) shl 16)
                if (code in KEYS) KnobEvent.Key(code, down = packet[0].toInt() == KIND_KEY_DOWN) else null
            }
            // toInt keeps the sign.
            KIND_ROTATE -> packet[1].toInt().takeIf { it != 0 }?.let { KnobEvent.Rotate(it.coerceIn(-MAX_STEPS, MAX_STEPS)) }
            else -> null
        }
    }
}

/**
 * The knob's keys that are down, to release them when it goes away: a key held as the knob
 * disconnects never gets its own key-up, and the car session would take it as still held (a
 * long press of HOME, say). Not thread-safe: [BleKnob] uses it from the GATT callbacks only.
 */
internal class HeldKeys {
    private val down = LinkedHashSet<Int>()

    /** Notes [e] as it goes to the session. */
    fun track(e: KnobEvent) {
        if (e is KnobEvent.Key) if (e.down) down += e.code else down -= e.code
    }

    /** The key-ups for every key still down, and forgets them. */
    fun releaseAll(): List<KnobEvent.Key> = down.map { KnobEvent.Key(it, down = false) }.also { down.clear() }
}
