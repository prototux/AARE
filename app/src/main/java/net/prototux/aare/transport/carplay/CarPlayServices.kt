package net.prototux.aare.transport.carplay

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * The phone's Bluetooth services for CarPlay. Cars look for them when the phone is paired or when it
 * connects, and many dial the phone themselves, so they stay up as long as a car might come.
 */
@SuppressLint("MissingPermission") // the service only opens them with BLUETOOTH_CONNECT granted
internal class CarPlayServices(
    private val adapter: BluetoothAdapter,
    private val note: (String) -> Unit,
    /** A car dialled the phone; its connection waits in [take]. */
    private val onDialled: (BluetoothDevice) -> Unit,
) : Closeable {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val servers = ArrayList<BluetoothServerSocket>()
    /** The last connection of each car that nobody took yet. */
    private val waiting = HashMap<String, BluetoothSocket>()
    private var closed = false

    fun open() {
        listen("Wireless iAP", PHONE) { socket ->
            lock.withLock {
                if (closed) return@listen close(socket)
                waiting.put(socket.remoteDevice.address, socket)?.let(::close)
                changed.signalAll()
            }
            note("a car dialled the phone")
            onDialled(socket.remoteDevice)
        }
        // Nothing is said there: some cars only look whether it exists.
        listen("CarPlay", CAPABLE, ::close)
    }

    /** The connection of the car at [address], waiting for it up to [patienceMs]. */
    fun take(address: String, patienceMs: Long): BluetoothSocket? = lock.withLock {
        var left = TimeUnit.MILLISECONDS.toNanos(patienceMs)
        while (!closed) {
            waiting.remove(address)?.let { return it }
            if (left <= 0) return null
            left = changed.awaitNanos(left)
        }
        null
    }

    private fun listen(name: String, id: UUID, take: (BluetoothSocket) -> Unit) {
        val server = try { adapter.listenUsingRfcommWithServiceRecord(name, id) } catch (e: IOException) { return note("no \"$name\" service for cars: ${e.message}") }
        lock.withLock { servers += server }
        thread(name = "carplay-service", isDaemon = true) {
            while (true) take(try { server.accept() } catch (_: IOException) { return@thread })
        }
    }

    override fun close() {
        lock.withLock { closed = true; changed.signalAll(); waiting.values.forEach(::close); waiting.clear() }
        servers.forEach { try { it.close() } catch (_: IOException) {} }
    }

    private fun close(socket: BluetoothSocket) { try { socket.close() } catch (_: IOException) {} }

    companion object {
        /** The phone's service, for cars that dial. */
        private val PHONE = UUID.fromString("00000000-deca-fade-deca-deafdecacafe")
        private val CAPABLE = UUID.fromString("2d8d2466-e14d-451c-88bc-7301abea291a")
        /** The car's, for the phone to dial. */
        val CAR: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacaff")
    }
}
