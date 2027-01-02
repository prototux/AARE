package net.prototux.aare.car

import net.prototux.aare.R
import net.prototux.aare.notify.AppNotice
import net.prototux.aare.notify.CarNotificationListener

/** The phone's message notifications during a [CarSession]: on the car screen, read aloud, and answered while driving. */
internal class SessionMessages(shared: SessionShared, private val drivingMode: DrivingMode) : SessionPart(shared) {

    /** This session's CarNotificationListener.sink: a field, so teardown can tell it from a newer session's. */
    private val notificationSink: (CarNotificationListener.Message) -> Unit = { m ->
        // An app muted for the car doesn't answer in the driver's name either.
        if (autoReplies(m.packageName, settings.messages.mutedMessageApps, doNotDisturb())) drivingMode.onMessage(m.key, m.group)
        if (showsMessage(m.packageName, m.group, settings.messages.groupMessages, settings.messages.mutedMessageApps)) {
            val open = runtime.opener(m.packageName)
            runtime.remember(m.title, m.text, m.icon, m.actions, source = m.key, open = open)
            if (announces()) {
                if (settings.messages.messageBanners) runtime.notice(m.title, m.text, m.icon, 10_000, m.actions, message = true, source = m.key, open = open)
                if (settings.messages.readMessagesAloud) m.readAloud()
            }
        }
    }

    /** The same for the apps the user picked: never answered, and their words show while driving too, like a car app's. */
    private val noticeSink: (AppNotice) -> Unit = { n ->
        val open = runtime.opener(n.packageName)
        val actions = buildList<Pair<String, () -> Unit>> {
            n.buttons.forEach { b -> add(b.label to { if (!b.press()) runtime.notice(n.title, context.getString(R.string.notice_button_failed)) }) }
            if (size < AppNotice.MAX_BUTTONS) add(context.getString(R.string.msg_action_read_aloud) to { CarNotificationListener.instance?.say("${n.title}. ${n.text}") })
        }
        // One entry for each notification: a changed one takes the place of what it said before.
        runtime.forget(n.key)
        runtime.remember(n.title, n.text, n.icon, actions, source = n.key, open = open, message = false)
        if (!n.quiet && announces()) runtime.notice(n.title, n.text, n.icon, 10_000, actions, source = n.key, open = open)
    }

    private fun announces() = announcesMessages(doNotDisturb())

    private fun doNotDisturb(): Int? = context.getSystemService(android.app.NotificationManager::class.java)?.currentInterruptionFilter

    fun start() {
        // Before the other one: setting that has the listener look through the shade, for both.
        CarNotificationListener.noticeSink = noticeSink
        CarNotificationListener.sink = notificationSink
        CarNotificationListener.removed = { key -> runtime.forget(key) }
    }

    fun stop() {
        if (CarNotificationListener.noticeSink === noticeSink) CarNotificationListener.noticeSink = null
        // Only this session's: a newer session's sink stays (removed is set and cleared with it).
        if (CarNotificationListener.sink === notificationSink) {
            CarNotificationListener.sink = null
            CarNotificationListener.removed = null
        }
    }
}

/**
 * Whether a message from [packageName] gets the driving auto-reply: not from an app [muted] for the car, and not while
 * the phone's Do Not Disturb ([filter]) keeps the message from the driver too ([announcesMessages]).
 */
internal fun autoReplies(packageName: String, muted: Set<String>, filter: Int?) = packageName !in muted && announcesMessages(filter)

/** Whether a message from [packageName] reaches the car screen: its app isn't [muted], and [groups] lets a [group]'s through. */
internal fun showsMessage(packageName: String, group: Boolean, groups: Boolean, muted: Set<String>) = packageName !in muted && (!group || groups)

/**
 * Whether a message may pop up in the car and be read aloud, by the phone's Do Not Disturb
 * ([filter], NotificationManager's): not in "Total silence" or "Alarms only", where the phone stays
 * silent too. "Priority only" lets them through: it is what AARE's own Do Not Disturb sets.
 */
internal fun announcesMessages(filter: Int?): Boolean =
    filter != android.app.NotificationManager.INTERRUPTION_FILTER_NONE && filter != android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS
