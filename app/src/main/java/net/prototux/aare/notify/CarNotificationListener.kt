package net.prototux.aare.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.AppQuirks
import net.prototux.aare.media.ArtLoader
import net.prototux.aare.permissions.Capability
import java.util.Locale

/** One conversation, from a messaging app's MessagingStyle (or CarExtender) notification. */
class Conversation(
    /** The notification's key. */
    val key: String,
    val packageName: String,
    /** The contact or group name. */
    val title: String,
    /** Oldest first. */
    val messages: List<Line>,
    val icon: Bitmap?,
    val timeMs: Long,
    val markRead: PendingIntent?,
    /** The reply action, with its RemoteInput. */
    val reply: NotificationCompat.Action?,
) {
    /** [fromUser]: written by the phone's owner (a reply), not by the contact. */
    class Line(val sender: String, val text: String, val timeMs: Long, val fromUser: Boolean = false)

    val canReply: Boolean get() = reply?.remoteInputs?.isNotEmpty() == true

    /** What is read aloud: the latest messages, each with its sender. */
    fun spoken(): String = messages.takeLast(MAX_TOGETHER).joinToString(". ") { if (it.sender.isNotEmpty() && it.sender != title) "${it.sender}: ${it.text}" else it.text }
        .let { "$title. $it" }
}

/**
 * Whether a CarExtender conversation is complete enough to show:
 * messages, a participant, a reply intent and a time. A null message body is skipped, not fatal.
 */
internal fun carExtenderUsable(messages: Array<out String?>?, participant: String?, hasReply: Boolean, latestTimestamp: Long): Boolean =
    !messages.isNullOrEmpty() && !participant.isNullOrEmpty() && hasReply && latestTimestamp > 0

/** A voice message (audio/ type) whose audio isn't there (a null or empty data URI). */
internal fun isEmptyAudioMessage(mimeType: String?, dataUri: String?): Boolean =
    mimeType?.startsWith("audio") == true && dataUri.isNullOrEmpty()

/**
 * Messages in the car. Conversations posted as MessagingStyle notifications (what Android Auto
 * reads too) appear as banners on the car screen, with "Read aloud" and "Mark as read", and in
 * each messaging app's screen (see MessagingScreen). Navigation apps' guidance notifications
 * become [guidance], for the dashboard and the instrument cluster.
 *
 * Also what lets the media hub see other apps' media sessions (notification access).
 */
class CarNotificationListener : NotificationListenerService() {
    private var tts: TextToSpeech? = null
    /** So that re-posts aren't shown again. */
    private val seen = SeenMessages()
    private val seenNotices = SeenNotices()
    private val settings by lazy { Settings(this) }
    /** The dialer notification that named [caller]: only its removal clears the name. */
    private var callerKey: String? = null

    override fun onListenerConnected() {
        instance = this
        if (sink != null) markShadeSeen()
        _changes.update { it + 1 }
        refreshGuidance()
    }

    override fun onListenerDisconnected() {
        instance = null
        _guidance.value = null
        // Its removal would not reach us any more.
        callerKey = null
        _caller.value = null
    }

    override fun onDestroy() {
        synchronized(speechLock) {
            tts?.shutdown()
            tts = null
            ttsReady = false
            waitingSpeech.clear()
            pendingUtterances = 0
            abandonSpeechFocus()
        }
        instance = null
        super.onDestroy()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        _changes.update { it + 1 }
        // Read on the phone, or marked read: the car's notification centre lets it go too.
        removed?.invoke(sbn.key)
        seenNotices.forget(sbn.key)
        if (sbn.key == callerKey) { callerKey = null; _caller.value = null }
        if (sbn.key == _guidance.value?.key) refreshGuidance()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        _changes.update { it + 1 }
        // The dialer's call notification names the caller (no call log permission needed for that).
        // Only the dialer's: the car shows this name for the cellular call, so any other app could spoof it.
        if (sbn.notification.category == Notification.CATEGORY_CALL && isDialer(sbn.packageName)) {
            sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }?.let {
                _caller.value = it
                callerKey = sbn.key
            }
            return
        }
        if (sbn.packageName != packageName && PhoneGuidance.isGuidance(sbn)) {
            PhoneGuidance.from(this, sbn)?.let { _guidance.value = it }
            return
        }
        val sink = sink ?: return
        val c = parse(sbn) ?: return onNotice(sbn)
        val news = seen.news(sbn.key, c.messages, carSinceMs)
        val last = news.lastOrNull() ?: return
        // Never one the user wrote either: an auto-reply would otherwise show as from the contact.
        if (last.fromUser) return
        // Several messages can come in one update: one banner and one reading for all of them.
        val readAloud = { speak(spokenTogether(news)) }
        val actions = buildList<Pair<String, () -> Unit>> {
            add(getString(R.string.msg_action_read_aloud) to readAloud)
            if (c.markRead != null) add(getString(R.string.msg_action_mark_read) to { markRead(sbn.key, c.markRead) })
        }
        val app = appName(sbn.packageName)
        val several = news.any { it.sender != last.sender }
        val title = if (!several && last.sender.isNotEmpty() && last.sender != c.title) "${c.title} · ${last.sender}" else c.title.ifEmpty { app }
        val group = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(sbn.notification)?.isGroupConversation == true
        sink(Message(sbn.key, title, shownTogether(news, several), c.icon, actions, group, sbn.packageName, readAloud))
    }

    /** A notification that is no conversation: for the car if its app was picked (MessagesPrefs.noticeApps). */
    private fun onNotice(sbn: StatusBarNotification) {
        val sink = noticeSink ?: return
        val news = noticeNews(sbn) ?: return
        if (news == SeenNotices.News.NONE) return
        val quiet = news == SeenNotices.News.QUIET || AppNotice.importance(sbn, currentRanking) < NotificationManager.IMPORTANCE_DEFAULT
        AppNotice.from(this, sbn, appName(sbn.packageName), quiet) { loadIcon(it, sbn.packageName) }?.let(sink)
    }

    /** What [sbn] is as an [AppNotice], seen from here on; null if it isn't one for the car. */
    private fun noticeNews(sbn: StatusBarNotification): SeenNotices.News? {
        if (!forCar(sbn)) return null
        val n = sbn.notification
        val words = AppNotice.words(n, appName(sbn.packageName)) ?: return null
        return seenNotices.news(sbn.key, words, n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0, System.currentTimeMillis())
    }

    /** Whether its app was picked for the car and it is a notice, not a player's or a download's notification. */
    private fun forCar(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.packageName !in settings.messages.noticeApps) return false
        val progress = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 || n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        return isNotice(n.flags, n.category, progress)
    }

    /** The picked apps' notifications now in the shade, newest first, without their icons. */
    fun notices(): List<AppNotice> =
        runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { forCar(it) && parse(it, withIcon = false) == null }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn -> AppNotice.from(this, sbn, appName(sbn.packageName), quiet = true) { null } }

    private fun appName(pkg: String): String =
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    /**
     * The default dialer, the system one (some phones post the call notification from it), or any app
     * of the system image: on Samsung and some AOSP ROMs a separate in-call UI posts it
     * (com.samsung.android.incallui, com.android.incallui), and no installed app can pass for one.
     */
    private fun isDialer(pkg: String): Boolean = runCatching {
        val telecom = getSystemService(TelecomManager::class.java) ?: return@runCatching false
        if (pkg == telecom.defaultDialerPackage) return@runCatching true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pkg == telecom.systemDialerPackage) return@runCatching true
        val flags = packageManager.getApplicationInfo(pkg, 0).flags
        (flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
    }.getOrDefault(false)

    /**
     * The messages in the shade when a car connects are from before the drive: an app that posts
     * its notification again unchanged must not have them announced, or answered, as new ones.
     */
    private fun markShadeSeen() {
        runCatching { activeNotifications }.getOrNull().orEmpty().forEach { sbn ->
            val c = parse(sbn, withIcon = false)
            if (c != null) seen.news(sbn.key, c.messages, carSinceMs) else noticeNews(sbn)
        }
    }

    /** The conversations currently in the notification shade, newest first; all apps if [packageName] is null. */
    fun conversations(packageName: String? = null): List<Conversation> =
        runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { packageName == null || it.packageName == packageName }
            .mapNotNull { parse(it) }
            .sortedByDescending { it.timeMs }

    fun readAloud(c: Conversation) = speak(c.spoken())

    /**
     * Speaks [text] like a message read aloud (a voice reply's read-back); [onDone] runs on the
     * main thread once it has been spoken, or at once if it couldn't be.
     */
    fun say(text: String, onDone: (() -> Unit)? = null) = speak(text, onDone)

    /**
     * Stops whatever AARE is saying (a voice reply about to listen mustn't hear AARE's own voice,
     * least of all through the car's microphone), and releases the speech focus with it.
     */
    fun stopSpeaking() {
        synchronized(speechLock) {
            waitingSpeech.clear()
            utteranceCallbacks.clear()
            pendingUtterances = 0
            if (ttsReady) runCatching { tts?.stop() }
            abandonSpeechFocus()
        }
    }

    /**
     * Marks the conversation read, with the action of the notification as it is now (apps re-post
     * it, and some cancel the old action's intent), and drops it from the notification centre even
     * if the app keeps its notification up.
     */
    fun markRead(key: String, fallback: PendingIntent) {
        val current = runCatching { activeNotifications }.getOrNull().orEmpty().firstOrNull { it.key == key }
            ?.let {
                actionWith(it.notification, NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)?.actionIntent
                    // Older apps give it only through the notification's CarExtender (see parseCarExtender).
                    ?: runCatching { NotificationCompat.CarExtender(it.notification).unreadConversation?.readPendingIntent }.getOrNull()
            }
        runCatching { (current ?: fallback).send() }.onFailure { Log.w(TAG, "mark as read failed: $it") }
        removed?.invoke(key)
    }

    /** The newest guidance notification still showing, if any. */
    private fun refreshGuidance() {
        _guidance.value = runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.packageName != packageName && PhoneGuidance.isGuidance(it) }
            .maxByOrNull { it.postTime }
            ?.let { PhoneGuidance.from(this, it) }
    }

    /** Sends [text] through the conversation's reply action. False if it has none or it failed. */
    fun reply(c: Conversation, text: String): Boolean {
        val action = c.reply ?: return false
        val inputs = action.remoteInputs?.takeIf { it.isNotEmpty() } ?: return false
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } })
        return runCatching { action.actionIntent?.send(this, 0, intent) }.isSuccess
    }

    /** [withIcon] false: only what the conversation says, without loading its picture. */
    private fun parse(sbn: StatusBarNotification, withIcon: Boolean = true): Conversation? {
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.packageName in AppQuirks.NOT_CONVERSATIONS) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) ?: return parseCarExtender(sbn, withIcon)
        val dropEmptyAudio = sbn.packageName in AppQuirks.DROP_EMPTY_AUDIO_MESSAGES
        val lines = style.messages.mapNotNull { m ->
            // A voice message posted before its audio is attached: skip just that message (the
            // update that has the audio brings it back), not the rest of the conversation.
            if (dropEmptyAudio && isEmptyAudioMessage(m.dataMimeType, m.dataUri?.toString())) return@mapNotNull null
            val text = m.text?.toString() ?: return@mapNotNull null
            // A null sender is the user, per MessagingStyle; some apps name the user instead.
            val p = m.person
            val fromUser = p == null || p === style.user || (p.key != null && p.key == style.user.key) ||
                (p.key == null && p.name != null && p.name.toString() == style.user.name?.toString())
            Conversation.Line(p?.name?.toString() ?: "", text, m.timestamp, fromUser)
        }
        if (lines.isEmpty()) return null
        val title = style.conversationTitle?.toString()
            ?: lines.lastOrNull { it.sender.isNotEmpty() && !it.fromUser }?.sender
            ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        return Conversation(
            key = sbn.key,
            packageName = sbn.packageName,
            title = title,
            messages = lines,
            icon = if (withIcon) (n.getLargeIcon() ?: n.smallIcon)?.let { loadIcon(it, sbn.packageName) } else null,
            timeMs = lines.last().timeMs.takeIf { it > 0 } ?: sbn.postTime,
            markRead = actionWith(n, NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)?.actionIntent,
            reply = actionWith(n, NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                ?: actionsOf(n).firstOrNull { !it.remoteInputs.isNullOrEmpty() },
        )
    }

    /**
     * A conversation from the older CarExtender (UnreadConversation) form, for messaging apps that
     * post no MessagingStyle; it is still read. The messages all come from the
     * one participant, at the conversation's latest time.
     */
    @Suppress("DEPRECATION")
    private fun parseCarExtender(sbn: StatusBarNotification, withIcon: Boolean): Conversation? {
        val n = sbn.notification
        val car = NotificationCompat.CarExtender(n)
        val uc = car.unreadConversation ?: return null
        val participant = uc.participant
        if (!carExtenderUsable(uc.messages, participant, uc.replyPendingIntent != null, uc.latestTimestamp)) return null
        val title = participant.orEmpty()
        val lines = uc.messages.orEmpty().filterNotNull().map { Conversation.Line(title, it, uc.latestTimestamp) }
        if (lines.isEmpty()) return null
        val reply = uc.replyPendingIntent?.let { pi ->
            NotificationCompat.Action.Builder(0, getString(R.string.msg_action_reply), pi)
                .apply { uc.remoteInput?.let { addRemoteInput(it) } }
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .build()
        }
        return Conversation(
            key = sbn.key,
            packageName = sbn.packageName,
            title = title,
            messages = lines,
            icon = if (withIcon) n.getLargeIcon()?.let { loadIcon(it, sbn.packageName) } ?: car.largeIcon ?: n.smallIcon?.let { loadIcon(it, sbn.packageName) } else null,
            timeMs = uc.latestTimestamp,
            markRead = uc.readPendingIntent,
            reply = reply,
        )
    }

    private fun actionWith(n: Notification, semantic: Int): NotificationCompat.Action? =
        actionsOf(n).firstOrNull { it.semanticAction == semantic }

    /**
     * The notification's buttons, then the invisible ones: actions an app publishes for cars only,
     * without a button on the phone. Those come from extras any app can fill in: skipped if unreadable.
     */
    private fun actionsOf(n: Notification): Sequence<NotificationCompat.Action> = sequence {
        for (i in 0 until NotificationCompat.getActionCount(n)) NotificationCompat.getAction(n, i)?.let { yield(it) }
        yieldAll(runCatching { NotificationCompat.getInvisibleActions(n) }.getOrDefault(emptyList()))
    }

    /** Icons are loaded with our identity, so a URI icon must pass the same owner check as media art. */
    private fun loadIcon(icon: Icon, owner: String): Bitmap? = runCatching {
        require(ArtLoader.iconAllowed(this, icon, owner))
        icon.loadDrawable(this)?.toBitmap(96, 96)
    }.getOrNull()

    /**
     * Guards the speech state below: [speak] is called on the main thread (and from whoever asks
     * for a message read aloud), the utterance listener on TextToSpeech's own thread, and both
     * move the pending count and the focus.
     */
    private val speechLock = Any()
    /** Held while something is queued to speak; released once the last utterance finishes (see [speak]). Android 8+. */
    private var speechFocus: AudioFocusRequest? = null
    /** The same, below Android 8, which has no [AudioFocusRequest]: the deprecated focus APIs need the listener back to abandon it. */
    private var speechFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    /** Utterances queued but not yet done, so overlapping messages release focus only once. */
    private var pendingUtterances = 0
    private var utteranceSeq = 0
    /** [tts] finished starting: until then speak() would refuse an utterance, so they wait in [waitingSpeech]. */
    private var ttsReady = false
    /** Text and utterance id asked for while [tts] is still starting. */
    private val waitingSpeech = ArrayList<Pair<String, String>>()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = utteranceDone(utteranceId)
        @Suppress("DEPRECATION")
        override fun onError(utteranceId: String?) = utteranceDone(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = utteranceDone(utteranceId)
    }

    /** Run on the main thread once their utterance is done (see [say]). */
    private val utteranceCallbacks = HashMap<String, () -> Unit>()

    private fun utteranceDone(utteranceId: String?) {
        synchronized(speechLock) {
            utteranceId?.let { utteranceCallbacks.remove(it) }?.let { mainHandler.post(it) }
            pendingUtterances = (pendingUtterances - 1).coerceAtLeast(0)
            if (pendingUtterances == 0) abandonSpeechFocus()
        }
    }

    /**
     * Transient focus that only ducks the car's other audio (AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK):
     * AARE reading a message aloud should lower the music, not pause it, unlike a car app that
     * takes the car's microphone for a reply (full transient focus; see CarRuntime.openMicrophone).
     */
    private fun requestSpeechFocus() {
        if (speechFocus != null || speechFocusListener != null) return
        val am = getSystemService(AudioManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .build()
            if (am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) speechFocus = request
        } else {
            val listener = AudioManager.OnAudioFocusChangeListener { }
            @Suppress("DEPRECATION")
            if (am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                speechFocusListener = listener
        }
    }

    private fun abandonSpeechFocus() {
        synchronized(speechLock) {
            val am = getSystemService(AudioManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) speechFocus?.let { request ->
                speechFocus = null
                runCatching { am?.abandonAudioFocusRequest(request) }
            }
            speechFocusListener?.let { listener ->
                speechFocusListener = null
                @Suppress("DEPRECATION") runCatching { am?.abandonAudioFocus(listener) }
            }
        }
    }

    /**
     * Speaks with the assistant usage, so it reaches the car on the navigation-voice channel (which
     * already asks the car to duck, not pause, the music) rather than the media one, and takes
     * transient "may duck" focus on the phone itself for the same reason.
     */
    private fun speak(text: String, onDone: (() -> Unit)? = null) {
        synchronized(speechLock) {
            requestSpeechFocus()
            pendingUtterances++
            val utteranceId = "aare-tts-${++utteranceSeq}"
            if (onDone != null) utteranceCallbacks[utteranceId] = onDone
            val t = tts
            if (t != null && ttsReady) { say(t, text, utteranceId); return }
            waitingSpeech += text to utteranceId
            // The init callback is posted so it always runs after [tts] is assigned (TextToSpeech may
            // report a failed bind from inside its constructor) and after this lock is released.
            if (t == null) {
                lateinit var engine: TextToSpeech
                engine = TextToSpeech(this) { status -> mainHandler.post { ttsStarted(engine, status) } }
                tts = engine
            }
        }
    }

    /** Hands [text] to the engine; a refused utterance gets no listener callback, so it's done at once. */
    private fun say(t: TextToSpeech, text: String, utteranceId: String) {
        if (t.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), utteranceId) != TextToSpeech.SUCCESS) {
            Log.w(TAG, "text-to-speech refused an utterance")
            utteranceDone(utteranceId)
        }
    }

    private fun ttsStarted(t: TextToSpeech, status: Int) {
        synchronized(speechLock) {
            // A late callback from an engine already shut down (the service destroyed, a failed start).
            if (tts !== t) return
            if (status != TextToSpeech.SUCCESS) {
                // Release what was waiting (and the focus with it); the next message tries a new engine.
                Log.w(TAG, "no text-to-speech")
                tts = null
                t.shutdown()
                waitingSpeech.forEach { (_, id) -> utteranceDone(id) }
                waitingSpeech.clear()
                return
            }
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            t.language = Locale.getDefault()
            t.setOnUtteranceProgressListener(utteranceListener)
            ttsReady = true
            waitingSpeech.forEach { (text, id) -> say(t, text, id) }
            waitingSpeech.clear()
        }
    }

    /** A conversation update for the car screen. */
    class Message(
        val key: String,
        val title: String,
        val text: String,
        val icon: Bitmap?,
        val actions: List<Pair<String, () -> Unit>>,
        val group: Boolean,
        val packageName: String,
        /** Reads the message aloud (through the media stream, so it reaches the car). */
        val readAloud: () -> Unit,
    )

    companion object {
        private const val TAG = "AareNotify"
        @Volatile var instance: CarNotificationListener? = null
            private set

        /** Set by the car session while connected; called on the main thread. */
        @Volatile var sink: ((Message) -> Unit)? = null
            set(value) {
                field = value
                if (value != null) carSinceMs = System.currentTimeMillis()
                // Posted, so it runs before any notification that comes in from now on.
                if (value != null) instance?.run { mainHandler.post { markShadeSeen() } }
            }

        /** The same for the apps picked to show their notifications in the car. */
        @Volatile var noticeSink: ((AppNotice) -> Unit)? = null

        /** When the car connected: a message from before is no news, even in a notification that is. */
        @Volatile private var carSinceMs = 0L

        /** Set by the car session: a conversation (by notification key) was read or went away; main thread. */
        @Volatile var removed: ((String) -> Unit)? = null

        private val _guidance = MutableStateFlow<PhoneGuidance?>(null)
        /** Turn-by-turn from a navigation app running on the phone (Google Maps, Waze…). */
        val guidance: StateFlow<PhoneGuidance?> = _guidance

        /**
         * Access is granted but Android hasn't bound the listener (it can stay unbound after an
         * update): ask for it again. Harmless when it's already connected. Android 6 can't be asked:
         * there, switching the access off and on does it.
         */
        fun rebind(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && instance == null && Capability.NOTIFICATION_LISTENER.granted(context)) {
                runCatching { requestRebind(ComponentName(context, CarNotificationListener::class.java)) }
            }
        }

        private val _caller = MutableStateFlow<String?>(null)
        /** Who is calling or on the line, from the dialer's call notification. */
        val caller: StateFlow<String?> = _caller

        private val _changes = MutableStateFlow(0)
        /** Bumped whenever a notification is posted or removed: the cue to re-read [conversations]. */
        val changes: StateFlow<Int> = _changes
    }
}
