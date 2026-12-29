package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.buttonColors
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.onePane

/*
 * The control panel behind the bell, with two tabs: buttons for the car, the phone, AARE and the home, and
 * the notifications. Which buttons, and their order, is the user's choice. A new one is an
 * entry of PanelButton and what it does (host/PanelControls.kt).
 */

/** The panel's tabs. */
enum class PanelTab(@StringRes val label: Int, val icon: ImageVector) {
    CONTROLS(R.string.panel_tab_controls, Icons.Rounded.Tune), NOTIFICATIONS(R.string.notif_title, Icons.Rounded.Notifications)
}

/** What a button of the panel is for. */
enum class PanelGroup(@StringRes val label: Int) {
    CAR(R.string.panel_group_car), PHONE(R.string.panel_group_phone), AARE(R.string.app_name), HOME(R.string.home_app_label)
}

/** The buttons the panel can have, besides one for each of the user's home actions ([HOME_BUTTON]). */
enum class PanelButton(
    /** Stored in the settings: never change it once released. */
    val id: String,
    val group: PanelGroup, @StringRes val label: Int, val icon: ImageVector,
) {
    WARM_UP("warm_up", PanelGroup.CAR, R.string.panel_warm_up, WarmCarBattery),
    CAR_SCREEN("car_screen", PanelGroup.CAR, R.string.dash_menu_exit_to_car, Icons.Rounded.DirectionsCar),
    CAR_DATA("car_data", PanelGroup.CAR, R.string.car_data_app_label, Icons.Rounded.Speed),
    RINGER("ringer", PanelGroup.PHONE, R.string.panel_ringer, Icons.AutoMirrored.Rounded.VolumeUp),
    DO_NOT_DISTURB("dnd", PanelGroup.PHONE, R.string.panel_dnd, Icons.Rounded.DoNotDisturbOn),
    FLASHLIGHT("flashlight", PanelGroup.PHONE, R.string.panel_flashlight, Icons.Rounded.FlashlightOn),
    COLORS("colors", PanelGroup.AARE, R.string.setup_choice_colors, Icons.Rounded.Contrast),
    READ_ALOUD("read_aloud", PanelGroup.AARE, R.string.panel_read_aloud, Icons.Rounded.RecordVoiceOver),
    BANNERS("banners", PanelGroup.AARE, R.string.panel_banners, Icons.Rounded.Sms),
    APPS_BESIDE("apps_beside", PanelGroup.AARE, R.string.panel_apps_beside, Icons.Rounded.SpaceDashboard),
    PASSENGER("passenger", PanelGroup.AARE, R.string.panel_passenger, Icons.Rounded.Person),
    SETTINGS("settings", PanelGroup.AARE, R.string.setup_app_entry_settings, Icons.Rounded.Settings);

    companion object {
        fun byId(id: String): PanelButton? = entries.firstOrNull { it.id == id }

        /** Until the user chooses: each only shows where it can do something. */
        val DEFAULT = listOf(WARM_UP, CAR_SCREEN, RINGER, DO_NOT_DISTURB, COLORS, READ_ALOUD, BANNERS, SETTINGS)
    }
}

/** What the id of a home action's button starts with; its own follows. */
internal const val HOME_BUTTON = "home:"

/**
 * The panel's buttons by id, in order: the ones [chosen], or else the usual ones and the [home] actions
 * marked for the dashboard's card. Without those of actions that are gone.
 */
internal fun panelOrder(chosen: List<String>?, home: List<HomeButton>): List<String> =
    (chosen ?: (PanelButton.DEFAULT.map { it.id } + home.filter { it.onCard }.map { HOME_BUTTON + it.id }))
        .filter { id -> PanelButton.byId(id) != null || home.any { HOME_BUTTON + it.id == id } }.distinct()

/** What to keep of the user's [order]: null for the usual one, so that it goes on getting what is new in it. */
internal fun panelChoice(order: List<String>, home: List<HomeButton>): List<String>? = order.takeIf { it != panelOrder(null, home) }

/** A button of the panel as it is now. */
@Immutable
internal class PanelTile(
    val id: String, val label: String, val icon: ImageVector,
    /** Switched on or off; null for one that does something, or goes through more than two ways. */
    val on: Boolean? = null,
    /** What it stands at, in a word. */
    val value: String? = null,
    /** At work: a tap does nothing until it is done. */
    val busy: Boolean = false,
    /** A home action that asks first. */
    val asks: HomeButton? = null,
    val run: () -> Unit,
)

