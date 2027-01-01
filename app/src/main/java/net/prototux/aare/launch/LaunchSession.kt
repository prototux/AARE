package net.prototux.aare.launch

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import java.util.concurrent.Executor
import net.prototux.aare.DiagLog

/**
 * What a [LaunchSession] asks of a launched app's helper: [AppLauncher], or a fake in tests. Every
 * call may block on the helper, [connect] for seconds.
 */
interface LaunchHelper {
    fun connect(): Boolean
    /** Whether a helper is bound now. Does not block. */
    val connected: Boolean
    fun start(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String, keepDisplayAwake: Boolean): Int
    fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String): Int
    fun keyboardInCar(inCar: Boolean)
    fun edgeMargin(px: Int)
    /** Whether the app had left its display, and was opened there again. */
    fun resize(surface: Surface, width: Int, height: Int, dpi: Int): Boolean
    fun touch(downTime: Long, eventTime: Long, action: Int, fingers: List<Finger>)
    fun key(eventTime: Long, action: Int, keyCode: Int)
    fun view(uri: String, pkg: String): Boolean
    /**
     * So much of the app's screen, on the right and at the bottom, lies under something else, in pixels: it keeps its
     * controls out of there. For the next start, and now. A phone app, which can't be told so, does nothing with it.
     */
    fun covered(right: Int, bottom: Int) {}
    /** The car's screen has its dark colors or not. For the next start, and now; a phone app has the phone's. */
    fun night(on: Boolean) {}
    /** Types in the field that the app wants a keyboard for ([LaunchedApp.keyboard]). */
    fun type(typing: Typing) {}
    /** Gives up a [connect] that waits, which returns false now, as those after it do. A bound helper stays. Does not block. */
    fun abandonConnect()
    /** Tears the display down, giving the phone its focus back. A helper that hangs keeps this waiting. */
    fun stop()
    /** Lets the helper go, stopped or not. [connect] then binds a new one. */
    fun unbind()
}

/** What a key of AARE's own keyboard does in an app's text field. */
sealed interface Typing {
    data class Text(val text: String) : Typing
    data object Backspace : Typing
    /** Search, go, done: whatever the field says that Enter is. */
    data object Enter : Typing
    /** The keyboard was put away. Not told, the app thinks it still has one, and asks for no other at the next tap. */
    data object Stop : Typing
}

/** A surface with a picture to draw into, as its view measured it. */
internal class Picture(val surface: Surface, val width: Int, val height: Int)

/**
 * One launched app's screen and its helper: everything the screen asks of the helper goes through
 * here and is done later, in the order asked, on [queue]. The car's interface never waits for a
 * helper, which may take seconds to bind and is another process at every call.
 *
 * [queue] is the helper key's ([HelperQueues]), shared with the other screens of that key: this
 * one's [release] is finished before a screen opened after it connects.
 *
 * The steps of a start (connect, start, report) are [send]'s to decide, see [LaunchState]; they
 * run as one piece, so nothing asked meanwhile comes between a connect and its start. Touches
 * waiting for a busy helper are thinned ([TouchQueue]).
 *
 * Called from the main thread, but for [connected] and [helperDied] (any). Answers come back on [main].
 */
