package net.prototux.aare.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.R

/** Messages in the car, and answering them. */
class MessagesPrefs internal constructor(private val prefs: SharedPreferences, private val context: Context) {
    /** Show incoming messages as banners on the car screen. */
    var messageBanners: Boolean by prefs.boolean("message_banners", true)

    /** Also show messages from group conversations. */
    var groupMessages: Boolean by prefs.boolean("group_messages", true)

    /** Messaging apps (packages) whose messages don't show in the car. */
    var mutedMessageApps: Set<String> by prefs.texts("muted_message_apps")

    /** Other apps (packages) whose notifications show in the car too: none until the user picks them. */
    var noticeApps: Set<String> by prefs.texts("notice_apps")

    /** Read incoming messages aloud as they arrive. */
    var readMessagesAloud: Boolean by prefs.boolean("read_messages", false)

    /**
     * Reply to a message by voice from the car screen, while driving too (notify/VoiceDictation):
     * the phone's speech recognizer listens (the car's microphone with [SoundPrefs.carMicForPhoneApps] on),
     * the text is read back and sent on Send or a spoken "yes". Off by default.
     */
    var voiceReply: Boolean by prefs.boolean("voice_reply", false)

    /** Answer people who write while connected, once per conversation per drive. */
    var autoReply: Boolean by prefs.boolean("auto_reply", false)

    /** The default is resolved on read and never stored, so it follows the phone's language. */
    var autoReplyText: String
        get() = prefs.getString("auto_reply_text", null)?.takeIf { it.isNotBlank() } ?: context.getString(R.string.msg_autoreply_default)
        set(v) = prefs.edit { putString("auto_reply_text", v) }

    /** Do Not Disturb (priority only) while connected to the car. */
    var dndWhileDriving: Boolean by prefs.boolean("dnd_driving", false)
}
