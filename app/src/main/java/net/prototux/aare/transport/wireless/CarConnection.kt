package net.prototux.aare.transport.wireless

import org.json.JSONArray
import org.json.JSONObject

/**
 * One car's Bluetooth rule: when the phone connects to [trigger] (the radio's hands-free link),
 * AARE starts a wireless Android Auto session to [target] (the wireless adapter's Bluetooth
 * address). An empty [target] means the same device does both, as with a car that has Android
 * Auto wireless built in.
 *
 * Both are Bluetooth MAC addresses, which is what the ACL broadcasts carry and what the settings
 * UI picks from the phone's paired devices.
 */
data class CarConnection(
    val name: String,
    val trigger: String,
    val target: String = "",
    val enabled: Boolean = true,
) {
    /** Where the wireless session goes: the adapter, or the trigger itself. */
    val address: String get() = target.ifBlank { trigger }

    /**
     * Whether the radio and the Android Auto device are two different things (an aftermarket
     * adapter). When they are the same, the Bluetooth link may drop by itself after the
     * handover to Wi-Fi, so a drop says nothing about the car having left.
     */
    val separateTrigger: Boolean get() = target.isNotBlank() && !target.equals(trigger, ignoreCase = true)

    /** Whether [mac] is this car's radio or its Android Auto adapter. */
    fun matches(mac: String): Boolean = trigger.equals(mac, ignoreCase = true) || address.equals(mac, ignoreCase = true)

    private fun json(): JSONObject = JSONObject().apply {
        put("name", name)
        put("trigger", trigger)
        put("target", target)
        put("enabled", enabled)
    }

    companion object {
        fun decode(s: String): CarConnection? = runCatching {
            val o = JSONObject(s)
            val trigger = o.optString("trigger").trim()
            if (trigger.isEmpty()) null else CarConnection(
                name = o.optString("name").trim().ifEmpty { trigger },
                trigger = trigger,
                target = o.optString("target").trim(),
                enabled = o.optBoolean("enabled", true),
            )
        }.getOrNull()

        fun decodeAll(s: String?): List<CarConnection> = runCatching {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).mapNotNull { decode(a.optString(it)) }
        }.getOrDefault(emptyList())

        fun encodeAll(list: List<CarConnection>): String =
            JSONArray().apply { list.forEach { put(it.json()) } }.toString()
    }
}
