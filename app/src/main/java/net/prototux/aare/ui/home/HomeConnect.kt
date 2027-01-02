package net.prototux.aare.ui.home

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.car.WirelessUse
import net.prototux.aare.ui.headUnitLabel
import net.prototux.aare.ui.nearNow

/** What the home screen tells the user to do to get a car connected. */
internal enum class HowToConnect {
    CABLE,
    /** Or start a car: it connects by itself. */
    CABLE_OR_START,
    /** Or tap Connect: no car connects by itself. */
    CABLE_OR_ASK,
}

/** From the [wireless] switch and what is chosen for each known car; a car without a Bluetooth address has nothing chosen. */
internal fun howToConnect(wireless: Boolean, uses: List<WirelessUse>): HowToConnect = when {
    !wireless || uses.isNotEmpty() && uses.all { it == WirelessUse.NEVER } -> HowToConnect.CABLE
    uses.isEmpty() || uses.any { it.allows(asked = false) } -> HowToConnect.CABLE_OR_START
    else -> HowToConnect.CABLE_OR_ASK
}

/** A car that is near and waits for the user's tap ([WirelessUse.WHEN_ASKED]). */
internal data class WaitingCar(val name: String, val address: String)

/** The one that waits now, if any. Notices a car that comes or goes while the home screen is open. */
@Composable
internal fun rememberWaitingCar(wireless: Boolean, refresh: Int): WaitingCar? {
    val ctx = LocalContext.current
    val known = remember { KnownHeadUnits(ctx) }
    val waiting = remember(refresh, wireless) { if (wireless) known.whenAsked() else emptyList() }
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(waiting) {
        if (waiting.isEmpty()) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { changes++ }
        }
        val filter = IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply { addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED) }
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose { ctx.unregisterReceiver(receiver) }
    }
    return remember(waiting, changes) {
        waiting.firstOrNull { nearNow(ctx, it) }?.let { WaitingCar(known.carName(it) ?: headUnitLabel(ctx, it), it) }
    }
}