/**
 * The panel over the screen while [CarUiState.panelOpen], up from the bar whose bell opens it: the map
 * goes on above it. A tap beside it, its line, Back or the bell again put it away, and so does going
 * to another screen.
 */
@Composable
internal fun ControlPanel(ui: CarUiState, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    // The panel is never seen through, or its buttons and the cards under it could be read at once: only the dark over
    // the rest of the screen fades. It comes out from behind the bar, so it is cut off there and never lies on it.
    AnimatedVisibility(ui.panelOpen, modifier.padding(LocalBarRoom.current).fillMaxSize().clipToBounds(), enter = EnterTransition.None, exit = ExitTransition.None) {
        BackHandler { ui.panelOpen = false }
        val theme = LocalCarTheme.current
        // A bar that floats by itself has a gap around it, and so has this.
        val gap = if (ui.layout.floats && !theme.onePane) LocalCarDimens.current.gutter else 0.dp
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().animateEnterExit(fadeIn(tween(240)), fadeOut(tween(PANEL_DOWN_MS))).background(Color.Black.copy(alpha = 0.4f)).pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown().consume(); ui.panelOpen = false }
            })
            val across = maxWidth <= PANEL_WIDTH * 1.4f
            // The knob is on the panel while it is up, also after what it was on is gone.
            val entry = remember { FocusRequester() }
            var inside by remember { mutableStateOf(false) }
            val inputMode = LocalInputModeManager.current.inputMode
            LaunchedEffect(inputMode, inside) { if (!inside) { withFrameNanos { }; runCatching { entry.requestFocus() } } }
            val shape = MaterialTheme.shapes.large.let { if (gap > 0.dp) it else it.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)) }
            Column(
                Modifier.align(if (across) Alignment.BottomCenter else if (bellAtEnd(ui)) Alignment.BottomEnd else Alignment.BottomStart)
                    .padding(horizontal = gap).then(if (across) Modifier.fillMaxWidth() else Modifier.width(PANEL_WIDTH))
                    .heightIn(max = maxHeight * if (across) 0.84f else 1f)
                    .animateEnterExit(slideInVertically(spring(stiffness = GLIDE, visibilityThreshold = IntOffset.VisibilityThreshold)) { it },
                        slideOutVertically(tween(PANEL_DOWN_MS, easing = FastOutLinearInEasing)) { it })
                    .clip(shape).background(MaterialTheme.colorScheme.background).carBackdrop()
                    // Between its buttons it is no way out.
                    .pointerInput(Unit) { }
                    .onFocusChanged { inside = it.hasFocus }.focusRequester(entry)
                    // Turned or tilted past its ends it goes nowhere: Back or the line close it. A call's own request gets through.
                    .focusProperties { onExit = { if (requestedFocusDirection != FocusDirection.Enter) cancelFocusChange() } }
                    .rotaryArea(floating = true),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PanelLine { ui.panelOpen = false }
                content(Modifier.fillMaxWidth())
            }
        }
    }
}

/** The bell is at the right end of the screen: across from the driver on a bar along the bottom, else on the side bar. */
private fun bellAtEnd(ui: CarUiState): Boolean = if (ui.layout == CarLayout.TASKBAR && !ui.railBottom) ui.railOnRight else !ui.driverOnRight

/**
 * How stiff the springs are that move the panel and what is in it: about a quarter of a second, off gently. What starts
 * at full speed is halfway there in its first picture on the car's screen, and seems to jump.
 */
private const val GLIDE = 400f
private const val PANEL_DOWN_MS = 200

/** On a wide screen the panel doesn't take all of it. */
private val PANEL_WIDTH = 720.dp

/**
 * The panel's two tabs and the one that is open: the user's buttons ([tiles]), or the notifications. Both are as
 * high, so that nothing moves under the finger from one to the other. [onEdit] chooses the buttons; null: not now.
 */