internal class LaunchSession(
    private val helper: LaunchHelper,
    private val packageName: String,
    private val queue: Executor,
    private val main: Executor,
    private val send: (LaunchEvent) -> List<LaunchEffect>,
    /** A place the helper did not open. On [main]. */
    private val onDestinationLost: () -> Unit = {},
    /** The helper died while bound. On [main], and not after a [release]: that screen has closed. */
    private val onHelperDied: () -> Unit = {},
    private val log: (String) -> Unit = DiagLog::add,
    /** How long a release waits for the helper to stop its display before it unbinds all the same. */
    private val stopTimeoutMs: Long = STOP_TIMEOUT_MS,
    private val releaseSurface: (Surface) -> Unit = Surface::release,
) {
    private val lock = Any()
    /** The calls not yet made, oldest first. [queue] holds one [next] for each. Guarded by [lock]. */
    private var waiting = emptyList<HelperCall>()
    /** [release] was asked: nothing more is taken. Written under [lock]. */
    @Volatile private var released = false
    /** [letGo] is at work: the helper is still bound, for its stop, and is not to be used. */
    @Volatile private var lettingGo = false
    /** The surface last handed over, to release when the next one replaces it. Only read and written on [queue]. */
    private var held: Surface? = null

    /** Whether a helper is bound now, and not being let go: calls made without one do nothing. */
    val connected: Boolean get() = !released && !lettingGo && helper.connected

    /** The helper died while bound. Any thread. */
    fun helperDied() = main.execute { if (!released) onHelperDied() }

    /**
     * A surface has its picture: the app is started on it ([start], on the worker: the display's
     * id or a [LaunchCode]; [onStarted] hears on [main] whether it did), or gets it as its new one.
     */
    fun surfaceAvailable(
        event: LaunchEvent.SurfaceAvailable,
        picture: Picture,
        dpi: Int,
        start: (LaunchHelper, Picture) -> Int,
        onStarted: (Boolean) -> Unit,
    ) {
        var taken = false
        for (effect in send(event)) when (effect) {
            LaunchEffect.Resize -> { resize(picture, dpi); taken = true }
            is LaunchEffect.SpawnWorker -> {
                handOver(picture) { steps(send(LaunchEvent.WorkerStarted(effect.surface)), picture, start, onStarted) }
                taken = true
            }
            else -> Unit
        }
        // A surface no call takes is let go at once, as [handOver] does with one it could not queue.
        if (!taken) releaseSurface(picture.surface)
    }

    /** The surface changed size: the display follows, if [send] says so. */
    fun surfaceResized(picture: Picture, dpi: Int) {
        if (LaunchEffect.Resize in send(LaunchEvent.SurfaceResized)) resize(picture, dpi) else releaseSurface(picture.surface)
    }

    fun keyboardInCar(inCar: Boolean) {
        post(HelperCall.Step { helper.keyboardInCar(inCar) })
    }

    fun covered(right: Int, bottom: Int) {
        post(HelperCall.Step { helper.covered(right, bottom) })
    }

    fun night(on: Boolean) {
        post(HelperCall.Step { helper.night(on) })
    }

    fun type(typing: Typing) {
        post(HelperCall.Step { helper.type(typing) })
    }

    /**
     * Opens [uri] in the app. The answer goes to [send] on [main], and [onDestinationLost] is told
     * when the place was not opened: after a [release] too, as the place is lost all the same.
     */
    fun view(uri: String) {
        val asked = post(HelperCall.Step { viewed(helper.view(uri, packageName)) })
        if (!asked) viewed(false)
    }

    private fun viewed(opened: Boolean) = main.execute {
        if (LaunchEffect.DestinationLost in send(LaunchEvent.ViewResult(opened))) onDestinationLost()
    }

    fun touch(downTime: Long, eventTime: Long, action: Int, fingers: List<Finger>) {
        input(HelperCall.Touch(downTime, eventTime, action, fingers))
    }

    fun key(eventTime: Long, action: Int, keyCode: Int) {
        input(HelperCall.Key(eventTime, action, keyCode))
    }

    /**
     * Without a helper a touch or a key is dropped now, as it always was, rather than kept for the
     * one being bound: a tap on "Starting" must not land in the app seconds later.
     */
    private fun input(call: HelperCall) {
        if (connected) post(call)
    }

    /**
     * Stops the display and lets the helper go, after everything asked before; what is asked
     * after is dropped. Returns at once. Idempotent.
     *
     * A helper still being bound is given up now rather than in its turn: the connect waiting for
     * it would hold the queue for seconds, and this key's next screen behind it, for nothing.
     */
    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            waiting = waiting + HelperCall.Step(::letGo)
        }
        helper.abandonConnect()
        queue.execute(::next)
    }

    private fun resize(picture: Picture, dpi: Int) {
        handOver(picture) {
            if (helper.resize(picture.surface, picture.width, picture.height, dpi)) log("launched app: $packageName had left the car's screen, opened there again")
        }
    }

    /** Queues [call], which gives the helper [picture]'s surface: the one before it is released then, not earlier. */
    private fun handOver(picture: Picture, call: () -> Unit) {
        val asked = post(HelperCall.Step {
            call()
            hold(picture.surface)
        })
        if (!asked) releaseSurface(picture.surface)
    }

    /** On [queue]. The helper has its own copy of a surface it was given, so ours can go once the next is handed over. */
    private fun hold(surface: Surface) {
        if (held === surface) return
        held?.let(releaseSurface)
        held = surface
    }

    /** Queues [call] behind the others; false when it was dropped, after a [release]. */
    private fun post(call: HelperCall): Boolean {
        synchronized(lock) {
            if (released) return false
            val before = waiting.size
            waiting = TouchQueue.add(waiting, call)
            // It took the place of a touch that has its turn on the queue already.
            if (waiting.size == before) return true
        }
        queue.execute(::next)
        return true
    }

    /** On [queue]: makes the oldest call waiting. */
    private fun next() {
        val call = synchronized(lock) { waiting.first().also { waiting = waiting.drop(1) } }
        when (call) {
            is HelperCall.Touch -> helper.touch(call.downTime, call.eventTime, call.action, call.fingers)
            is HelperCall.Key -> helper.key(call.eventTime, call.action, call.keyCode)
            is HelperCall.Step -> call.run()
        }
    }

    /** On [queue]: connects and starts as [send] says, each answer bringing the next step. */
    private fun steps(effects: List<LaunchEffect>, picture: Picture, start: (LaunchHelper, Picture) -> Int, onStarted: (Boolean) -> Unit) {
        for (effect in effects) when (effect) {
            is LaunchEffect.Connect ->
                steps(send(LaunchEvent.ConnectResult(effect.surface, helper.connect())), picture, start, onStarted)
            is LaunchEffect.Start ->
                steps(send(LaunchEvent.StartResult(effect.surface, start(helper, picture))), picture, start, onStarted)
            // The surface went meanwhile (a drive): the helper goes, and the next surface binds a new one.
            LaunchEffect.Release -> letGo()
            is LaunchEffect.Report -> main.execute { report(effect, onStarted) }
            else -> Unit
        }
    }

    private fun report(effect: LaunchEffect.Report, onStarted: (Boolean) -> Unit) {
        for (told in send(LaunchEvent.StartReported(effect.surface, effect.id))) when (told) {
            is LaunchEffect.Log -> log("launched app: $packageName not started (${told.reason.name.lowercase()})")
            is LaunchEffect.Result -> onStarted(told.started)
            else -> Unit
        }
    }

    /**
     * On [queue]: stop, so the phone gets its focus back, then unbind. A helper that does not
     * answer the stop is waited for [stopTimeoutMs] and unbound all the same, which ends its
     * process and the call with it: the queue's next screen must not wait for ever. Meanwhile
     * the screen has no helper ([connected]), as a touch or Back is not for one on its way out.
     */
    private fun letGo() {
        lettingGo = true
        try {
            if (helper.connected) {
                val stop = Thread({ helper.stop() }, "aare-launch-stop").apply { isDaemon = true }
                stop.start()
                stop.join(stopTimeoutMs)
            }
            helper.unbind()
        } finally {
            lettingGo = false
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 3_000L

        /**
         * The session of [packageName]'s screen, with a [helper] of its own under [key], told what to do when that
         * dies: an [AppLauncher] unless said otherwise. [onHelperDied] is told on the main thread when the helper dies while
         * bound, until the release: the display is gone, and the next surface binds a new one.
         */
        fun open(
            context: Context,
            key: String,
            packageName: String,
            send: (LaunchEvent) -> List<LaunchEffect>,
            onHelperDied: () -> Unit,
            onDestinationLost: () -> Unit = {},
            helper: (onDeath: () -> Unit) -> LaunchHelper = { AppLauncher(context, key, onDeath = it) },
        ): LaunchSession {
            val handler = Handler(Looper.getMainLooper())
            lateinit var session: LaunchSession
            session = LaunchSession(helper { session.helperDied() }, packageName, HelperQueues.shared.of(key), Executor { handler.post(it) }, send, onDestinationLost, onHelperDied)
            return session
        }
    }
}
