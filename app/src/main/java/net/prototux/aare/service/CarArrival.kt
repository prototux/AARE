package net.prototux.aare.service

import android.content.Context
import androidx.core.content.edit

/**
 * The car whose Bluetooth has just come up, until there was a session or the user stopped AARE. Only
 * so long does its hands-free or music coming up start AARE ([CarProfile]): some cars drop these and
 * bring them back during or after a session, and one that ended must not start again by that. Kept on
 * disk, as the process may end in between.
 */
internal class CarArrival(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("wireless_arrival", Context.MODE_PRIVATE)

    fun begins(address: String) = prefs.edit { putString(CAR, address.uppercase()) }

    fun isOf(address: String): Boolean = prefs.getString(CAR, null) == address.uppercase()

    fun over() {
        if (prefs.contains(CAR)) prefs.edit { remove(CAR) }
    }

    private companion object {
        const val CAR = "car"
    }
}
