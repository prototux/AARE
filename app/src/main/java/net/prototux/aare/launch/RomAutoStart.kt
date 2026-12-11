package net.prototux.aare.launch

import android.annotation.SuppressLint
import net.prototux.aare.setup.ShizukuSetup
import java.util.Collections

/** Xiaomi's ROMs (MIUI/HyperOS) and their "autostart" restriction (see CarRuntime.allowAutoStart). */
object RomAutoStart {
    @get:SuppressLint("PrivateApi")
    val isXiaomiRom: Boolean by lazy {
        ShizukuSetup.isXiaomiRom { prop ->
            runCatching { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, prop) as String }.getOrNull()
        }
    }

    /** The packages already handled in this process: each session start only looks at new ones. */
    val done: MutableSet<String> = Collections.synchronizedSet(HashSet())
}
