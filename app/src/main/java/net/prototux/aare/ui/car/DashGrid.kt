package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.OverMap
import kotlin.math.roundToInt

/** The cards of [plan], each in its place, with the layout editor over them while it is open. */
@Composable
internal fun DashGrid(
    plan: DashPlan,
    knobFocus: DashKnobFocus,
    switching: Boolean,
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    hasContent: (String) -> Boolean,
    ownCards: Map<String, String>,
    /** The map under the cards on the whole screen; null: it is one of them. */
    under: (@Composable () -> Unit)? = null,
    /** Only the map is shown: the app list lies where the cards would be half seen. */
    cardsHidden: Boolean = false,
) {
    val editor = plan.editor
    val geometry = plan.geometry
    val previewing = plan.previewing
    val k = plan.k
    Box(Modifier.fillMaxSize().focusRequester(knobFocus.cards).onFocusChanged { editor?.dashFocused = it.hasFocus }) {
        // All the cards side by side under one parent, keyed by card, the same with or without the
        // editor and from one layout to the next: moving or resizing one, opening the editor or
        // switching layouts doesn't re-create it, so the map card keeps the navigation app's
        // surface. A new layout moves each card from where it was (see morphFrom).
        val seen = HashMap<String, Int>()
        under?.invoke()
        geometry.leaves.forEachIndexed { i, (leaf, rect) ->
            val n = (seen[leaf.cardId] ?: 0) + 1
            seen[leaf.cardId] = n
            val cardKey = "${leaf.cardId}#$n"
            val drawn = under == null || (!cardsHidden && leaf.id != plan.primaryMap)
            if (drawn) key(cardKey) {
                val slotFocus = knobFocus.slot(cardKey)
                // The card's own padding shrinks it inside its slot (smaller with the shelf's preview).
                val card = rect.padded((leaf.padDp * k).roundToInt())
                val placed = DashRect(card.left + plan.ox, card.top + plan.oy, card.width, card.height)
                Box(
                    Modifier.snapTo(placed)
                        .focusRequester(slotFocus)
                        .onFocusChanged { if (it.hasFocus && !previewing) knobFocus.lastFocusedCard = cardKey }
                        .morphFrom(placed, switching).editorDrag(editor, leaf.id)
                        .let { if (under != null) it.holdsTouches() else it },
                ) {
                    val slot: @Composable () -> Unit = {
                        SlotLook(plan, leaf, card, ownCards) {
                            if (leaf.cardId == MESSAGE_SLOT) MessageCard(state, actions, Modifier.fillMaxSize())
                            else SlotCards(plan, leaf, card, state, actions, navMap, hasContent)
                        }
                    }
                    if (under != null) OverMap(slot) else slot()
                    if (editor != null) EditorVeil(editor, leaf, i, card, geometry)
                }
            }
        }
        if (editor != null) CompositionLocalProvider(LocalOwnCards provides ownCards) { EditorOverlay(editor, geometry, plan.ox, plan.pad) }
    }
}

/** Gives a card's [content] what its slot and the layout say about its corners, colours and art. */
@Composable
private fun SlotLook(plan: DashPlan, leaf: DashNode.Leaf, card: DashRect, ownCards: Map<String, String>, content: @Composable () -> Unit) {
    val corner = resolveCardCorner(leaf.cornerDp, plan.shownLayout?.cornerDp)
    val takesColor = cardTakesColor(leaf.cardId)
    val image = rememberCardImage(resolveCardImage(leaf.imageId, plan.shownLayout?.cardImageId)?.takeIf { takesColor })
    val color = if (!takesColor) null else
        resolveCardTint(leaf.colorArgb, plan.shownLayout?.cardColorArgb, ownImage = leaf.imageId?.let(::validCardImageId) == true, hasImage = image != null)
    CompositionLocalProvider(
        LocalDashEditing provides (plan.editor != null),
        LocalDashFit provides plan.fit,
        LocalDashPreviewing provides plan.previewing,
        LocalCardShape provides cardShape(corner, plan.themeRadius),
        // A picture is shaded by the card's colour, or enough for its text to read.
        LocalCardColor provides color,
        LocalCardImage provides image,
        LocalCardChannel provides leaf.channel,
        LocalCardBars provides leaf.barColors,
        LocalCardBorder provides leaf.borderArgb?.takeIf { leaf.borderDp > 0 }?.let { CardBorder(Color(it), (leaf.borderDp * plan.k).dp) },
        LocalCardArt provides (if (leaf.showArt && cardTakesArt(leaf.cardId)) leaf.artOpacity / 100f else 0f),
        LocalCardInset provides cardInsets(corner, card.width, card.height),
        LocalOwnCards provides ownCards,
        content = content,
    )
}

/** What is in one slot: the cards taking turns, the slot's own card or cards, or a note that there is nothing. */
@Composable
private fun SlotCards(
    plan: DashPlan,
    leaf: DashNode.Leaf,
    card: DashRect,
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    hasContent: (String) -> Boolean,
) {
    val turns = plan.turns
    // A strip too low for the full card (a small screen's second card) gets the compact one.
    val compact = if (plan.fit) card.height < 140f else plan.strip && leaf.id != plan.big
    val shown = leaf.cards.filter(hasContent)
    if (turns.isNotEmpty() && leaf.cardId == turns.first()) CardStack(
        turns, turnsByItself(turns),
        current = { state.dashTurnCard?.takeIf { it in turns } ?: turns.first() },
        onCurrent = { state.dashTurnCard = it },
        seconds = state.dashRotateSeconds, modifier = Modifier.fillMaxSize(),
    ) { id, m -> DashSlot(id, primaryMap = false, state, actions, navMap, m, compact = compact) }
    // A saved layout's slot: its card, or those sharing it that have something to show.
    else if (shown.isNotEmpty()) {
        // The art goes by the card showing, not by the slot's first.
        val slot: @Composable (String, Modifier) -> Unit = { id, m ->
            CompositionLocalProvider(LocalCardArt provides (if (leaf.showArt && cardTakesArt(id)) leaf.artOpacity / 100f else 0f)) {
                DashSlot(id, leaf.id == plan.primaryMap, state, actions, navMap, m, compact = compact)
            }
        }
        if (shown.size == 1) slot(shown[0], Modifier.fillMaxSize())
        else CardStack(
            shown, turnsByItself(shown),
            current = { state.dashSlotCards[leaf.id]?.takeIf { it in shown } ?: shown.first() },
            onCurrent = { state.dashSlotCards[leaf.id] = it },
            // Not while editing: the cards would change under the editor's veil.
            seconds = if (plan.editor != null) 0 else leaf.rotateSeconds, modifier = Modifier.fillMaxSize(), card = slot,
        )
    }
    // A calendar kept on screen with nothing today: the coming week's first event, else "No events".
    else if (leaf.cardId == DashCard.CALENDAR.id && state.laterEvents.isNotEmpty())
        Card(Modifier.fillMaxSize()) { CalendarAgendaCard(state.laterEvents, actions::navigateTo, actions::dismissEvent, Modifier.fillMaxSize()) }
    else EmptyCard(leaf.cardId, Modifier.fillMaxSize())
}
