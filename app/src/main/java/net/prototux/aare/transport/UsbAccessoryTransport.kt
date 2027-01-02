package net.prototux.aare.transport

import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import net.prototux.aare.DiagLog
import net.prototux.aare.aap.AapException
import net.prototux.aare.aap.Transport
import java.io.FileInputStream
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * Wired head units switch the phone to USB accessory mode (AOA) with the strings
 * manufacturer "Android", model "Android Auto" (see [isAndroidAuto]), then talk AAP over the
 * bulk endpoints.
 */
class UsbAccessoryTransport(
    usb: UsbManager,
    val accessory: UsbAccessory,
    /** When Android last announced the head unit (elapsedRealtime), null if it didn't. */
    announcedAt: Long?,
) : Transport {
    private val fd: ParcelFileDescriptor = usb.openAccessory(accessory)
        ?: throw AapException(cannotOpen(accessory.model, usb.hasPermission(accessory), held.get()))
    init { held.incrementAndGet() }

    override val name = "usb ${accessory.manufacturer} ${accessory.model} ${accessory.version}"

    // Reads from an accessory must use buffers of at least one USB bulk transfer (16 kB),
    // otherwise the kernel drops the rest of the transfer. FrameReader buffers 64 kB.
    override val input: InputStream = UsbFirstWords(FileInputStream(fd.fileDescriptor), announcedAt, SystemClock::elapsedRealtime, DiagLog::add)
    // The accessory fd has no kernel send buffer (unlike a TCP socket). The buffer joins a frame's
    // header and body into one write; FrameWriter flushes after every frame, so each frame still
    // leaves as its own bulk transfer (some head units parse exactly one frame per transfer).
    override val output: OutputStream = BufferedOutputStream(FileOutputStream(fd.fileDescriptor), 64 * 1024)

    private val closed = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Closing the fd makes a blocked read() return with an error.
        runCatching { fd.close() }
        runCatching { input.close() }
        runCatching { output.close() }
        held.decrementAndGet()
    }

    companion object {
        /** The accessory links AARE has open. Android gives an accessory to one holder at a time. */
        private val held = AtomicInteger()

        /** What to log when Android doesn't open the accessory: it says no more than that, so this names what is likely (#667). */
        internal fun cannotOpen(model: String?, permitted: Boolean, held: Int): String {
            val likely = when {
                !permitted -> "AARE has no permission for it"
                held > 0 -> "in use by an earlier connection of AARE"
                else -> "probably in use by another app or by an earlier connection"
            }
            return "cannot open USB accessory $model: $likely (permission: ${if (permitted) "yes" else "no"}, links AARE holds: $held)"
        }

        /** Kept in step with res/xml/accessory_filter.xml (UsbAccessoryMatchTest checks it). */
        internal val MODELS = setOf("Android Auto", "Android Open Automotive Protocol")

        /**
         * An accessory to project to: matched on the exact model only, so
         * a head unit with another manufacturer string works too. The plain "Android" model,
         * which is ignored by default, is not one.
         */
        fun isAndroidAuto(a: UsbAccessory) = isAndroidAutoModel(a.model)

        internal fun isAndroidAutoModel(model: String?) = model in MODELS
    }
}