@Composable
internal fun PanelContent(ui: CarUiState, actions: CarActions, tiles: List<PanelTile>, modifier: Modifier, onEdit: (() -> Unit)?) {
    val removed = rememberRemoved(ui)
    // A home action's question.
    val asked = remember { mutableStateOf<HomeButton?>(null) }
    BoxWithConstraints(modifier) {
        val perRow = ((maxWidth - SIDES * 2) / TILE_WIDTH).toInt().coerceIn(2, 6)
        val rows = (tiles.size + perRow - 1) / perRow
        val page = maxOf(tileHeight() * rows + TILE_GAP * (rows - 1), PAGE_HEIGHT) + PAGE_END
        Column {
            Row(Modifier.fillMaxWidth().padding(start = SIDES, end = SIDES - 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelTabs(ui.panelTab, ui.unseen, Modifier.weight(1f)) { ui.panelTab = it }
                Spacer(Modifier.width(8.dp))
                // What there is to do with all of the tab. Its place stays, so that the tabs do too.
                Box(Modifier.size(LocalCarDimens.current.touchTarget)) {
                    val here = when (ui.panelTab) { PanelTab.CONTROLS -> onEdit != null; PanelTab.NOTIFICATIONS -> ui.history.isNotEmpty() }
                    AnimatedContent(ui.panelTab.takeIf { here }, transitionSpec = { fadeIn(tween(120, delayMillis = 90)) togetherWith fadeOut(tween(90)) }, label = "tab's action") { tab ->
                        when (tab) {
                            PanelTab.CONTROLS -> TabAction(Icons.Rounded.Edit, stringResource(R.string.panel_edit)) { onEdit?.invoke() }
                            PanelTab.NOTIFICATIONS -> TabAction(Icons.Rounded.DeleteSweep, stringResource(R.string.notif_clear_all), removed::all)
                            null -> Spacer(Modifier.fillMaxSize())
                        }
                    }
                }
            }
            // Side by side like their tabs, so one page is never seen through the other.
            AnimatedContent(ui.panelTab, Modifier.fillMaxWidth().weight(1f, fill = false).height(page), transitionSpec = {
                val towards = if (targetState > initialState) SlideDirection.Start else SlideDirection.End
                val glide = spring(stiffness = GLIDE, visibilityThreshold = IntOffset.VisibilityThreshold)
                slideIntoContainer(towards, glide) togetherWith slideOutOfContainer(towards, glide)
            }, label = "tab") { tab ->
                when (tab) {
                    PanelTab.CONTROLS -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = SIDES, end = SIDES, bottom = PAGE_END)) {
                        PanelTiles(tiles, perRow) { tile -> if (tile.asks != null) asked.value = tile.asks else tile.run() }
                    }
                    PanelTab.NOTIFICATIONS -> Notifications(ui, removed, Modifier.fillMaxSize())
                }
            }
        }
        ConfirmOverlay(asked, actions, Modifier.matchParentSize())
    }
}

/** At least so much of a tab, or a few buttons would leave the notifications no room. */
private val PAGE_HEIGHT = 300.dp
private val PAGE_END = 16.dp

/** [unseen] notifications are counted on their tab while the other one is open. */
@Composable
private fun PanelTabs(open: PanelTab, unseen: Int, modifier: Modifier, onOpen: (PanelTab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val (bg, fg) = buttonColors(solid = true, scheme.primaryContainer, scheme.onPrimaryContainer)
    // One light for all of the tabs, which goes over to the open one along with its page.
    val at = animateFloatAsState(open.ordinal.toFloat(), spring(stiffness = GLIDE, visibilityThreshold = 0.001f), label = "tab")
    val count = unseen.takeIf { open != PanelTab.NOTIFICATIONS } ?: 0
    Box(modifier.height(LocalCarDimens.current.touchTarget).clip(MaterialTheme.shapes.large).background(scheme.surfaceContainer).padding(4.dp)) {
        // The words twice, on the light in its own color and beside it in theirs: each letter can be read while the light passes.
        TabLabels(count, scheme.onSurfaceVariant, Modifier.drawWithContent { lit(at.value) { clipRect(it.left, it.top, it.right, it.bottom, ClipOp.Difference) { this@drawWithContent.drawContent() } } })
        TabLabels(count, fg, Modifier.drawWithContent {
            lit(at.value) {
                translate(it.left) { drawOutline(shape.createOutline(it.size, layoutDirection, this), bg) }
                clipRect(it.left, it.top, it.right, it.bottom) { this@drawWithContent.drawContent() }
            }
        })
        Row(Modifier.fillMaxSize().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TAB_GAP)) {
            PanelTab.entries.forEach { tab ->
                val label = stringResource(tab.label)
                Box(Modifier.weight(1f).fillMaxHeight().clip(shape).carClickable(shape) { onOpen(tab) }
                    .semantics { role = Role.Tab; selected = tab == open; contentDescription = if (tab == PanelTab.NOTIFICATIONS && count > 0) "$label, $count" else label })
            }
        }
    }
}

