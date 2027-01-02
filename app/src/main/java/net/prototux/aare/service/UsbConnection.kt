package net.prototux.aare.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import net.prototux.aare.car.CarSession
import net.prototux.aare.transport.UsbAccessoryTransport
import net.prototux.aare.transport.UsbPeerKey
import net.prototux.aare.transport.UsbReattach

/** Connects to a head unit plugged in over USB: its permission, opening it, and waiting for it to come back after a drop. */
internal class UsbConnection(shared: ServiceShared, private val current: CurrentSession, private val aap: AapStarter) : ServicePart(shared) {
    private var accessory: UsbAccessory? = null
    private var retries = 0
    /** Waiting for the head unit of a dropped USB link to come back ([awaitHeadUnit]). */
    private var wait: Runnable? = null
    /** The accessory whose USB permission dialog is showing; keeps the service alive until answered. */
    private var permissionPending: UsbAccessory? = null
    private var permissionReceiver: BroadcastReceiver? = null

    val waiting: Boolean get() = wait != null
    val askingPermission: Boolean get() = permissionPending != null

    fun open(accessory: UsbAccessory, retryOpen: Boolean = true) {
        // A head unit back after a drop is announced twice (its re-attach, and our wait for it).
        current.session?.let { running ->
            if (replaces(running)) {
                // Before the open, not after: Android lets only one holder open the accessory.
                log("replacing a USB link that never reached the head unit")
                current.dropSilent(running)
            } else if (UsbReattach.same(this.accessory, accessory)) {
                log("USB: already connected to this head unit")
                return
            }
        }
        this.accessory = accessory
        val usb = context.getSystemService(UsbManager::class.java)
        // Some phones (Samsung) don't grant the permission with USB_ACCESSORY_ATTACHED: opening
        // then fails with "User has not given permission to accessory". Ask, and open once granted.
        if (!usb.hasPermission(accessory)) {
            requestPermission(usb, accessory)
            return
        }
        val transport = runCatching { UsbAccessoryTransport(usb, accessory) }.getOrElse { e ->
            // Opening right after the attach can fail; one more try after 500 ms works.
            if (retryOpen) {
                log("USB: ${e.message}; trying again in 500 ms")
                main.postDelayed({
                    if (!current.running && UsbReattach.same(this.accessory, accessory)) open(accessory, retryOpen = false)
                }, 500)
            } else {
                log("USB: ${e.message}")
                // Nothing opens this accessory again: forget it and let the service go.
                if (UsbReattach.same(this.accessory, accessory)) {
                    this.accessory = null
                    retries = 0
                }
                scheduleIdleStop()
            }
            return
        }
        aap.start(transport, LinkKind.USB, peerKey = peerKey(accessory))
    }

    /** Whether a new USB link takes over from [running], the current session ([replacesSession]). */
    private fun replaces(running: CarSession): Boolean =
        replacesSession(LinkKind.USB, current.info?.kind, running.reachedHeadUnit, SystemClock.elapsedRealtime() - current.startedAt)

