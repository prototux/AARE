package net.prototux.aare.launch

import android.content.Context
import android.os.Build
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import net.prototux.aare.privileged.HiddenApi

/**
 * The phone's own "Allow 2G" switch (Settings > SIMs, Android 12 and later) of one SIM, for the shell or root. Beside the
 * preferred network type, which stays as the user set it: the phone uses what both allow. Emergency calls use 2G either way.
 */
internal object Allow2g {
    /** What [set] did: it switched, the switch was so already, or it couldn't and left it as it was. */
    const val SWITCHED = 1
    const val ALREADY = 0
    const val FAILED = -1

    /** TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_ENABLE_2G, which only system apps see. */
    private const val REASON = 3
    private const val LOOKS = 60
    private const val LOOK_MS = 50L

    /** The networks the phone's switch stands for (TelephonyManager.NETWORK_CLASS_BITMASK_2G), as bits. */
    @Suppress("DEPRECATION")
    val TYPES: Long = listOf(
        TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_GSM,
    ).fold(0L) { bits, type -> bits or (1L shl (type - 1)) }

    /** The networks allowed after the switch, of those allowed [now]: every other one stays as it is. */
    fun types(now: Long, allow: Boolean): Long = if (allow) now or TYPES else now and TYPES.inv()

    /** Blocks until the phone has taken it, for [LOOKS] times [LOOK_MS] at most. */
    @RequiresApi(Build.VERSION_CODES.S)
    fun set(context: Context, sim: Int, allow: Boolean): Int {
        HiddenApi.exempt("Landroid/telephony/TelephonyManager;", "Landroid/telephony/TelephonyFrameworkInitializer;", "Landroid/os/TelephonyServiceManager;")
        readyTelephony()
        val phone = context.getSystemService(TelephonyManager::class.java)?.createForSubscriptionId(sim) ?: return FAILED
        val int = Int::class.javaPrimitiveType
        val get = TelephonyManager::class.java.getMethod("getAllowedNetworkTypesForReason", int)
        val set = TelephonyManager::class.java.getMethod("setAllowedNetworkTypesForReason", int, Long::class.javaPrimitiveType)
        val before = get.invoke(phone, REASON) as Long
        val wanted = types(before, allow)
        if (wanted == before) return ALREADY
        return try {
            set.invoke(phone, REASON, wanted)
            // The call returns before the phone has taken it.
            var looks = LOOKS
            while (get.invoke(phone, REASON) != wanted) { check(looks-- > 0) { "the phone kept its own" }; Thread.sleep(LOOK_MS) }
            SWITCHED
        } catch (e: Exception) {
            runCatching { set.invoke(phone, REASON, before) }
            throw e
        }
    }

    /** What Android does for every app as it starts, and not for a helper's bare process: without it TelephonyManager finds no service. */
    private fun readyTelephony() {
        val services = Class.forName("android.os.TelephonyServiceManager")
        val telephony = Class.forName("android.telephony.TelephonyFrameworkInitializer")
        if (telephony.getMethod("getTelephonyServiceManager").invoke(null) != null) return
        telephony.getMethod("setTelephonyServiceManager", services).invoke(null, services.getConstructor().newInstance())
    }
}