/** Where the light is that is [at] a tab, or on its way between two. */
private inline fun DrawScope.lit(at: Float, draw: (Rect) -> Unit) {
    val gap = TAB_GAP.toPx()
    val width = (size.width + gap) / PanelTab.entries.size - gap
    val left = at * (width + gap)
    draw(Rect(Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width - left else left, 0f), Size(width, size.height)))
}

/** The tabs' icons and words, only to be seen: what is touched and read out lies over them. */
@Composable
private fun TabLabels(unseen: Int, ink: Color, modifier: Modifier) {
    Row(modifier.fillMaxSize().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(TAB_GAP)) {
        PanelTab.entries.forEach { tab ->
            Row(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                ButtonIcon(tab.icon, null, tint = ink, modifier = Modifier.size(24.dp))
                ButtonText(stringResource(tab.label), MaterialTheme.typography.titleSmall, ink, Modifier.weight(1f, fill = false))
                if (tab == PanelTab.NOTIFICATIONS && unseen > 0) UnseenBadge(unseen)
            }
        }
    }
}

private val TAB_GAP = 4.dp

@Composable
private fun TabAction(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.fillMaxSize().clip(CircleShape).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        ButtonIcon(icon, label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(ICON))
    }

/** [tiles] side by side, [perRow] of them. */
@Composable
private fun PanelTiles(tiles: List<PanelTile>, perRow: Int, onTap: (PanelTile) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                row.forEach { tile -> Tile(tile, Modifier.weight(1f)) { onTap(tile) } }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun tileHeight(): Dp = LocalCarDimens.current.touchTarget * 1.42f

@Composable
private fun Tile(tile: PanelTile, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val lit = buttonColors(solid = true, scheme.primaryContainer, scheme.onPrimaryContainer)
    val (bg, fg) = when {
        tile.on == true -> lit
        else -> scheme.surfaceContainer to scheme.onSurface
    }
    val fill by animateColorAsState(bg, tween(160), label = "tile")
    val ink by animateColorAsState(fg, tween(160), label = "tile ink")
    Column(
        modifier.height(tileHeight()).clip(shape).background(fill)
            .carClickable(shape, enabled = !tile.busy, onClick = onClick)
            .semantics { tile.on?.let { toggleableState = ToggleableState(it) } }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (tile.busy) CircularProgressIndicator(Modifier.size(ICON), color = ink, strokeWidth = 3.dp)
            else ButtonIcon(tile.icon, null, tint = ink, modifier = Modifier.size(ICON))
            Spacer(Modifier.weight(1f))
            tile.value?.let { ButtonText(it, MaterialTheme.typography.labelLarge, ink) }
        }
        ButtonText(tile.label, MaterialTheme.typography.titleSmall, ink, maxLines = 2)
    }
}

private val ICON = 28.dp
private val TILE_GAP = 10.dp

/** A tile is at least about this wide. */
private val TILE_WIDTH = 168.dp

/**
 * Chooses the panel's buttons and their [order], in the panel itself and on the phone. [note] says what
 * one of them needs that isn't there now. [home]: the user's home actions. [title]: over it, if nothing else says what it is.
 */
@Composable
internal fun PanelButtonsEditor(order: List<String>, home: List<HomeButton>, rowHeight: Dp, note: @Composable (PanelButton) -> String?, title: String? = null, onChange: (List<String>) -> Unit) {
    // By what they are for; the shown ones come first in their own order, with the word for it beside them.
    val all = PanelButton.entries.map { it.id } + home.map { HOME_BUTTON + it.id }
    OrderEditor(title, stringResource(R.string.panel_buttons_hint), order, all, rowHeight, onChange) { id ->
        val button = PanelButton.byId(id)
        ButtonIcon(button?.icon ?: Icons.Rounded.Home, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(button?.let { stringResource(it.label) } ?: home.firstOrNull { HOME_BUTTON + it.id == id }?.label.orEmpty(), style = MaterialTheme.typography.bodyLarge)
            Text(button?.let { note(it) } ?: stringResource(button?.group?.label ?: PanelGroup.HOME.label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
