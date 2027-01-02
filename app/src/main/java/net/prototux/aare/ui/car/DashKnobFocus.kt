package net.prototux.aare.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/** The cards' knob focus, for giving it back after the layout shelf. */
internal class DashKnobFocus {
    val cards = FocusRequester()
    private val slots = HashMap<String, FocusRequester>()
    var lastFocusedCard by mutableStateOf<String?>(null)
    var wasPreviewing by mutableStateOf(false)

    /** Focuses the card it was on last, false if that one is gone or refuses. */
    fun restore(): Boolean = lastFocusedCard?.let { slots[it] }?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true

    /** The focus requester of the card [cardKey], known here while the card is on screen. */
    @Composable
    fun slot(cardKey: String): FocusRequester {
        val slotFocus = remember { FocusRequester() }
        DisposableEffect(cardKey) {
            slots[cardKey] = slotFocus
            onDispose { if (slots[cardKey] === slotFocus) slots.remove(cardKey) }
        }
        return slotFocus
    }
}

/** The shelf closing: the knob goes back to the card it was on (or into the cards). */
@Composable
internal fun rememberDashKnobFocus(state: CarUiState, previewing: Boolean): DashKnobFocus {
    val focus = remember { DashKnobFocus() }
    LaunchedEffect(previewing) {
        // Not when a ringing call closed it: the knob is on its buttons.
        if (focus.wasPreviewing && !previewing && state.call?.ringing != true && !state.editingLayout && state.screen == CarScreen.Dashboard && CarFocusVisibility.keyInput) {
            withFrameNanos { }
            if (!state.editingLayout && state.screen == CarScreen.Dashboard && state.call?.ringing != true) {
                if (!focus.restore()) runCatching { focus.cards.requestFocus() }
            }
        }
        focus.wasPreviewing = previewing
    }
    return focus
}
