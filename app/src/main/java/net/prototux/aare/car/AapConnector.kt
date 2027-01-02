package net.prototux.aare.car

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.SessionAapLog
import net.prototux.aare.Settings
import net.prototux.aare.aap.PhoneDescription
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.SessionOptions
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.link.AapLink
import net.prototux.aare.aap.link.AapRules
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener

/** Connects with [identity] over an open [transport]. */
class AapConnector(
    private val context: Context,
    private val settings: Settings,
    private val transport: Transport,
    private val identity: PhoneIdentity,
    private val wireless: Boolean,
    /** Identifies the head unit among the trusted certificates: Bluetooth address, USB accessory, or "tcp". */
    private val peerKey: String,
    /** Trust the head unit's first certificate without asking (Bluetooth bonding already was the user's consent). */
    private val trustOnFirstUse: Boolean,
    /** Answer the version request with the head unit's own version (SessionOptions.echoHeadUnitVersion), for wireless adapters. */
    private val echoHeadUnitVersion: Boolean = false,
    /** See [SessionOptions.afterSupportCheck]. */
    private val afterSupportCheck: Boolean = false,
) : CarConnector {
    override val name: String get() = transport.name

    override fun connect(listener: CarLinkListener, rules: () -> SessionRules): CarLink = AapLink(
        transport, identity, phone(), SessionAapLog.also { it.verbose = settings.app.verboseProtocolLog },
        SessionOptions(sendPings = wireless, pins = PinnedHeadUnits(context), peerKey = peerKey, trustOnFirstUse = trustOnFirstUse,
            clockNanos = SystemClock::elapsedRealtimeNanos, echoHeadUnitVersion = echoHeadUnitVersion,
            versionRequestTimeoutMs = if (wireless) SessionOptions.VERSION_REQUEST_TIMEOUT_MS else SessionOptions.USB_VERSION_REQUEST_TIMEOUT_MS,
            staysAfterSupportCheck = !wireless, afterSupportCheck = afterSupportCheck),
        listener,
    ) { rules().toAapRules() }

    private fun phone() = PhoneDescription(
        deviceName = deviceName(), label = "Android", instanceId = settings.link.instanceId,
        smallIcon = icon(32), mediumIcon = icon(64), largeIcon = icon(128),
    )

    private fun deviceName(): String {
        val m = Build.MODEL
        return if (m.startsWith(Build.MANUFACTURER, ignoreCase = true)) m else "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} $m"
    }

    private fun icon(size: Int): ByteArray? = runCatching {
        val d = context.packageManager.getApplicationIcon(context.packageName)
        val bmp = androidx.core.graphics.drawable.DrawableCompat.wrap(d).let {
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            it.setBounds(0, 0, size, size); it.draw(c); b
        }
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }.getOrNull()
}

internal fun SessionRules.toAapRules() = AapRules(
    skips = { kind -> vehicle?.skips(kind) == true },
    opens = { kind -> vehicle?.opens(kind) == true },
    speakers = soundThroughCar,
    dropOverflow = vehicle?.dropOverflow == true,
    startVideoOnFocus = vehicle?.startVideoOnFocus != false,
    micSetup = vehicle?.micSetup ?: true,
    sensorChannelFirst = vehicle?.sensorChannelFirst == true,
)
