package net.prototux.aare.launch

import android.content.ComponentName
import android.content.Context
import android.graphics.Matrix
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings.Secure
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Space
import java.util.concurrent.ConcurrentHashMap
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings

/**
 * The keyboard of the phone apps on the car's screen, without its keys: those are AARE's own, drawn by the car's
 * screen when a field asks for them ([AppField]), and what is tapped there is typed into the app from here.
 *
 * It has no window to see because Android shows none on the car's display while the phone is locked, as it is in a
 * drive: SwiftKey and Gboard answer Waze's search field there, and stay invisible. A keyboard on the phone's screen
 * is no use in the car either.
 *
 * Android has one keyboard for all displays, so this one takes the user's place, by the helper ([PhoneKeyboard]),
 * and gives it back: when the car's apps close, and at once when a field on the phone itself asks for a keyboard.
 */
class CarInputMethod : InputMethodService() {
    /** The field that has the car's keyboard now. */
    private var field: AppField? = null

    private val main = Handler(Looper.getMainLooper())

    /** [giveWay], if it is still a field on the phone that is typed in. */
    private val stillThePhones = Runnable {
        if (currentInputStarted && currentInputEditorInfo?.inputType != EditorInfo.TYPE_NULL && app() == null) giveWay()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        main.removeCallbacks(stillThePhones)
        ask(null, null)
        super.onDestroy()
    }

    /** The car's app this is asked by; null: something on the phone. */
    @Suppress("DEPRECATION") // Context.getDisplay is for windows until Android 12.
    private fun app(): AppField? = window.window?.windowManager?.defaultDisplay?.displayId?.let(apps::get)

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        if (info.inputType != EditorInfo.TYPE_NULL && app() == null) giveWay()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        val app = app() ?: return giveWay()
        // An app laid out anew for another size may have let go of its field, and Android still shows the keyboard: it would type into nothing.
        // There is the connection to the app as a whole then, and none to a field.
        val nothing = info.inputType == EditorInfo.TYPE_NULL && currentInputConnection === currentInputBinding?.connection
        ask(app, if (nothing) null else FieldKeys.of(info.inputType, info.imeOptions))
        currentInputConnection?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        ask(null, null)
    }

    override fun onUpdateCursorAnchorInfo(info: CursorAnchorInfo) {
        field?.cursor = cursorBottom(info.insertionMarkerHorizontal, info.insertionMarkerBottom, info.matrix)
    }

    private fun ask(app: AppField?, keys: FieldKeys?) {
        field?.takeIf { it !== app }?.apply { this.keys = null; cursor = null }
        field = app
        app?.keys = keys
    }

    private fun type(typing: Typing) {
        when (typing) {
            is Typing.Text -> currentInputConnection?.commitText(typing.text, 1)
            // The key rather than an edit: it takes a selection, and an emoji as one.
            Typing.Backspace -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            // The field's own action, or the Enter key where it has none.
            Typing.Enter -> sendKeyChar('\n')
            Typing.Stop -> requestHideSelf(0)
        }
    }

    /** The user's own keyboard takes over, for a field on the phone. */
    private fun giveWay() {
        main.removeCallbacks(stillThePhones)
        // Taken at a touch in the car, this starts before the touch has the focus: for the field the phone had until now.
        val moving = PhoneKeyboard.focusBy - SystemClock.uptimeMillis()
        if (moving > 0) { main.postDelayed(stillThePhones, moving); return }
        val ours = PhoneKeyboard.taken(this)
        // Android ignores this from a keyboard it is just letting go of, as at the end of an app's display. So the user's
        // stays known until the helper has it back ([PhoneKeyboard.giveBack]).
        val asked = Settings(this).phoneKeyboard?.let { runCatching { switchInputMethod(it) }.isSuccess } == true
        // The user's was removed meanwhile, or they chose this one themselves: theirs to say which. Not once the helper has
        // given theirs back: this one may still be asked for a moment then, for an app whose display is going, and Android's
        // own interface crashes when it is to show the list there.
        if (!asked) { if (ours) (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() }
        else if (ours && !PhoneKeyboard.taken(this)) DiagLog.add("keyboard: the phone's own is back, for a field on the phone")
    }

    // Nothing to see, but "shown", so Android says when a field wants a keyboard and when it no longer does.
    override fun onCreateInputView(): View = Space(this)
    override fun onEvaluateInputViewShown(): Boolean { super.onEvaluateInputViewShown(); return true }
    override fun onEvaluateFullscreenMode() = false

    companion object {
        /** The apps on the car's displays, by display. */
        internal val apps = ConcurrentHashMap<Int, AppField>()

        /** Main thread. */
        private var instance: CarInputMethod? = null

        /** Main thread. */
        internal fun type(typing: Typing) { instance?.takeIf { it.field != null }?.type(typing) }

        /** Where a cursor ends, on its display; null for one that isn't known. */
        internal fun cursorBottom(x: Float, bottom: Float, toDisplay: Matrix): Float? {
            if (x.isNaN() || bottom.isNaN()) return null
            return floatArrayOf(x, bottom).also(toDisplay::mapPoints)[1]
        }
    }
}

/** Which keyboard the phone uses: the user's, or [CarInputMethod] while an app is used on the car's screen. Any thread; waits for the helper. */
internal object PhoneKeyboard {
    /** How long a touch in the car may take to have the focus, the keyboard's change included. */
    private const val FOCUS_MS = 1000L

    /** By when ([SystemClock.uptimeMillis]) the car's app has the focus, after the touch AARE's was taken for. */
    @Volatile
    var focusBy = 0L
        private set

    private fun id(context: Context) = ComponentName(context, CarInputMethod::class.java).flattenToShortString()

    private fun now(context: Context): String? = Secure.getString(context.contentResolver, Secure.DEFAULT_INPUT_METHOD)

    /** AARE's is in the place of the user's. */
    fun taken(context: Context): Boolean = now(context) == id(context)

    /** AARE's, from now on. [set]: the helper's [ILaunchHost.inputMethod]. False if it can't be. */
    @Synchronized
    fun take(context: Context, set: (id: String, before: String?) -> Boolean): Boolean {
        if (taken(context)) return true
        val now = now(context)
        Settings(context).phoneKeyboard = now
        focusBy = SystemClock.uptimeMillis() + FOCUS_MS
        return set(id(context), null).also { DiagLog.add(if (it) "keyboard: AARE's for the apps in the car, instead of ${now?.substringBefore('/')}" else "keyboard: AARE's could not be used") }
    }

    /** The user's own again, if AARE's was taken; and AARE's is off, for the phone not to offer it. */
    @Synchronized
    fun giveBack(context: Context, set: (id: String, before: String?) -> Boolean) {
        val settings = Settings(context)
        val before = before(settings.phoneKeyboard, now(context), id(context)) ?: return
        if (!set(id(context), before)) return
        settings.phoneKeyboard = null
        DiagLog.add("keyboard: the phone's own is back")
    }

    /** The keyboard to go back to: the [saved] one, or the one in use [now] if [ours] gave way to it, or the user chose it since. */
    fun before(saved: String?, now: String?, ours: String): String? = if (saved == null) null else now?.takeIf { it.isNotEmpty() && it != ours } ?: saved
}
