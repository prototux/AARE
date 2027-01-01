package net.prototux.aare.host.projected

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable
import android.view.inputmethod.EditorInfo
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import net.prototux.aare.host.projected.ProjectedProtocol.Callback
import net.prototux.aare.host.projected.ProjectedProtocol.Car
import net.prototux.aare.host.projected.ProjectedProtocol.Display

/**
 * The car a projected app talks to: the objects it is given at its setup, which it calls from threads of
 * its own. What AARE has nothing to say of is answered with "nothing", never refused: a refusal ends the app.
 */
internal class ProjectedCar(private val info: ProjectedCarInfo, private val screen: () -> ProjectedScreen, private val listener: Listener) {
    /** What the app wants of its host. On the app's threads, in the order asked. */
    interface Listener {
        /** The app has a text field for a keyboard ([field] tells which kind, and [input] is what types into it), or none any more. */
        fun keyboard(input: IBinder?, field: EditorInfo?)
        /** To open something that isn't the app's own: a number to call. */
        fun open(intent: Intent)
        /** The app closed its screen by itself. */
        fun ended()
    }

    private val connected = CopyOnWriteArraySet<IBinder>()
    private val started = CountDownLatch(1)

    /** Whether the app has started its screen, waiting for it up to [ms]. */
    fun awaitStarted(ms: Long): Boolean = started.await(ms, TimeUnit.MILLISECONDS)

    /** The car is leaving. */
    fun disconnect() {
        for (binder in connected) tell(binder, DISCONNECTED) { }
        connected.clear()
    }

    /** One-way: the app is told at once, but waits for nothing here, as it may be asking something itself just now. */
    private fun tell(listener: IBinder, what: Int, write: (Parcel) -> Unit) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(ProjectedProtocol.CONNECTION_LISTENER)
            write(data)
            runCatching { listener.transact(what, data, null, IBinder.FLAG_ONEWAY) }
        } finally { data.recycle() }
    }

    /** `ICarProjectionCallback`. */
    val callback: IBinder = Answering(ProjectedProtocol.CALLBACK) { code, data, reply ->
        when (code) {
            Callback.STARTED -> started.countDown()
            Callback.ENDED -> listener.ended()
            Callback.KEYBOARD -> listener.keyboard(data.readStrongBinder(), data.objectOrNull(EditorInfo.CREATOR))
            Callback.NO_KEYBOARD -> listener.keyboard(null, null)
            Callback.OPEN -> data.objectOrNull(Intent.CREATOR)?.let(listener::open)
            Callback.PRIORITY, Callback.PRIORITY_2 -> reply?.writeInt(0)
        }
    }

    /** `ICar`. */
    val car: IBinder = Answering(ProjectedProtocol.CAR) { code, data, reply ->
        when (code) {
            Car.INFO -> reply?.present { ProjectedProtocol.carInfo(it, info) }
            Car.UI_INFO -> reply?.present(ProjectedProtocol::carUiInfo)
            Car.CONNECTED, Car.CONNECTION_TYPE -> reply?.writeInt(1)
            Car.ADD_LISTENER -> data.readStrongBinder()?.let { l ->
                connected += l
                tell(l, CONNECTED) { it.writeInt(1) }
            }
            Car.REMOVE_LISTENER -> data.readStrongBinder()?.let { connected -= it }
            Car.OPEN, Car.OPEN_2 -> {
                data.objectOrNull(Intent.CREATOR)?.let(listener::open)
                reply?.writeInt(1)
            }
            in Car.FLAG_SETTINGS, Car.INT_SETTING -> { data.readString(); reply?.writeInt(data.readInt()) }
            in Car.TEXT_SETTINGS -> { data.readString(); reply?.writeString(data.readString()) }
            Car.LIST_SETTING -> reply?.writeStringList(if (data.readString() == ProjectedProtocol.FEATURES_SETTING) ProjectedProtocol.FEATURES else emptyList())
            Car.DISPLAYS -> reply?.writeStrongBinder(displays)
            in Car.PARTS -> reply?.writeStrongBinder(nothing)
        }
    }

    private val displays: IBinder = Answering(ProjectedProtocol.DISPLAYS) { code, _, reply -> if (code == Display.GET) reply?.writeStrongBinder(display) }

    private val display: IBinder = Answering(ProjectedProtocol.DISPLAY) { code, _, reply ->
        when (code) {
            Display.UI_INFO -> reply?.present(ProjectedProtocol::carUiInfo)
            Display.DISPLAY -> reply?.present { ProjectedProtocol.carDisplay(it, screen()) }
            Display.COVERED -> reply?.present { screen().covered.writeToParcel(it, 0) }
            Display.FEATURES -> reply?.present(ProjectedProtocol::displayFeatures)
            Display.LIST -> reply?.writeInt(0)
        }
    }

    private val nothing: IBinder = Answering(null) { _, _, _ -> }

    /** The interface [name], which answers each call with "no exception", and then what [answer] writes. */
    private class Answering(private val name: String?, private val answer: (code: Int, data: Parcel, reply: Parcel?) -> Unit) : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            if (name != null) data.enforceInterface(name)
            reply?.writeNoException()
            answer(code, data, reply)
            return true
        }
    }

    companion object {
        private const val CONNECTED = 1
        private const val DISCONNECTED = 2

        private fun Parcel.present(write: (Parcel) -> Unit) { writeInt(1); write(this) }

        private fun <T : Parcelable> Parcel.objectOrNull(creator: Parcelable.Creator<T>): T? = if (readInt() == 0) null else creator.createFromParcel(this)
    }
}
