package net.prototux.aare.host.projected

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.util.Log
import net.prototux.aare.privileged.HelperCaller

/**
 * Hands AARE's calls on to an app's projection [service] from the privileged helper it runs in. Maps serves a
 * caller that holds CAPTURE_VIDEO_OUTPUT, which no app can get, but the shell and root have. Neither can bind a
 * service, being no app: AARE does, and gives what it got to the helper ([net.prototux.aare.launch.ILaunchHost.projection]).
 *
 * Only for AARE ([appUid]), and only to a service of that kind.
 */
internal class ProjectionRelay private constructor(private val service: IBinder, private val appUid: Int) : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        HelperCaller.enforce(code, appUid, TAG)
        if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
        val call = Parcel.obtain()
        return try {
            call.appendFrom(data, 0, data.dataSize())
            service.transact(code, call, reply, flags and FLAG_ONEWAY)
        } catch (e: RemoteException) {
            // As it is, it could not be sent back.
            throw IllegalStateException("the app is gone: ${e.message}")
        } finally { call.recycle() }
    }

    companion object {
        private const val TAG = "AareProjectionRelay"

        /** Asks [service] what it is: blocks. Null for anything but a projection service. */
        fun of(service: IBinder, appUid: Int): ProjectionRelay? {
            val kind = runCatching { service.interfaceDescriptor }.getOrNull()
            if (kind == ProjectedProtocol.PROJECTION) return ProjectionRelay(service, appUid)
            Log.w(TAG, "refused to pass calls on to $kind")
            return null
        }
    }
}
