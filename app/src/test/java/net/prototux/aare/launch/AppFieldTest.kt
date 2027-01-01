package net.prototux.aare.launch

import android.view.inputmethod.EditorInfo
import net.prototux.aare.host.templates.KeyboardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFieldTest {
    private fun mode(inputType: Int) = FieldKeys.of(inputType, 0).mode
    private fun enter(imeOptions: Int) = FieldKeys.of(EditorInfo.TYPE_CLASS_TEXT, imeOptions).enter

    @Test
    fun eachFieldGetsItsKeys() {
        // What Google Maps' search asks with, and Waze's: text with suggestions, one line of it.
        assertEquals(FieldKeys(KeyboardMode.Text, EnterKey.SEARCH), FieldKeys.of(2621552, EditorInfo.IME_ACTION_SEARCH))
        assertEquals(FieldKeys(KeyboardMode.Text, EnterKey.SEARCH), FieldKeys.of(0x208001, 0x2000003))
        assertEquals(KeyboardMode.Text, mode(0))
        assertEquals(KeyboardMode.Email, mode(EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertEquals(KeyboardMode.Email, mode(EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
        assertEquals(KeyboardMode.Web, mode(EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_URI))
        assertEquals(KeyboardMode.Number, mode(EditorInfo.TYPE_CLASS_NUMBER or EditorInfo.TYPE_NUMBER_FLAG_DECIMAL))
        assertEquals(KeyboardMode.Phone, mode(EditorInfo.TYPE_CLASS_PHONE))
        // A number's variation 0x10 is its password, and no address.
        assertEquals(KeyboardMode.Number, mode(EditorInfo.TYPE_CLASS_NUMBER or EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD))
    }

    @Test
    fun enterDoesWhatTheFieldSays() {
        assertEquals(EnterKey.SEND, enter(EditorInfo.IME_ACTION_SEND))
        assertEquals(EnterKey.GO, enter(EditorInfo.IME_ACTION_GO))
        assertEquals(EnterKey.NEXT, enter(EditorInfo.IME_ACTION_NEXT))
        assertEquals(EnterKey.DONE, enter(EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI))
        assertEquals(EnterKey.NEW_LINE, enter(EditorInfo.IME_ACTION_UNSPECIFIED))
        // A chat that sends with a button of its own.
        assertEquals(EnterKey.NEW_LINE, enter(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
    }

    @Test
    fun addressesAndPasswordsAreInLatinLetters() {
        fun latin(variation: Int, options: Int = 0) = FieldKeys.of(EditorInfo.TYPE_CLASS_TEXT or variation, options).latin
        assertTrue(latin(EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertTrue(latin(EditorInfo.TYPE_TEXT_VARIATION_URI))
        assertTrue(latin(EditorInfo.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(latin(EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(latin(0, EditorInfo.IME_FLAG_FORCE_ASCII))
        assertFalse(latin(EditorInfo.TYPE_TEXT_VARIATION_PERSON_NAME))
        assertFalse(latin(0))
    }

    @Test
    fun aFieldBehindTheKeysGoesUp() {
        val field = AppField()
        // Not before the app has said where its cursor is.
        assertEquals(0, field.lift(height = 1000, covered = 450, margin = 24))
        field.cursor = 80f
        assertEquals(0, field.lift(1000, 450, 24))
        field.cursor = 900f
        assertEquals(374, field.lift(1000, 450, 24))
        // Never more than what the keys cover: past that there is nothing of the app.
        field.cursor = 1200f
        assertEquals(450, field.lift(1000, 450, 24))
        assertEquals(0, field.lift(1000, 0, 24))
    }

    @Test
    fun aMapDrawnFinerGoesUpAsFar() {
        val field = AppField(detail = 2f)
        field.cursor = 1800f
        assertEquals(374, field.lift(height = 1000, covered = 450, margin = 24))
    }

    @Test
    fun thePhoneGetsTheUsersKeyboardBack() {
        val ours = "net.prototux.aare/.launch.CarInputMethod"
        assertEquals("a/.A", PhoneKeyboard.before(saved = "a/.A", now = ours, ours = ours))
        // It gave way by itself, or the user chose another while the car's apps were open.
        assertEquals("a/.A", PhoneKeyboard.before("a/.A", "a/.A", ours))
        assertEquals("b/.B", PhoneKeyboard.before("a/.A", "b/.B", ours))
        assertEquals("a/.A", PhoneKeyboard.before("a/.A", null, ours))
        // Never taken: whatever is in use is the user's.
        assertEquals(null, PhoneKeyboard.before(null, "a/.A", ours))
        assertEquals(null, PhoneKeyboard.before(null, ours, ours))
    }
}
