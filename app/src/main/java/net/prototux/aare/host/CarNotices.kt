package net.prototux.aare.host

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.flow.first
import net.prototux.aare.car.shown
import net.prototux.aare.ui.car.CarNotice
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.HISTORY_MAX

/** The heads-up notices on the car screen, and the notification centre behind the bell. */
internal class CarNotices(shared: RuntimeShared) : RuntimePart(shared) {
    /** Notice keys (LazyColumn keys): two notices in the same millisecond must not collide. */
    private var noticeSeq = 0L

    /** A key of its own for a notice shown with [CarNotice]. */
    fun newKey() = "n${++noticeSeq}"

    /** Keeps a notification for the notification centre. [message]: from a contact, so its text hides while driving. */
    fun remember(title: String, text: String, icon: Bitmap?, actions: List<Pair<String, () -> Unit>>, source: String? = null, open: (() -> Unit)? = null, message: Boolean = source != null) {
        ui.history.add(0, CarNotice("h${++noticeSeq}", title, text, icon, actions, message = message, source = source, open = open))
        while (ui.history.size > HISTORY_MAX) ui.history.removeAt(ui.history.lastIndex)
        if ((ui.screen as? CarScreen.App)?.appId != CarRuntime.NOTIFICATIONS_ID) ui.unseen++
    }

    /** The phone notification [source] was read or removed: drop its entries from the notification centre. */
    fun forget(source: String) {
        ui.unseen = unseenAfterForget(ui.history.map { it.source }, ui.unseen, source)
        ui.history.removeAll { it.source == source }
        // Its banner too, if still up.
        ui.notices.removeAll { it.source == source }
    }

    fun notice(title: String, text: String, icon: Bitmap? = null, durationMs: Long = 4_000, actions: List<Pair<String, () -> Unit>> = emptyList(), message: Boolean = false, source: String? = null, open: (() -> Unit)? = null) {
        val n = CarNotice(newKey(), title, text, icon, actions, message = message, source = source, open = open)
        ui.notices.add(n)
        main.postDelayed({ ui.notices.remove(n) }, durationMs)
    }
}

/**
 * The bell's unseen count once [source]'s entries leave the notification centre (read, or gone on
 * the phone). [sources] is the centre's entries' sources, newest first: the unseen ones are the
 * newest [unseen], so only those of [source] among them come off the count.
 */
internal fun unseenAfterForget(sources: List<String?>, unseen: Int, source: String): Int {
    val newest = sources.take(unseen.coerceAtLeast(0))
    return (newest.size - newest.count { it == source }).coerceAtLeast(0)
}
