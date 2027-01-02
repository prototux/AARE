package net.prototux.aare.car

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import net.prototux.aare.DiagLog
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Whether the phone's hands-free link to the car at [address] is up, for the connection log only: some cars keep their own
 * screen until it is. Asks for no permission: where AARE may not read it, the log says so. Nothing of it runs on the
 * main thread.
 */
@SuppressLint("MissingPermission") // wrapped: without BLUETOOTH_CONNECT the state reads as unknown
internal class CarHandsFree(context: Context, private val address: String) {
    private val app = context.applicationContext
    private val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "aare-hands-free").apply { isDaemon = true } }
    private val notes = HandsFreeNotes()
    /** Android's hands-free service, once it answered (worker). */
    private var headset: BluetoothProfile? = null
    /** Moments that came before that answer; null once nothing has to wait for it (worker). */
    private var early: MutableList<HandsFreeNotes.Moment>? = ArrayList()

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            // Stopped before it answered: nothing else would give it back.
            if (!onWorker { headset = proxy; begin() }) giveBack(proxy)
        }
        override fun onServiceDisconnected(profile: Int) { onWorker { headset = null } }
    }

    fun start() {
        onWorker {
            val asked = runCatching { adapter?.isEnabled == true && adapter.getProfileProxy(app, listener, BluetoothProfile.HEADSET) }
            if (!asked.getOrDefault(false)) begin() // no answer will come
        }
    }

    fun note(moment: HandsFreeNotes.Moment) { onWorker { early?.add(moment) ?: log(moment) } }

    fun stop() {
        onWorker { headset?.let(::giveBack); headset = null }
        worker.shutdown()
    }

    private fun begin() {
        val waited = early.orEmpty()
        early = null
        log(HandsFreeNotes.Moment.START)
        waited.forEach(::log)
    }

    private fun log(moment: HandsFreeNotes.Moment) { notes.line(moment, read())?.let(DiagLog::add) }

    private fun read(): HandsFreeNotes.State = runCatching {
        if (adapter?.isEnabled == false) HandsFreeNotes.State.BLUETOOTH_OFF
        else when (adapter?.getRemoteDevice(address)?.let { headset?.getConnectionState(it) }) {
            null -> HandsFreeNotes.State.UNKNOWN
            BluetoothProfile.STATE_CONNECTED -> HandsFreeNotes.State.CONNECTED
            BluetoothProfile.STATE_CONNECTING -> HandsFreeNotes.State.CONNECTING
            else -> HandsFreeNotes.State.NOT_CONNECTED
        }
    }.getOrDefault(HandsFreeNotes.State.UNKNOWN)

    private fun giveBack(proxy: BluetoothProfile) { runCatching { adapter?.closeProfileProxy(BluetoothProfile.HEADSET, proxy) } }

    /** False once [stop] was called. */
    private fun onWorker(task: () -> Unit): Boolean = try {
        worker.execute(task)
        true
    } catch (_: RejectedExecutionException) {
        false
    }
}

/** Which of the looks at the hands-free link get a line: the first at each moment, then only what changed since the last line. */
internal class HandsFreeNotes {
    enum class Moment(val text: String) {
        START("as the session starts"),
        ASKED("as AARE asks the car for its screen"),
        GIVEN("as the car gives its screen"),
    }

    enum class State(val text: String) {
        CONNECTED("connected"),
        CONNECTING("connecting"),
        NOT_CONNECTED("not connected"),
        BLUETOOTH_OFF("not connected, Bluetooth is off"),
        UNKNOWN("unknown"),
    }

    private val seen = HashSet<Moment>()
    private var last: State? = null

    fun line(moment: Moment, state: State): String? {
        val first = seen.add(moment)
        if (!first && state == last) return null
        last = state
        return "car bluetooth: hands-free ${state.text} ${moment.text}"
    }
}
