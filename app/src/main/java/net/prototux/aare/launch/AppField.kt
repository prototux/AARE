package net.prototux.aare.launch

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import net.prototux.aare.host.templates.KeyboardMode

/**
 * The text field of an app on the car's screen that wants a keyboard, for the screen to show one. Main thread.
 * The app's display is [detail] times as fine as the car's screen.
 */
internal class AppField(private val detail: Float = 1f) {
    /** The keys it wants; null: no field does now. */
    var keys by mutableStateOf<FieldKeys?>(null)

    /** The lower end of its cursor on the app's display, in pixels; null while it isn't known. */
    var cursor by mutableStateOf<Float?>(null)

    /**
     * So far the app's picture goes up, in pixels of the car's screen, for the cursor to be [margin] above the lowest [covered] of its
     * [height]: Android tells no app about this keyboard, so none makes room by itself.
     */
    fun lift(height: Int, covered: Int, margin: Int): Int {
        val bottom = (cursor ?: return 0) / detail
        return (bottom + margin - (height - covered)).roundToInt().coerceIn(0, covered.coerceAtLeast(0))
    }
}

/** What the Enter key does in a text field. */
internal enum class EnterKey { SEARCH, SEND, GO, NEXT, DONE, NEW_LINE }

/** The keyboard for a text field. */
internal data class FieldKeys(val mode: KeyboardMode, val enter: EnterKey = EnterKey.SEARCH, /** Its text is in Latin letters, whatever the driver's language: an address, a password. */ val latin: Boolean = false) {
    companion object {
        /** As an app describes its field: [EditorInfo.inputType] and [EditorInfo.imeOptions]. */
        fun of(inputType: Int, imeOptions: Int): FieldKeys {
            val kind = inputType and InputType.TYPE_MASK_CLASS
            val variation = if (kind == InputType.TYPE_CLASS_TEXT) inputType and InputType.TYPE_MASK_VARIATION else 0
            val mode = when {
                kind == InputType.TYPE_CLASS_NUMBER -> KeyboardMode.Number
                kind == InputType.TYPE_CLASS_PHONE -> KeyboardMode.Phone
                variation in EMAIL -> KeyboardMode.Email
                variation == InputType.TYPE_TEXT_VARIATION_URI -> KeyboardMode.Web
                else -> KeyboardMode.Text
            }
            val enter = if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EnterKey.NEW_LINE else when (imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_SEARCH -> EnterKey.SEARCH
                EditorInfo.IME_ACTION_SEND -> EnterKey.SEND
                EditorInfo.IME_ACTION_GO -> EnterKey.GO
                EditorInfo.IME_ACTION_NEXT -> EnterKey.NEXT
                EditorInfo.IME_ACTION_DONE -> EnterKey.DONE
                else -> EnterKey.NEW_LINE
            }
            val latin = mode == KeyboardMode.Email || mode == KeyboardMode.Web || variation in PASSWORD || imeOptions and EditorInfo.IME_FLAG_FORCE_ASCII != 0
            return FieldKeys(mode, enter, latin)
        }

        private val EMAIL = setOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        private val PASSWORD = setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
    }
}
