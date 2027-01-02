package net.prototux.aare.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.car.app.notification.CarAppExtender

/**
 * A notification from an app the user picked for the car (MessagesPrefs.noticeApps), such as a smart
 * home's: words and buttons. Conversations are [Conversation]s, whatever app they come from.
 */
class AppNotice(
    /** The notification's key. */
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    /** At most [MAX_BUTTONS]. */
    val buttons: List<Button>,
    /** For the notification centre only, without a banner: the phone makes no sound for it either. */
    val quiet: Boolean,
) {
    /** [press] is false when the app no longer takes it. */
    class Button(val label: String, val press: () -> Boolean)

    companion object {
        const val MAX_BUTTONS = 2
        private const val TAG = "AareNotify"

        /**
         * What [sbn] says, in the words its app wrote for cars if it did (CarAppExtender), or null if
         * there is nothing to show. [loadIcon] loads an icon as its owner may.
         */
        fun from(context: Context, sbn: StatusBarNotification, appName: String, quiet: Boolean, loadIcon: (Icon) -> Bitmap?): AppNotice? {
            val n = sbn.notification
            val (title, text) = words(n, appName) ?: return null
            val car = carWords(n)
            val actions = car?.actions?.takeIf { it.isNotEmpty() } ?: n.actions.orEmpty().toList()
            return AppNotice(
                key = sbn.key,
                packageName = sbn.packageName,
                title = title,
                text = text,
                icon = car?.largeIcon ?: (n.getLargeIcon() ?: n.smallIcon)?.let(loadIcon),
                buttons = actions.filter { usable(it) }.take(MAX_BUTTONS).map { a -> Button(a.title.toString()) { press(context, a.actionIntent) } },
                quiet = quiet,
            )
        }

        /** Its title and text, [appName] for the title if it has none; null without a word of its own. */
        fun words(n: Notification, appName: String): Pair<String, String>? {
            val car = carWords(n)
            return noticeWords(
                title = (car?.contentTitle ?: n.extras.getCharSequence(Notification.EXTRA_TITLE))?.toString(),
                text = (car?.contentText ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString(),
                appName = appName,
            )
        }

        /** The importance its app gave it for cars, or the phone's for its channel. */
        fun importance(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?): Int {
            val car = carWords(sbn.notification)?.importance
            if (car != null && car != NotificationManager.IMPORTANCE_UNSPECIFIED) return car
            val r = NotificationListenerService.Ranking()
            // Android 6 has no importance to ask for.
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && ranking?.getRanking(sbn.key, r) == true) r.importance
            else NotificationManager.IMPORTANCE_DEFAULT
        }

        /** The extras are any app's to fill in: unreadable ones count as none. */
        private fun carWords(n: Notification): CarAppExtender? =
            runCatching { if (CarAppExtender.isExtended(n)) CarAppExtender(n) else null }.getOrNull()

        private fun usable(a: Notification.Action) = buttonWorksInCar(
            label = a.title?.toString(),
            hasIntent = a.actionIntent != null,
            asksForText = !a.remoteInputs.isNullOrEmpty(),
            needsUnlock = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && a.isAuthenticationRequired,
            opensPhoneScreen = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && a.actionIntent?.isActivity == true,
        )

        private fun press(context: Context, intent: PendingIntent): Boolean =
            runCatching { intent.send(context, 0, null) }.onFailure { Log.w(TAG, "a notification's button failed: $it") }.isSuccess
    }
}

/** See [AppNotice.words]. */
internal fun noticeWords(title: String?, text: String?, appName: String): Pair<String, String>? {
    val t = title?.trim().orEmpty()
    val b = text?.trim().orEmpty()
    return when {
        t.isEmpty() && b.isEmpty() -> null
        t.isEmpty() -> appName to b
        else -> t to b
    }
}

/**
 * Whether a button makes sense in the car: not one that asks for text or opens something on the
 * phone, and not one Android wants the phone unlocked for, which a tap in the car can't prove.
 */
internal fun buttonWorksInCar(label: String?, hasIntent: Boolean, asksForText: Boolean, needsUnlock: Boolean, opensPhoneScreen: Boolean) =
    !label.isNullOrBlank() && hasIntent && !asksForText && !needsUnlock && !opensPhoneScreen

/** Not a notice: what stays up as long as something runs (a player, a download, a service), a group's heading, calls and directions. */
internal fun isNotice(flags: Int, category: String?, hasProgress: Boolean): Boolean =
    flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY) == 0 &&
        !hasProgress && category !in setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_CALL)

/**
 * What was last seen of each picked app's notification, by key (the newest [MAX]). Apps post a
 * notification again to change it, or for no reason at all. Main thread.
 */
internal class SeenNotices {
    enum class News { NONE, QUIET, NEW }

    private class Seen(val words: Pair<String, String>, val atMs: Long)
    private val seen = object : LinkedHashMap<String, Seen>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Seen>?) = size > MAX
    }

    /**
     * What the notification [key] is, now that it says [words]; seen from here on. [once]: its app
     * asked for one alert only, so a change isn't another. The same words again within
     * [AGAIN_MS] are no news either.
     */
    fun news(key: String, words: Pair<String, String>, once: Boolean, nowMs: Long): News {
        val before = seen[key]
        val same = before?.words == words
        if (same && (once || nowMs - before!!.atMs < AGAIN_MS)) return News.NONE
        seen[key] = Seen(words, nowMs)
        return if (before != null && once) News.QUIET else News.NEW
    }

    /** It's gone: the same words are news the next time. */
    fun forget(key: String) { seen.remove(key) }

    private companion object {
        const val MAX = 256
        const val AGAIN_MS = 60_000L
    }
}
