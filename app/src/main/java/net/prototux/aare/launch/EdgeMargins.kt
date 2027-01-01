package net.prototux.aare.launch

import android.graphics.Insets
import android.graphics.Rect
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.WindowInsets
import androidx.annotation.RequiresApi
import java.lang.reflect.Method

/**
 * Keeps an app's controls off the edges of its display. On the phone, the status and navigation
 * bars and the cutout do that: an app draws its map under them and its buttons clear of them. The
 * helper's display has none, so an app such as Waze puts its buttons right on the edge, where the
 * car's screen or the card's round corners cut them. This tells the app's tasks of bars and a
 * cutout, by the means Android's desktop windows tell theirs of a title bar. Nothing is drawn.
 *
 * Runs in the privileged helper: the call takes MANAGE_ACTIVITY_TASKS, which the shell has. An
 * Android version without it, in the form used here (a margin of a fixed size, which follows the
 * task when its display is resized), leaves the app as it was. The system drops the margins when the helper dies.
 */
internal class EdgeMargins {
    private val owner = Binder()

    /** The tasks (WindowContainerToken) with a margin now, wherever they have gone since. */
    private val tasks = LinkedHashSet<Any>()

    /** Gives [infos] (RootTaskInfo) a margin of [px], or takes it back at 0. Again on the same tasks, it changes nothing. */
    @Synchronized
    fun apply(infos: List<Any>?, px: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        if (px == 0) return clear()
        if (infos.isNullOrEmpty()) return
        val add = addSource ?: run { Log.w(TAG, "no margins for launched apps on this Android version"); return }
        runCatching {
            val tokens = infos.map { it.javaClass.getField("token").get(it)!! }
            commit { transaction ->
                for (token in tokens) sides(px).forEachIndexed { index, (type, size) ->
                    add.invoke(transaction, token, owner, index, type, size, null, FLAG_SUPPRESS_SCRIM)
                }
            }
            tasks.addAll(tokens)
        }.onFailure { Log.w(TAG, "margins not set: ${(it.cause ?: it).message}") }
    }

    /** Takes the margins back, also from an app that was moved to the phone since. */
    @Synchronized
    fun clear() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        for (token in tasks) runCatching {
            commit { transaction ->
                sides(1).forEachIndexed { index, (type, _) -> removeSource.invoke(transaction, token, owner, index, type) }
            }
        }.onFailure { Log.w(TAG, "margins not removed: ${(it.cause ?: it).message}") }
        tasks.clear()
    }

    /** What each side is given as, in a fixed order: its place is the source's index. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun sides(px: Int): List<Pair<Int, Insets>> = listOf(
        WindowInsets.Type.statusBars() to Insets.of(0, px, 0, 0),
        WindowInsets.Type.navigationBars() to Insets.of(0, 0, 0, px),
        WindowInsets.Type.displayCutout() to Insets.of(px, 0, 0, 0),
        WindowInsets.Type.displayCutout() to Insets.of(0, 0, px, 0),
    )

    private fun commit(fill: (Any) -> Unit) {
        val transaction = TRANSACTION.getConstructor().newInstance()
        fill(transaction)
        val organizer = Class.forName("android.window.WindowOrganizer")
        organizer.getMethod("applyTransaction", TRANSACTION).invoke(organizer.getConstructor().newInstance(), transaction)
    }

    private companion object {
        const val TAG = "AareLaunchHost"

        /** InsetsSource.FLAG_SUPPRESS_SCRIM, hidden: no white veil along the bottom, as behind a phone's buttons. */
        const val FLAG_SUPPRESS_SCRIM = 1
        val TRANSACTION: Class<*> by lazy { Class.forName("android.window.WindowContainerTransaction") }
        val TOKEN: Class<*> by lazy { Class.forName("android.window.WindowContainerToken") }
        val INT: Class<*> = Int::class.javaPrimitiveType!!

        /** addInsetsSource(receiver, owner, index, type, insetsSize, boundingRects, flags), or null where there is none. */
        val addSource: Method? by lazy {
            TRANSACTION.methods.find { method ->
                method.name == "addInsetsSource" && method.parameterTypes.map { it.name } ==
                    listOf(TOKEN.name, IBinder::class.java.name, "int", "int", "android.graphics.Insets", Array<Rect>::class.java.name, "int")
            }
        }
        val removeSource: Method by lazy { TRANSACTION.getMethod("removeInsetsSource", TOKEN, IBinder::class.java, INT, INT) }
    }
}