    /**
     * Shows the system USB permission dialog for [accessory]; [open] runs again when granted.
     * The PendingIntent is explicit (our package) and mutable: the system adds
     * EXTRA_PERMISSION_GRANTED and EXTRA_ACCESSORY to it.
     */
    private fun requestPermission(usb: UsbManager, accessory: UsbAccessory) {
        if (UsbReattach.same(permissionPending, accessory)) return // dialog already showing
        permissionPending = accessory
        if (permissionReceiver == null) {
            val receiver = PermissionReceiver()
            ContextCompat.registerReceiver(context, receiver, IntentFilter(ProjectionService.ACTION_USB_PERMISSION), ContextCompat.RECEIVER_NOT_EXPORTED)
            permissionReceiver = receiver
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val pi = PendingIntent.getBroadcast(context, 0, Intent(ProjectionService.ACTION_USB_PERMISSION).setPackage(context.packageName), flags)
        log("USB: asking for permission to use the accessory")
        runCatching { usb.requestPermission(accessory, pi) }.onFailure {
            log("USB: permission request failed: ${it.message}")
            permissionPending = null
            scheduleIdleStop()
            return
        }
        // Not answered (dialog dismissed without a broadcast): stop waiting after a while.
        main.postDelayed({
            if (UsbReattach.same(permissionPending, accessory)) { permissionPending = null; scheduleIdleStop() }
        }, 120_000)
    }

    private inner class PermissionReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ProjectionService.ACTION_USB_PERMISSION || destroyed) return
            val acc = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
                ?: permissionPending
            permissionPending = null
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) ||
                (acc != null && this@UsbConnection.context.getSystemService(UsbManager::class.java).hasPermission(acc))
            if (granted && acc != null) {
                log("USB: permission granted")
                if (!current.running) open(acc)
            } else {
                log("USB: permission denied")
                accessory = null
                retries = 0
                scheduleIdleStop()
            }
        }
    }

    /** What a trusted certificate is keyed on for USB: see [UsbPeerKey]. */
    private fun peerKey(accessory: UsbAccessory) =
        UsbPeerKey.of(accessory.manufacturer, accessory.model, runCatching { accessory.serial }.getOrNull())

    /**
     * After [session], over USB or not. A USB link that dropped while still plugged in usually comes
     * back: retry a few times. Not one whose certificate was refused ([untrusted]): it would be
     * refused again until the user trusts it. A wireless link that dropped can go on over USB when the
     * head unit is plugged in too: that is tried before the first wireless try. If it can't be opened
     * right away, only wireless goes on ([reconnectingWirelessly]), not a wait for USB next to it.
     */
    fun onSessionEnded(session: CarSession, untrusted: Boolean, reconnectingWirelessly: Boolean) {
        // The budget counts drops in a row, not per plug-in: a head unit that drops each link at once is not retried forever.
        // Nor does a long wait for a silent head unit count as a session that worked.
        if (session.reachedServiceDiscovery && SystemClock.elapsedRealtime() - current.startedAt > RETRY_RESET_MS) retries = 0
        val acc = accessory
        if (acc != null && !untrusted && (!reconnectingWirelessly || canOpen(acc)) && retries++ < RETRIES) {
            awaitHeadUnit(UsbReattach.id(acc))
        } else {
            accessory = null
            retries = 0
            scheduleIdleStop()
        }
    }

    /** Whether the head unit of [accessory] is plugged in now and can be opened without asking. */
    private fun canOpen(accessory: UsbAccessory): Boolean = runCatching {
        val usb = context.getSystemService(UsbManager::class.java)
        usb.accessoryList?.firstOrNull { UsbReattach.same(it, accessory) }?.let(usb::hasPermission) == true
    }.getOrDefault(false)

    /** Waits for the head unit of a dropped USB link to come back, then reconnects (see [UsbReattach.next]). */
    private fun awaitHeadUnit(wanted: UsbReattach.Id) {
        wait?.let(main::removeCallbacks)
        val since = SystemClock.elapsedRealtime()
        val look = object : Runnable {
            override fun run() {
                if (wait !== this) return
                if (destroyed || current.running) { wait = null; return }
                val usb = context.getSystemService(UsbManager::class.java)
                val back = runCatching { usb.accessoryList?.firstOrNull { UsbReattach.id(it) == wanted } }.getOrNull()
                val permitted = back != null && runCatching { usb.hasPermission(back) }.getOrDefault(false)
                val waited = SystemClock.elapsedRealtime() - since
                when (UsbReattach.next(back != null, permitted, waited)) {
                    UsbReattach.Step.WAIT -> main.postDelayed(this, UsbReattach.LOOK_EVERY_MS)
                    UsbReattach.Step.OPEN, UsbReattach.Step.ASK -> {
                        wait = null
                        log("USB: head unit back after $waited ms${if (permitted) "" else ", without the USB permission"}")
                        open(back!!) // asks for the permission when it's missing
                    }
                    UsbReattach.Step.GIVE_UP -> {
                        wait = null
                        log("USB: head unit not back after $waited ms")
                        accessory = null
                        retries = 0
                        scheduleIdleStop()
                    }
                }
            }
        }
        wait = look
        main.postDelayed(look, UsbReattach.FIRST_LOOK_MS)
    }

    /** No reconnect after this: the user ended it. */
    fun forget() {
        wait?.let(main::removeCallbacks); wait = null
        accessory = null
        retries = 0
    }

    fun close() {
        permissionReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        permissionReceiver = null
        permissionPending = null
    }

    private companion object {
        /** Reconnects in a row after a dropped USB link: slow head units restart their USB more than once while they start up. */
        const val RETRIES = 5
        /** A USB session that lasted this long had recovered: its drop starts a new retry budget. */
        const val RETRY_RESET_MS = 60_000L
    }
}
