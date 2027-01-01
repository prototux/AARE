package net.prototux.aare.privileged

import android.os.Build
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * The one way to lift Android's hidden-API limits in a process. HiddenApiBypass keeps one list of
 * exemptions per process and hands all of it to the runtime on each call, without a lock: two
 * threads adding at once (the audio policy and the car mic injection starting together in the
 * audio helper) crashed the helper in native code. Every call goes through this lock instead.
 */
object HiddenApi {
    @Synchronized
    fun exempt(vararg signaturePrefixes: String): Boolean =
        // Nothing to lift before Android 9.
        Build.VERSION.SDK_INT < Build.VERSION_CODES.P || HiddenApiBypass.addHiddenApiExemptions(*signaturePrefixes)
}
