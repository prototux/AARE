package net.prototux.aare.ui

import net.prototux.aare.service.ProjectionService
import net.prototux.aare.host.CarRuntime
import androidx.compose.runtime.collectAsState
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.Mix
import net.prototux.aare.ui.car.contentSizeAt
import net.prototux.aare.ui.car.DASH_DENSITY_MAX
import net.prototux.aare.ui.car.DASH_DENSITY_MIN
import net.prototux.aare.ui.car.DASH_DENSITY_STEP
import net.prototux.aare.ui.car.ART_OPACITY_STEP
import net.prototux.aare.ui.car.BARS_SPECTRUM
import net.prototux.aare.ui.car.BARS_THEME
import net.prototux.aare.ui.car.CARD_IMAGE_SHADE
import net.prototux.aare.ui.car.CARD_SWATCHES
import net.prototux.aare.ui.car.CardImages
import net.prototux.aare.ui.car.DASH_CORNER_MAX
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DASH_CORNER_STEP
import net.prototux.aare.ui.car.DASH_GAP_MAX
import net.prototux.aare.ui.car.DEFAULT_CARD_BORDER
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.offeredStarters
import net.prototux.aare.ui.car.starterDashLayouts
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.FaceCard
import net.prototux.aare.ui.car.LocalOwnCards
import net.prototux.aare.ui.car.DashGeometry
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.DividerBounds
import net.prototux.aare.ui.car.DividerId
import net.prototux.aare.ui.car.DividerLayout
import net.prototux.aare.ui.car.DividerOrientation
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.HeadUnitLayouts
import net.prototux.aare.ui.car.MAX_CARD_BORDER
import net.prototux.aare.ui.car.MAX_CARD_PAD
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.addCard
import net.prototux.aare.ui.car.addEdgeCard
import net.prototux.aare.ui.car.canAddCard
import net.prototux.aare.ui.car.canRemoveLeaf
import net.prototux.aare.ui.car.cardInset
import net.prototux.aare.ui.car.cardTakesArt
import net.prototux.aare.ui.car.cardTakesColor
import net.prototux.aare.ui.car.changeCard
import net.prototux.aare.ui.car.clampArtOpacity
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.dashSpacing
import net.prototux.aare.ui.car.decodeColor
import net.prototux.aare.ui.car.defaultDashLayout
import net.prototux.aare.ui.car.dividerBounds
import net.prototux.aare.ui.car.encodeColor
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.fits
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.moveDivider
import net.prototux.aare.ui.car.nextLayoutId
import net.prototux.aare.ui.car.nextLayoutName
import net.prototux.aare.ui.car.opacityOf
import net.prototux.aare.ui.car.padded
import net.prototux.aare.ui.car.readableOn
import net.prototux.aare.ui.car.rememberCardImage
import net.prototux.aare.ui.car.removeLeaf
import net.prototux.aare.ui.car.resolveCardCorner
import net.prototux.aare.ui.car.resolveCardImage
import net.prototux.aare.ui.car.resolveCardTint
import net.prototux.aare.ui.car.rotateOptions
import net.prototux.aare.ui.car.setHideWhenEmpty
import net.prototux.aare.ui.car.setLeafCards
import net.prototux.aare.ui.car.shrinksWhenEmpty
import net.prototux.aare.ui.car.snapToTheme
import net.prototux.aare.ui.car.setLeafArtOpacity
import net.prototux.aare.ui.car.setLeafBarColors
import net.prototux.aare.ui.car.setLeafBorder
import net.prototux.aare.ui.car.setLeafChannel
import net.prototux.aare.ui.car.setLeafColor
import net.prototux.aare.ui.car.setLeafCorner
import net.prototux.aare.ui.car.setLeafImage
import net.prototux.aare.ui.car.setLeafPad
import net.prototux.aare.ui.car.setLeafShowArt
import net.prototux.aare.ui.car.swapLeaves
import net.prototux.aare.ui.car.validCardImageId
import net.prototux.aare.ui.car.withOpacity
import kotlin.math.abs
import kotlin.math.roundToInt
import net.prototux.aare.ui.theme.CarDimens
import net.prototux.aare.ui.theme.CarThemes

// ---------------------------------------------------------------- pure helpers (unit-tested)

private const val FALLBACK_RAIL_DP = 96f
private const val FALLBACK_MARGIN_DP = 24f
private const val MIN_ESTIMATED_CONTENT_DP = 160f

/** Scaled phone canvas dimensions preserving the car dashboard's exact aspect ratio. */
internal data class CanvasFit(
    val scale: Float,
    val canvasWidthDp: Float,
    val canvasHeightDp: Float,
)

/**
 * Dashboard content area in dp for [entry]: uses the car's last measured dashboard size when
 * available, otherwise estimates it from the screen size minus the 96 dp rail and 24 dp margins.
 */
internal fun phoneEditorContentSize(entry: HeadUnitLayouts): Pair<Float, Float> {
    if (entry.contentWidthDp > 0 && entry.contentHeightDp > 0) {
        return entry.contentWidthDp.toFloat() to entry.contentHeightDp.toFloat()
    }
    val w = entry.key.widthDp.toFloat()
    val h = entry.key.heightDp.toFloat()
    return if (h > w) {
        (w - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP) to
            (h - FALLBACK_RAIL_DP - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP)
    } else {
        (w - FALLBACK_RAIL_DP - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP) to
            (h - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP)
    }
}

/** Computes the largest uniform scale fitting `[contentWidthDp] x [contentHeightDp]` into the phone box. */
internal fun fitCanvasScale(
    contentWidthDp: Float,
    contentHeightDp: Float,
    maxCanvasWidthDp: Float,
    maxCanvasHeightDp: Float,
): CanvasFit {
    val cw = contentWidthDp.coerceAtLeast(1f)
    val ch = contentHeightDp.coerceAtLeast(1f)
    val mw = maxCanvasWidthDp.coerceAtLeast(1f)
    val mh = maxCanvasHeightDp.coerceAtLeast(1f)
    val scale = minOf(mw / cw, mh / ch).coerceAtLeast(0.01f)
    return CanvasFit(scale = scale, canvasWidthDp = cw * scale, canvasHeightDp = ch * scale)
}

/** Finds the leaf containing ([xCarDp], [yCarDp]) in car-dp coordinates, or null if outside leaves. */
internal fun leafAtPoint(geometry: DashGeometry, xCarDp: Float, yCarDp: Float): DashNode.Leaf? =
    geometry.leaves.firstOrNull { (_, r) ->
        xCarDp >= r.left && xCarDp <= r.right && yCarDp >= r.top && yCarDp <= r.bottom
    }?.leaf

/** A copy's name: "[name] copy" ([format]), then "… copy 2", "… copy 3" while taken. */
internal fun copyLayoutName(name: String, existingNames: Collection<String>, format: (String) -> String): String {
    val taken = existingNames.toSet()
    val base = format(name)
    if (base !in taken) return base
    var n = 2
    while ("$base $n" in taken) n++
    return "$base $n"
}

/** Result of persisting one phone-editor mutation into [DashLayoutStore]. */
internal data class PhoneEditCommit(
    val store: DashLayoutStore,
    val layoutId: String,
    val layoutName: String,
)

/**
 * Commits [newTree] into [store] for [key] and makes it the active layout. When [editingLayoutId] is
 * null (the user started from Automatic), creates a new numbered layout; otherwise updates that one.
 */
internal fun commitPhoneEdit(
    store: DashLayoutStore,
    key: HeadUnitKey,
    editingLayoutId: String?,
    newTree: DashNode,
    defaultNameFormat: (Int) -> String,
): PhoneEditCommit {
    val hu = store.forHeadUnit(key)
    val existing = editingLayoutId?.let { id -> hu.layouts.firstOrNull { it.id == id } }
    return if (existing != null) {
        val updated = existing.copy(root = newTree)
        // The layout being edited goes on the car, so a connected car shows each change live.
        PhoneEditCommit(
            store = store.saveLayout(key, updated, activate = true),
            layoutId = existing.id,
            layoutName = existing.name,
        )
    } else {
        val id = nextLayoutId(hu.layouts.map { it.id })
        val name = nextLayoutName(hu.layouts.map { it.name }, defaultNameFormat)
        val created = NamedDashLayout(id = id, name = name, root = newTree)
        PhoneEditCommit(
            store = store.saveLayout(key, created, activate = true),
            layoutId = id,
            layoutName = name,
        )
    }
}

/** Bounded in-memory undo stack for layout trees while the editor is open. */
internal data class PhoneUndoStack(
    val states: List<DashNode> = emptyList(),
    val maxEntries: Int = 50,
) {
    val canUndo: Boolean get() = states.isNotEmpty()

    fun push(previous: DashNode): PhoneUndoStack {
        val next = (states + previous).let { if (it.size > maxEntries) it.drop(it.size - maxEntries) else it }
        return copy(states = next)
    }

    fun pop(): Pair<DashNode?, PhoneUndoStack> =
        if (states.isEmpty()) null to this else states.last() to copy(states = states.dropLast(1))
}

/**
 * One-line summary under a saved layout's name in the phone list: lists active overrides
 * (corners, hidden rail) separated by " · ", or falls back to the card count.
 */
internal fun formatLayoutSummary(
    cornerDp: Int?,
    hideRail: Boolean,
    cardCount: Int,
    cornerLabel: (Int) -> String,
    railHiddenLabel: String,
    cardCountLabel: (Int) -> String,
): String {
    val parts = buildList {
        cornerDp?.let { add(cornerLabel(it)) }
        if (hideRail) add(railHiddenLabel)
    }
    return if (parts.isNotEmpty()) parts.joinToString(" · ") else cardCountLabel(cardCount)
}

/**
 * Whether a scaled phone-canvas tile has enough inner room (after [padDp] on each side) for both
 * an icon and a one-line label; short tiles (such as top-row round pills) show only their icon.
 */
internal fun phoneCanvasTileShowsLabel(
    tileWidthDp: Float,
    tileHeightDp: Float,
    padDp: Float,
): Boolean {
    val innerW = tileWidthDp - padDp * 2f
    val innerH = tileHeightDp - padDp * 2f
    return innerW >= 46f && innerH >= 38f
}

/** Picks [swatchArgb] while keeping the current non-zero opacity (or 100 % when starting fresh / invisible). */
internal fun pickSwatchColor(currentArgb: Int?, swatchArgb: Int): Int {
    val pct = currentArgb?.let(::opacityOf)?.takeIf { it > 0 } ?: 100
    return withOpacity(swatchArgb, pct)
}

/** Opacity (%) applied to a card's fully opaque own colour when a picture is picked for it. */
internal const val PICTURE_TINT_OPACITY = 55

/**
 * Sets [leafId]'s picture to [imageId]. When the card already has a fully opaque own colour, lowers
 * that colour's opacity to [PICTURE_TINT_OPACITY] % so the picture shows through as a tint.
 */
internal fun applyCardPicture(root: DashNode, leafId: String, imageId: String): DashNode {
    if (!validCardImageId(imageId)) return root
    val leaf = root.findLeaf(leafId) ?: return root
    var next = setLeafImage(root, leafId, imageId)
    val own = leaf.colorArgb
    if (own != null && opacityOf(own) >= 100) {
        next = setLeafColor(next, leafId, withOpacity(own, PICTURE_TINT_OPACITY))
    }
    return next
}

/** True when [argb] is set and its RGB does not match any preset in [swatches]. */
internal fun isCustomCardColor(argb: Int?, swatches: List<Int> = CARD_SWATCHES): Boolean =
    argb != null && swatches.none { (it and 0x00FFFFFF) == (argb and 0x00FFFFFF) }

/** Hue (0..360), saturation (0..1) and value/brightness (0..1) for the phone custom colour picker. */
internal data class HsvColor(val hue: Float, val saturation: Float, val value: Float)

internal fun argbToHsv(argb: Int): HsvColor {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (max == 0f) 0f else d / max
    return HsvColor(h, s, max)
}

internal fun hsvToArgb(hue: Float, saturation: Float, value: Float, opacityPercent: Int = 100): Int {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (rf, gf, bf) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
    return withOpacity((r shl 16) or (g shl 8) or b, opacityPercent)
}

// ---------------------------------------------------------------- phone settings entry point

private data class EditorTarget(
    val key: HeadUnitKey,
    /** Null when editing from Automatic (first edit forks a new layout and activates it). */
    val layoutId: String?,
)

/** A layout waiting for the user to pick the car its copy goes to. */
private data class CopyTarget(val from: HeadUnitKey, val layout: NamedDashLayout)

private data class RenameTarget(
    val key: HeadUnitKey,
    val layoutId: String,
    val currentName: String,
)

/**
 * Phone-app dashboard layout editor section ("Personalize layout"), placed inside the Dashboard
 * settings section next to `DashboardCardsEditor`.
 *
 * Reads and writes [Settings.dashboard.dashboardLayouts] immediately so edits appear live on a connected car.
 */
@Composable
internal fun DashLayoutPhoneEditor(settings: Settings) {
    // The user's cards can be placed like AARE's (listed by their own names).
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { FaceStore.load(ctx) }
    val own by FaceStore.own.collectAsState()
    val ownCards = remember(own) { own.mapNotNull { f -> f.spec?.let { FaceCard(f.id).id to it.name } }.toMap() }
    CompositionLocalProvider(LocalOwnCards provides ownCards) { PhoneEditor(settings) }
}

@Composable
private fun PhoneEditor(settings: Settings) {
    val ctx = LocalContext.current
    var store by remember { mutableStateOf(DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts)) }
    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }
    var renameTarget by remember { mutableStateOf<RenameTarget?>(null) }
    // Asked before deleting: a layout (its id), or a car's whole screen size (id null).
    var removeTarget by remember { mutableStateOf<RemoveTarget?>(null) }
    var copyTarget by remember { mutableStateOf<CopyTarget?>(null) }

    // Stay in sync when the car connects (remembering a new HU / size) or edits a layout on-screen.
    val latestStore by rememberUpdatedState(store)
    val appCtx = ctx.applicationContext
    // [current]: the store just saved, when the state hasn't caught up with it yet (a delete).
    fun pruneUnusedImages(current: DashLayoutStore = latestStore) {
        // Layouts saved by a newer AARE read as empty here: their pictures are still in use, by
        // the layouts we can't read. Keep them all (a downgrade must not lose them).
        if (current.fromNewerVersion) return
        val used = current.imageIds()
        CoroutineScope(Dispatchers.IO).launch { CardImages.prune(appCtx, used) }
    }
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, prefKey ->
            if (prefKey == "dashboard_layouts") {
                store = DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts)
            }
        }
        settings.registerListener(listener)
        onDispose {
            settings.unregisterListener(listener)
            // Clean up any pictures dropped by layout deletions when leaving.
            pruneUnusedImages()
        }
    }

    fun persist(next: DashLayoutStore) {
        store = next
        settings.dashboard.dashboardLayouts = next.toJson()
    }

    val formatName: (Int) -> String = { n -> ctx.getString(R.string.dash_layout_name, n) }

    /** Everything but the star (and, on another car, the screen density) goes to [to]. Opens on the copy. */
    fun copyLayoutTo(layout: NamedDashLayout, from: HeadUnitKey, to: HeadUnitKey) {
        // On another car it keeps its name while that car has none by that name.
        val taken = store.forHeadUnit(to).layouts.map { it.name }
        val name = if (layout.name !in taken) layout.name
            else copyLayoutName(layout.name, taken) { ctx.getString(R.string.dash_layout_copy_name, it) }
        val (next, id) = store.copyLayout(layout, from, to, name) ?: return
        persist(next)
        editorTarget = EditorTarget(to, id)
    }

    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.dash_layout_personalize), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.dash_layout_personalize_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))

        // Which of them is connected now: AARE can keep several for one car (a dongle update, a new screen size).
        val projection by ProjectionService.state.collectAsState()
        val liveKey = if (projection.connected) CarRuntime.connectedHeadUnitKey else null
        // Every remembered screen, restored ones too (Your cars isn't in the backup): forgetting a
        // car there takes its screens out of the layouts, and each has its own remove button.
        val headUnits = store.knownHeadUnits()
        if (headUnits.isEmpty()) {
            Text(
                stringResource(R.string.dash_layout_phone_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            headUnits.forEachIndexed { idx, key ->
                if (idx > 0) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                }
                HeadUnitLayoutBlock(
                    entry = store.forHeadUnit(key),
                    connected = key == liveKey,
                    onSelect = { layoutId -> persist(store.selectLayout(key, layoutId)) },
                    onEdit = { layoutId -> editorTarget = EditorTarget(key, layoutId) },
                    onNew = {
                        val entry = store.forHeadUnit(key)
                        val (cw, ch) = phoneEditorContentSize(entry)
                        val seed = defaultDashLayout(cw, ch, DEFAULT_GUTTER_DP, settings.dashboard.dashboardCards, mapBig = settings.dashboard.dashboardMapBig)
                        val id = nextLayoutId(entry.layouts.map { it.id })
                        val name = nextLayoutName(entry.layouts.map { it.name }, formatName)
                        persist(store.saveLayout(key, NamedDashLayout(id, name, seed), activate = true))
                        editorTarget = EditorTarget(key, id)
                    },
                    onAddStarter = { layout -> persist(store.saveLayout(key, layout, activate = true)) },
                    onCopy = { layout ->
                        // With more than one car remembered, ask which one it goes to.
                        if (headUnits.size > 1) copyTarget = CopyTarget(key, layout) else copyLayoutTo(layout, key, key)
                    },
                    onRename = { layout -> renameTarget = RenameTarget(key, layout.id, layout.name) },
                    onDelete = { layout -> removeTarget = RemoveTarget(key, layout.id, layout.name) },
                    onMove = { layout, by -> persist(store.moveLayout(key, layout.id, by)) },
                    onStar = { layout -> persist(store.setFavorite(key, layout.id, !layout.favorite)) },
                    onRemoveHeadUnit = { removeTarget = RemoveTarget(key, null, key.headUnitName) },
                )
            }
        }
    }

    editorTarget?.let { target ->
        CompositionLocalProvider(LocalThemeCorner provides CarThemes.byId(settings.look.carThemeId).dimens.cardRadius.value) {
            PhoneLayoutEditorDialog(
                store = store,
                key = target.key,
                initialLayoutId = target.layoutId,
                cardOrder = settings.dashboard.dashboardCards,
                mapBig = settings.dashboard.dashboardMapBig,
                formatName = formatName,
                onStoreChange = { persist(it) },
                onRequestRename = { id, name -> renameTarget = RenameTarget(target.key, id, name) },
                onDismiss = {
                    editorTarget = null
                    // Prune only once the editor closes, so undo inside the editor can still restore removed pictures.
                    pruneUnusedImages()
                },
            )
        }
    }

    removeTarget?.let { rt ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = {
                Text(
                    if (rt.layoutId != null) stringResource(R.string.dash_layout_delete_title, rt.name)
                    else stringResource(R.string.dash_layout_remove_hu_title, rt.name, rt.key.widthDp, rt.key.heightDp),
                )
            },
            text = {
                Text(stringResource(if (rt.layoutId != null) R.string.dash_layout_delete_body else R.string.dash_layout_remove_hu_body))
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = if (rt.layoutId != null) store.deleteLayout(rt.key, rt.layoutId) else store.forgetHeadUnit(rt.key)
                    persist(next)
                    removeTarget = null
                    pruneUnusedImages(next)
                }) { Text(stringResource(R.string.dash_layout_delete)) }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    renameTarget?.let { rt ->
        RenameLayoutDialog(
            initialName = rt.currentName,
            onConfirm = { newName ->
                persist(store.renameLayout(rt.key, rt.layoutId, newName))
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    copyTarget?.let { ct ->
        CopyLayoutDialog(
            headUnits = store.knownHeadUnits(),
            initial = ct.from,
            onConfirm = { to -> copyTarget = null; copyLayoutTo(ct.layout, ct.from, to) },
            onDismiss = { copyTarget = null },
        )
    }
}

@Composable
private fun HeadUnitLayoutBlock(
    entry: HeadUnitLayouts,
    connected: Boolean,
    onSelect: (String?) -> Unit,
    onEdit: (String?) -> Unit,
    onNew: () -> Unit,
    onAddStarter: (NamedDashLayout) -> Unit,
    onCopy: (NamedDashLayout) -> Unit,
    onRename: (NamedDashLayout) -> Unit,
    onDelete: (NamedDashLayout) -> Unit,
    onStar: (NamedDashLayout) -> Unit,
    onRemoveHeadUnit: () -> Unit,
    /** Moves a layout up (-1) or down (+1) in the list, which is the car's order too. */
    onMove: (NamedDashLayout, Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.key.headUnitName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (connected) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(8.dp).clip(CircleShape).background(CONNECTED_GREEN))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.dash_layout_hu_connected), style = MaterialTheme.typography.labelMedium, color = CONNECTED_GREEN, maxLines = 1)
                    }
                }
                Text(
                    stringResource(R.string.dash_layout_hu_size, entry.key.widthDp, entry.key.heightDp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // This screen size and its layouts (a car keeps one per size it connected at).
            IconButton(onClick = onRemoveHeadUnit) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.dash_layout_remove_hu))
            }
        }

        // Automatic row: radio selects it; tapping the row opens the editor.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEdit(null) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = entry.activeLayoutId == null, onClick = { onSelect(null) })
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.dash_layout_automatic),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.dash_layout_summary_automatic),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Saved named layouts: radio selects; tapping the row opens the editor; ☆ stars; ⋮ holds Move up / Move down / Rename / Delete.
        entry.layouts.forEachIndexed { index, layout ->
            var menuOpen by remember(layout.id) { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEdit(layout.id) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = entry.activeLayoutId == layout.id, onClick = { onSelect(layout.id) })
                Column(Modifier.weight(1f)) {
                    Text(
                        layout.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        layoutSummary(layout),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Starred: offered by the car's layout switch (all of them while none is).
                IconButton(onClick = { onStar(layout) }) {
                    Icon(
                        if (layout.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        stringResource(if (layout.favorite) R.string.dash_layout_unfavorite else R.string.dash_layout_favorite),
                        tint = if (layout.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onCopy(layout) }) {
                    Icon(Icons.Rounded.ContentCopy, stringResource(R.string.dash_layout_copy), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.dash_layout_more_actions))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (index > 0) DropdownMenuItem(
                            text = { Text(stringResource(R.string.dash_layout_move_up)) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null) },
                            onClick = { menuOpen = false; onMove(layout, -1) },
                        )
                        if (index < entry.layouts.lastIndex) DropdownMenuItem(
                            text = { Text(stringResource(R.string.dash_layout_move_down)) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null) },
                            onClick = { menuOpen = false; onMove(layout, 1) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dash_layout_rename)) },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                            onClick = { menuOpen = false; onRename(layout) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dash_layout_delete)) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menuOpen = false; onDelete(layout) },
                        )
                    }
                }
            }
        }
        // A new one, and the ready-made ones this car doesn't have yet.
        val (cw, ch) = phoneEditorContentSize(entry)
        val starters = offeredStarters(starterDashLayouts(stringResource(R.string.dash_layout_starter_commute), stringResource(R.string.dash_layout_starter_music)),
            entry.layouts, cw, ch)
        FlowRow {
            AddLayoutButton(stringResource(R.string.dash_layout_new), onNew)
            starters.forEach { AddLayoutButton(it.name) { onAddStarter(it) } }
        }
    }
}

@Composable
private fun AddLayoutButton(label: String, onClick: () -> Unit) = TextButton(onClick = onClick) {
    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(4.dp))
    Text(label)
}

@Composable
private fun layoutSummary(layout: NamedDashLayout): String {
    val ctx = LocalContext.current
    return formatLayoutSummary(
        cornerDp = layout.cornerDp,
        hideRail = layout.hideRail,
        cardCount = layout.root.leaves().sumOf { it.cards.size },
        cornerLabel = { dp ->
            when {
                dp == 0 -> ctx.getString(R.string.dash_layout_corners_square)
                dp >= DASH_CORNER_ROUND -> ctx.getString(R.string.dash_layout_corners_round)
                else -> ctx.getString(R.string.dash_layout_corners_value, dp)
            }
        },
        railHiddenLabel = stringResource(R.string.dash_layout_summary_rail_hidden),
        cardCountLabel = { n ->
            if (n == 1) ctx.getString(R.string.dash_layout_summary_one_card)
            else ctx.getString(R.string.dash_layout_summary_cards, n)
        },
    )
}

// ---------------------------------------------------------------- full-width editor dialog

private enum class CardPickerMode { CHANGE, ADD, ADD_COLUMN, ADD_ROW }

/** Which target is waiting for the photo picker's result. */
private sealed interface ImagePickTarget {
    data object Layout : ImagePickTarget
    data class Card(val leafId: String) : ImagePickTarget
}

/** The editor's tabs, in the order shown: the layout's own settings first, then the selected card's. */
internal enum class PhoneEditorTab { LAYOUT, CARD }

/** Where an added card goes beside the selected one: the split's axis, and whether it comes after it. */
internal enum class AddSide(val axis: SplitAxis, val after: Boolean, val label: Int, val icon: ImageVector) {
    LEFT(SplitAxis.HORIZONTAL, after = false, R.string.dash_layout_add_left, Icons.AutoMirrored.Rounded.ArrowBack),
    RIGHT(SplitAxis.HORIZONTAL, after = true, R.string.dash_layout_add_right, Icons.AutoMirrored.Rounded.ArrowForward),
    ABOVE(SplitAxis.VERTICAL, after = false, R.string.dash_layout_add_above, Icons.Rounded.ArrowUpward),
    BELOW(SplitAxis.VERTICAL, after = true, R.string.dash_layout_add_below, Icons.Rounded.ArrowDownward),
}

@Composable
private fun PhoneLayoutEditorDialog(
    store: DashLayoutStore,
    key: HeadUnitKey,
    initialLayoutId: String?,
    cardOrder: List<String>,
    mapBig: Boolean,
    formatName: (Int) -> String,
    onStoreChange: (DashLayoutStore) -> Unit,
    onRequestRename: (layoutId: String, currentName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            PhoneLayoutEditorContent(
                store = store,
                key = key,
                initialLayoutId = initialLayoutId,
                cardOrder = cardOrder,
                mapBig = mapBig,
                formatName = formatName,
                onStoreChange = onStoreChange,
                onRequestRename = onRequestRename,
                onDismiss = onDismiss,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhoneLayoutEditorContent(
    store: DashLayoutStore,
    key: HeadUnitKey,
    initialLayoutId: String?,
    cardOrder: List<String>,
    mapBig: Boolean,
    formatName: (Int) -> String,
    onStoreChange: (DashLayoutStore) -> Unit,
    onRequestRename: (layoutId: String, currentName: String) -> Unit,
    onDismiss: () -> Unit,
    initialTab: PhoneEditorTab = PhoneEditorTab.LAYOUT,
    modifier: Modifier = Modifier,
) {
    val entry = store.forHeadUnit(key)
    var editingLayoutId by remember(key, initialLayoutId) { mutableStateOf(initialLayoutId) }
    val activeSaved = editingLayoutId?.let { id -> entry.layouts.firstOrNull { it.id == id } }
    // The car draws a layout with a density of its own at that density: the area it gets, in dp, scales.
    val (screenW, screenH) = remember(entry.contentWidthDp, entry.contentHeightDp, key, entry.carDensityDpi, activeSaved?.densityDpi) {
        val (w, h) = phoneEditorContentSize(entry)
        contentSizeAt(w, h, entry.carDensityDpi, activeSaved?.densityDpi)
    }
    // The layout's own gap and margin (see dashSpacing): the cards get the room inside the margin.
    val spacing = dashSpacing(activeSaved?.gapDp, activeSaved?.marginDp, DEFAULT_GUTTER_DP)
    val gap = spacing.gapDp
    val contentW = spacing.width(screenW)
    val contentH = spacing.height(screenH)
    val tree: DashNode = activeSaved?.root
        ?: remember(contentW, contentH, cardOrder, mapBig) {
            defaultDashLayout(contentW, contentH, gap, cardOrder, mapBig = mapBig)
        }

    var selectedLeafId by remember(key, initialLayoutId) { mutableStateOf(tree.leaves().firstOrNull()?.id) }
    var tab by remember(key, initialLayoutId) { mutableStateOf(initialTab) }
    var undoStack by remember(key, initialLayoutId) { mutableStateOf(PhoneUndoStack()) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var cardPickerMode by remember { mutableStateOf<CardPickerMode?>(null) }
    var cardStyleOpen by remember { mutableStateOf(false) }
    // The dialog for the cards sharing the selected slot, and the slot whose switch is on with no second card yet.
    var slotCardsOpen by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf<String?>(null) }
    var pendingImageTarget by remember { mutableStateOf<ImagePickTarget?>(null) }
    var importingImage by remember { mutableStateOf(false) }
    // A card dragged up from the tray: which, and where the finger is (px, in the dialog's root).
    var trayDrag by remember { mutableStateOf<TrayDrag?>(null) }
    // Where the canvas is (its top-left in the root, px) and its scale (canvas dp per car dp), for dropping on it.
    var canvasPlace by remember { mutableStateOf<CanvasPlace?>(null) }
    // Where the overlay (that draws the dragged card) starts in the root, px.
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    // A dropped (or tapped) tray card, waiting for Left / Right / Above / Below / Replace.
    var pendingDrop by remember { mutableStateOf<PendingDrop?>(null) }

    // Keep selection valid after external edits or undo.
    val validSelectedId = selectedLeafId?.takeIf { tree.findLeaf(it) != null }
    if (validSelectedId != selectedLeafId) selectedLeafId = validSelectedId

    fun applyTree(nextTree: DashNode, selectLeaf: String? = validSelectedId) {
        if (nextTree == tree) return
        feedbackMessage = null
        undoStack = undoStack.push(tree)
        val commit = commitPhoneEdit(store, key, editingLayoutId, nextTree, formatName)
        editingLayoutId = commit.layoutId
        onStoreChange(commit.store)
        if (selectLeaf != null && nextTree.findLeaf(selectLeaf) != null) {
            selectedLeafId = selectLeaf
        }
    }

    /** Updates a layout-level setting; on Automatic, forks a new named layout first. */
    fun editLayoutSetting(update: (DashLayoutStore, String) -> DashLayoutStore) {
        feedbackMessage = null
        val (baseStore, layoutId) = if (activeSaved != null) {
            store to activeSaved.id
        } else {
            val commit = commitPhoneEdit(store, key, null, tree, formatName)
            editingLayoutId = commit.layoutId
            commit.store to commit.layoutId
        }
        onStoreChange(update(baseStore, layoutId))
    }

    fun performUndo() {
        val (prev, nextStack) = undoStack.pop()
        if (prev == null) return
        undoStack = nextStack
        feedbackMessage = null
        val id = editingLayoutId ?: return
        val existing = entry.layouts.firstOrNull { it.id == id } ?: return
        val activate = entry.activeLayoutId == id
        onStoreChange(store.saveLayout(key, existing.copy(root = prev), activate = activate))
    }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val applyImportedImage by rememberUpdatedState<(ImagePickTarget, String) -> Unit> { target, id ->
        when (target) {
            ImagePickTarget.Layout -> editLayoutSetting { s, layoutId -> s.setLayoutCardImage(key, layoutId, id) }
            is ImagePickTarget.Card -> if (tree.findLeaf(target.leafId) != null) {
                applyTree(applyCardPicture(tree, target.leafId, id), selectLeaf = target.leafId)
            }
        }
    }
    // Photo picker (no storage permission needed); guard registry owner so JVM preview/mockup hosts stay safe.
    val launcher = if (LocalActivityResultRegistryOwner.current != null) {
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val target = pendingImageTarget
            pendingImageTarget = null
            if (uri == null || target == null) return@rememberLauncherForActivityResult
            val appCtx = ctx.applicationContext
            val failedMsg = ctx.getString(R.string.dash_layout_picture_import_failed)
            importingImage = true
            scope.launch {
                val id = try {
                    withContext(Dispatchers.IO) { CardImages.import(appCtx, uri) }
                } finally {
                    importingImage = false
                }
                if (id != null) applyImportedImage(target, id)
                else Toast.makeText(appCtx, failedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    } else null
    fun pickImage(target: ImagePickTarget) {
        if (importingImage || launcher == null) return
        pendingImageTarget = target
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Box(modifier.fillMaxWidth().onGloballyPositioned { overlayOrigin = it.positionInRoot() }) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Header: title (tap to rename, with small edit icon) + size only, Undo and Done on the right.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (activeSaved != null) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onRequestRename(activeSaved.id, activeSaved.name) }
                                .padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                activeSaved.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.dash_layout_rename),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Text(
                            stringResource(R.string.dash_layout_automatic),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        stringResource(R.string.dash_layout_hu_size, screenW.toInt(), screenH.toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { performUndo() }, enabled = undoStack.canUndo && editingLayoutId != null) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.dash_layout_undo))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) }
            }

            if (activeSaved == null) {
                Text(
                    stringResource(R.string.dash_layout_automatic_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // 2. Pinned scaled car canvas (stays in view while the selected tab scrolls below).
            PhoneLayoutCanvas(
                tree = tree,
                layoutCornerDp = activeSaved?.cornerDp,
                layoutColorArgb = activeSaved?.cardColorArgb,
                layoutImageId = activeSaved?.cardImageId,
                gapDp = gap,
                marginDp = activeSaved?.marginDp?.toFloat() ?: DEFAULT_GUTTER_DP,
                contentWidthDp = contentW,
                contentHeightDp = contentH,
                selectedLeafId = validSelectedId,
                dropHint = trayDrag?.let { d -> canvasPlace?.let { dropTarget(tree, contentW, contentH, gap, it, d.position) } },
                onPlaced = { canvasPlace = it },
                onTapLeaf = { leafId ->
                    feedbackMessage = null
                    selectedLeafId = leafId
                    tab = PhoneEditorTab.CARD
                },
                onDragSwap = { fromId, toId ->
                    applyTree(swapLeaves(tree, fromId, toId), selectLeaf = fromId)
                },
                onCommitDivider = { divId, deltaCarDp ->
                    val next = moveDivider(
                        root = tree,
                        dividerId = divId,
                        deltaDp = deltaCarDp,
                        widthDp = contentW,
                        heightDp = contentH,
                        gutterDp = gap,
                        minSizes = DEFAULT_MIN_SIZES,
                        snap = true,
                    )
                    applyTree(next)
                },
            )

            // 3. One short hint (or error) line under the canvas.
            val statusText = feedbackMessage ?: stringResource(R.string.dash_layout_canvas_hint_short)
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (feedbackMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // 4. Segmented button: Layout | Card.
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                PhoneEditorTab.entries.forEachIndexed { idx, item ->
                    SegmentedButton(
                        selected = tab == item,
                        onClick = { tab = item },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = PhoneEditorTab.entries.size),
                        label = {
                            Text(
                                stringResource(
                                    if (item == PhoneEditorTab.CARD) R.string.dash_layout_tab_card
                                    else R.string.dash_layout_tab_layout,
                                ),
                            )
                        },
                    )
                }
            }

            // 5. Scrollable tab content beneath the pinned canvas, with a bar when it runs off the bottom.
            val tabScroll = rememberScrollState()
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .scrollbar(tabScroll)
                    .verticalScroll(tabScroll)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tab == PhoneEditorTab.CARD) {
                    val selectedLeaf = validSelectedId?.let { tree.findLeaf(it) }
                    if (selectedLeaf != null) {
                        val canRemove = canRemoveLeaf(tree, selectedLeaf.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(dashCardIcon(selectedLeaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(slotLabel(selectedLeaf), style = MaterialTheme.typography.titleSmall)
                        }
                        val actionPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(onClick = { cardPickerMode = CardPickerMode.CHANGE }, contentPadding = actionPadding) {
                                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_layout_change))
                            }
                            FilledTonalButton(onClick = { cardPickerMode = CardPickerMode.ADD }, contentPadding = actionPadding) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_layout_add))
                            }
                            OutlinedButton(
                                onClick = {
                                    val next = removeLeaf(tree, selectedLeaf.id)
                                    applyTree(next, selectLeaf = next.leaves().firstOrNull()?.id)
                                },
                                enabled = canRemove,
                                contentPadding = actionPadding,
                            ) {
                                Icon(Icons.Rounded.Remove, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_layout_remove))
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    applyTree(setHideWhenEmpty(tree, selectedLeaf.id, !selectedLeaf.hideWhenEmpty), selectLeaf = selectedLeaf.id)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                null,
                                tint = if (selectedLeaf.hideWhenEmpty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(if (selectedLeaf.shrinksWhenEmpty) R.string.dash_layout_shrink_empty else R.string.dash_layout_hide_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = selectedLeaf.hideWhenEmpty,
                                onCheckedChange = { checked ->
                                    applyTree(setHideWhenEmpty(tree, selectedLeaf.id, checked), selectLeaf = selectedLeaf.id)
                                },
                            )
                        }
                        // Several cards in this slot, one at a time. Not the map's: it never shares its slot (see withCards).
                        if (selectedLeaf.cardId != DashCard.MAP.id) SharedSlotRow(
                            on = sharing == selectedLeaf.id || selectedLeaf.more.isNotEmpty(),
                            onToggle = { on ->
                                if (on) { sharing = selectedLeaf.id; slotCardsOpen = true } else {
                                    sharing = null
                                    applyTree(setLeafCards(tree, selectedLeaf.id, listOf(selectedLeaf.cardId), 0), selectLeaf = selectedLeaf.id)
                                }
                            },
                            onChoose = { slotCardsOpen = true },
                        )
                        // Background colour, opacity, corners and visualizer art live in the Card style panel.
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { cardStyleOpen = true }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Palette,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.dash_layout_card_style),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            val takesColor = cardTakesColor(selectedLeaf.cardId)
                            val ownBg = selectedLeaf.colorArgb?.takeIf { takesColor }
                            val ownImg = rememberCardImage(selectedLeaf.imageId?.takeIf { takesColor })
                            if (ownImg != null || ownBg != null) {
                                Box(
                                    Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .let { if (ownImg != null) it.paint(BitmapPainter(ownImg), contentScale = ContentScale.Crop) else it }
                                        .background(ownBg?.let(::Color) ?: CARD_IMAGE_SHADE)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Text(
                            stringResource(R.string.dash_layout_tap_card_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider()

                    // The cards to add: one horizontally scrolling row of compact chips (drag onto canvas, or tap to add beside selected).
                    val density = LocalDensity.current.density
                    CardTray(
                        dragging = trayDrag?.cardId,
                        onTap = { card ->
                            val targetId = validSelectedId ?: tree.leaves().firstOrNull()?.id
                            if (targetId != null) pendingDrop = PendingDrop(card, targetId, null)
                        },
                        onDragStart = { card, at -> trayDrag = TrayDrag(card, at) },
                        onDrag = { amount -> trayDrag = trayDrag?.let { it.copy(position = it.position + amount) } },
                        onDragEnd = {
                            val d = trayDrag
                            trayDrag = null
                            val target = d?.let { canvasPlace?.let { place -> dropTargetAt(tree, contentW, contentH, place, d.position, density, gap) } }
                            if (d != null && target != null) pendingDrop = PendingDrop(d.cardId, target.first, target.second)
                        },
                        onDragCancel = { trayDrag = null },
                    )
                } else {
                    // Layout tab: quick switch star, layout corners, gap, border, hide rail, add column/row.
                    val starred = activeSaved?.favorite == true
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editLayoutSetting { s, id -> s.setFavorite(key, id, !starred) } }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            null,
                            tint = if (starred) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.dash_layout_quick_switch_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = starred,
                            onCheckedChange = { checked -> editLayoutSetting { s, id -> s.setFavorite(key, id, checked) } },
                        )
                    }

                    LayoutCornerSlider(activeSaved?.cornerDp) { corner ->
                        editLayoutSetting { s, id -> s.setLayoutCorner(key, id, corner) }
                    }

                    val layoutHasImage = activeSaved?.cardImageId != null
                    CardColorPicker(
                        title = stringResource(if (layoutHasImage) R.string.dash_layout_bg_tint_title else R.string.dash_layout_card_bg_title),
                        opacityTitle = stringResource(if (layoutHasImage) R.string.dash_layout_bg_tint_strength else R.string.dash_layout_bg_opacity),
                        colorArgb = activeSaved?.cardColorArgb,
                        defaultLabel = stringResource(R.string.dash_layout_bg_theme),
                        onChange = { argb -> editLayoutSetting { s, id -> s.setLayoutCardColor(key, id, argb) } },
                        imageId = activeSaved?.cardImageId,
                        inheritedPictureLabel = null,
                        importingImage = importingImage,
                        onPickImage = { pickImage(ImagePickTarget.Layout) },
                        onRemoveImage = { editLayoutSetting { s, id -> s.setLayoutCardImage(key, id, null) } },
                    )

                    SpacingSlider(R.string.dash_layout_gap_title, R.string.dash_layout_gap_hint, activeSaved?.gapDp) { dp ->
                        editLayoutSetting { s, id -> s.setLayoutGap(key, id, dp) }
                    }

                    SpacingSlider(R.string.dash_layout_border_title, R.string.dash_layout_border_hint, activeSaved?.marginDp) { dp ->
                        editLayoutSetting { s, id -> s.setLayoutMargin(key, id, dp) }
                    }

                    DensitySlider(activeSaved?.densityDpi, entry.carDensityDpi) { dpi ->
                        editLayoutSetting { s, id -> s.setLayoutDensity(key, id, dpi) }
                    }

                    val hideRail = activeSaved?.hideRail == true
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editLayoutSetting { s, id -> s.setLayoutHideRail(key, id, !hideRail) } }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.dash_layout_hide_rail_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.dash_layout_hide_rail_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = hideRail,
                            onCheckedChange = { checked -> editLayoutSetting { s, id -> s.setLayoutHideRail(key, id, checked) } },
                        )
                    }

                    HorizontalDivider()

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { cardPickerMode = CardPickerMode.ADD_COLUMN },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.ViewColumn, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.dash_layout_add_column), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = { cardPickerMode = CardPickerMode.ADD_ROW },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.TableRows, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.dash_layout_add_row), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        // The tray card being dragged, under the finger.
        trayDrag?.let { d ->
            val density = LocalDensity.current.density
            val p = d.position - overlayOrigin
            TrayChip(d.cardId, Modifier.offset(x = (p.x / density).dp - 40.dp, y = (p.y / density).dp - 20.dp).zIndex(2f)
                .graphicsLayer { shadowElevation = 16f; alpha = 0.9f })
        }
    }

    pendingDrop?.let { drop ->
        val geometry = layoutGeometry(tree, contentW, contentH, gap)
        val rect = geometry.rectOf(drop.targetLeafId)
        val preset = drop.side ?: if (rect == null || rect.width >= rect.height) AddSide.RIGHT else AddSide.BELOW
        val tooSmall = stringResource(R.string.dash_layout_too_small)
        DropSideDialog(
            cardId = drop.cardId,
            targetCardId = tree.findLeaf(drop.targetLeafId)?.cardId,
            preset = preset,
            onSide = { side ->
                pendingDrop = null
                if (!canAddCard(tree, drop.targetLeafId, drop.cardId, contentW, contentH, gap, axis = side.axis, minSizes = DEFAULT_MIN_SIZES)) {
                    feedbackMessage = tooSmall
                } else {
                    val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                    val next = addCard(tree, drop.targetLeafId, drop.cardId, axis = side.axis, after = side.after,
                        widthDp = contentW, heightDp = contentH, gutterDp = gap)
                    applyTree(next, selectLeaf = next.leaves().firstOrNull { it.id !in beforeIds }?.id)
                }
            },
            onReplace = {
                pendingDrop = null
                applyTree(changeCard(tree, drop.targetLeafId, drop.cardId), selectLeaf = drop.targetLeafId)
            },
            onDismiss = { pendingDrop = null },
        )
    }

    val tooSmallText = stringResource(R.string.dash_layout_too_small)
    cardPickerMode?.let { mode ->
        val selId = validSelectedId
        // Where a new card goes, beside the selected one: by default along the selected card's long side.
        val selRect = selId?.let { layoutGeometry(tree, contentW, contentH, gap).rectOf(it) }
        val defaultSide = if (selRect == null || selRect.width >= selRect.height) AddSide.RIGHT else AddSide.BELOW
        val titleRes = when (mode) {
            CardPickerMode.CHANGE -> R.string.dash_layout_pick_card
            CardPickerMode.ADD -> R.string.dash_layout_add
            CardPickerMode.ADD_COLUMN -> R.string.dash_layout_add_column
            CardPickerMode.ADD_ROW -> R.string.dash_layout_add_row
        }
        CardPickerDialog(
            title = stringResource(titleRes),
            initialSide = if (mode == CardPickerMode.ADD) defaultSide else null,
            onPick = { card, side ->
                cardPickerMode = null
                when (mode) {
                    CardPickerMode.CHANGE -> if (selId != null) applyTree(changeCard(tree, selId, card), selectLeaf = selId)
                    CardPickerMode.ADD -> if (selId != null) {
                        val s = side ?: defaultSide
                        if (!canAddCard(tree, selId, card, contentW, contentH, gap, axis = s.axis, minSizes = DEFAULT_MIN_SIZES)) {
                            feedbackMessage = tooSmallText
                        } else {
                            val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                            val next = addCard(tree, selId, card, axis = s.axis, after = s.after, widthDp = contentW, heightDp = contentH, gutterDp = gap)
                            val addedId = next.leaves().firstOrNull { it.id !in beforeIds }?.id ?: selId
                            applyTree(next, selectLeaf = addedId)
                        }
                    }
                    CardPickerMode.ADD_COLUMN, CardPickerMode.ADD_ROW -> {
                        val axis = if (mode == CardPickerMode.ADD_COLUMN) SplitAxis.HORIZONTAL else SplitAxis.VERTICAL
                        val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                        val next = addEdgeCard(tree, card, axis)
                        if (!fits(next, contentW, contentH, gap, DEFAULT_MIN_SIZES)) {
                            feedbackMessage = tooSmallText
                        } else {
                            val addedId = next.leaves().firstOrNull { it.id !in beforeIds }?.id ?: selId
                            applyTree(next, selectLeaf = addedId)
                        }
                    }
                }
            },
            onDismiss = { cardPickerMode = null },
        )
    }

    val sharedLeaf = if (slotCardsOpen) validSelectedId?.let { tree.findLeaf(it) } else null
    if (sharedLeaf != null) {
        SlotCardsDialog(
            leaf = sharedLeaf,
            onChange = { cards, seconds -> applyTree(setLeafCards(tree, sharedLeaf.id, cards, seconds), selectLeaf = sharedLeaf.id) },
            // Closed with one card chosen: the slot isn't shared after all, so its switch goes back off.
            onDismiss = { slotCardsOpen = false; sharing = null },
        )
    }

    val styleLeaf = if (cardStyleOpen) validSelectedId?.let { tree.findLeaf(it) } else null
    LaunchedEffect(cardStyleOpen, styleLeaf) {
        if (cardStyleOpen && styleLeaf == null) cardStyleOpen = false
    }
    if (styleLeaf != null) {
        CardStyleDialog(
            leaf = styleLeaf,
            layoutCornerDp = activeSaved?.cornerDp,
            layoutColorArgb = activeSaved?.cardColorArgb,
            layoutImageId = activeSaved?.cardImageId,
            importingImage = importingImage,
            onColorChange = { argb -> applyTree(setLeafColor(tree, styleLeaf.id, argb), selectLeaf = styleLeaf.id) },
            onPickImage = { pickImage(ImagePickTarget.Card(styleLeaf.id)) },
            onRemoveImage = { applyTree(setLeafImage(tree, styleLeaf.id, null), selectLeaf = styleLeaf.id) },
            onCornerChange = { corner -> applyTree(setLeafCorner(tree, styleLeaf.id, corner), selectLeaf = styleLeaf.id) },
            onPadChange = { pad -> applyTree(setLeafPad(tree, styleLeaf.id, pad), selectLeaf = styleLeaf.id) },
            onChannelChange = { ch -> applyTree(setLeafChannel(tree, styleLeaf.id, ch), selectLeaf = styleLeaf.id) },
            onBarColorsChange = { bars -> applyTree(setLeafBarColors(tree, styleLeaf.id, bars), selectLeaf = styleLeaf.id) },
            onShowArtChange = { show -> applyTree(setLeafShowArt(tree, styleLeaf.id, show), selectLeaf = styleLeaf.id) },
            onArtOpacityChange = { p -> applyTree(setLeafArtOpacity(tree, styleLeaf.id, p), selectLeaf = styleLeaf.id) },
            onBorderChange = { argb, w -> applyTree(setLeafBorder(tree, styleLeaf.id, argb, w), selectLeaf = styleLeaf.id) },
            onDismiss = { cardStyleOpen = false },
        )
    }
}

// ---------------------------------------------------------------- interactive scaled canvas

/** The space between the preview's frame and its cards. */
private const val CANVAS_MARGIN_DP = 6f

@Composable
private fun PhoneLayoutCanvas(
    tree: DashNode,
    /** The layout's corners ([NamedDashLayout.cornerDp]): each card is drawn with its shape. */
    layoutCornerDp: Int?,
    /** The layout's default card background ([NamedDashLayout.cardColorArgb]); null keeps the theme's. */
    layoutColorArgb: Int?,
    /** The layout's default card picture ([NamedDashLayout.cardImageId]); null means none. */
    layoutImageId: String?,
    /** The layout's gap between cards, and its margin, drawn around the cards inside the frame (car dp). */
    gapDp: Float,
    marginDp: Float,
    contentWidthDp: Float,
    contentHeightDp: Float,
    selectedLeafId: String?,
    /** A tray card dragged over a card: that card, and the side the new one would go. */
    dropHint: Pair<String, AddSide>?,
    onPlaced: (CanvasPlace) -> Unit,
    onTapLeaf: (String) -> Unit,
    onDragSwap: (fromId: String, toId: String) -> Unit,
    onCommitDivider: (DividerId, Float) -> Unit,
) {
    val density = LocalDensity.current.density
    val onTapLatest by rememberUpdatedState(onTapLeaf)
    val onDragSwapLatest by rememberUpdatedState(onDragSwap)
    val onCommitDividerLatest by rememberUpdatedState(onCommitDivider)

    var draggingDivider by remember { mutableStateOf<DividerLayout?>(null) }
    var draggingDividerDeltaCarDp by remember { mutableFloatStateOf(0f) }

    var draggingLeafId by remember { mutableStateOf<String?>(null) }
    var hoverLeafId by remember { mutableStateOf<String?>(null) }
    // The dragged card follows the finger: where the long-press started in it, and how far it moved since (px).
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragMoved by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val fit = remember(contentWidthDp, contentHeightDp, marginDp, maxWidth) {
            // The frame's margin comes off the room the cards get.
            fitCanvasScale(contentWidthDp + 2 * marginDp, contentHeightDp + 2 * marginDp, maxWidth.value - 2 * CANVAS_MARGIN_DP, maxCanvasHeightDp = 360f)
        }
        val geometry = remember(tree, contentWidthDp, contentHeightDp, gapDp) {
            layoutGeometry(tree, contentWidthDp, contentHeightDp, gapDp)
        }
        // While a divider is dragged the cards resize with it (the tree itself changes on release).
        val shownGeometry = draggingDivider?.let { div ->
            layoutGeometry(
                moveDivider(tree, div.id, draggingDividerDeltaCarDp, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES, snap = false),
                contentWidthDp, contentHeightDp, gapDp,
            )
        } ?: geometry
        val scale = fit.scale

        // The frame, with a margin inside it so its rounded corners don't cut off the outer cards' outlines.
        Box(
            Modifier
                .size((fit.canvasWidthDp + 2 * CANVAS_MARGIN_DP).dp, (fit.canvasHeightDp + 2 * CANVAS_MARGIN_DP).dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .padding(CANVAS_MARGIN_DP.dp)
                // The layout's margin, at the preview's scale.
                .padding((marginDp * fit.scale).dp),
        ) {
        Box(
            Modifier
                .size((contentWidthDp * fit.scale).dp, (contentHeightDp * fit.scale).dp)
                .onGloballyPositioned { onPlaced(CanvasPlace(it.positionInRoot(), scale)) },
        ) {
            // 1. Card tiles
            shownGeometry.leaves.forEach { leafLayout ->
              key(leafLayout.leaf.id) {
                val leaf = leafLayout.leaf
                val rect = leafLayout.rect
                val isSelected = leaf.id == selectedLeafId
                val isDragging = leaf.id == draggingLeafId

                val isDropTarget = hoverLeafId == leaf.id || dropHint?.first == leaf.id
                val takesColor = cardTakesColor(leaf.cardId)
                val ownImage = rememberCardImage(resolveCardImage(leaf.imageId, layoutImageId)?.takeIf { takesColor })
                // As the car: see resolveCardTint.
                val ownColor = if (!takesColor) null else
                    resolveCardTint(leaf.colorArgb, layoutColorArgb, ownImage = leaf.imageId?.let(::validCardImageId) == true, hasImage = ownImage != null)
                val ownText = if (!isDragging && !isDropTarget) ownColor?.let(::readableOn) else null
                val picture = ownImage?.takeIf { !isDragging && !isDropTarget }
                val containerColor = when {
                    isDragging -> MaterialTheme.colorScheme.tertiaryContainer
                    isDropTarget -> MaterialTheme.colorScheme.primaryContainer
                    picture != null -> Color.Transparent
                    ownColor != null -> ownColor
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                // Every card outlined, so the grid (and where each split runs) is easy to see.
                val border = when {
                    isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                    isDropTarget -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    isSelected && ownColor != null -> BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                    isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    // The card's own line, as on the car (selected, the editor's outline shows instead).
                    leaf.borderArgb != null && leaf.borderDp > 0 -> BorderStroke(maxOf(1.dp, (leaf.borderDp * scale).dp), Color(leaf.borderArgb))
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                }

                val slotW = (rect.width * scale).dp
                val slotH = (rect.height * scale).dp
                val card = rect.padded(leaf.padDp)
                val tileW = (card.width * scale).dp
                val tileH = (card.height * scale).dp
                val corner = resolveCardCorner(leaf.cornerDp, layoutCornerDp)
                val inset = cardInset(corner, card.width, card.height) * scale
                val pad = maxOf(4.dp, inset)
                val showLabel = phoneCanvasTileShowsLabel(tileW.value, tileH.value, pad.value)
                val slotBorder = when {
                    leaf.padDp <= 0 -> null
                    isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                    isDropTarget || isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }

                // Slot container keeps tap/drag hit area and (when padded) shows the slot/selection outline.
                Box(
                    modifier = Modifier
                        .offset(x = (rect.left * scale).dp, y = (rect.top * scale).dp)
                        .size(slotW, slotH)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragMoved.x
                                translationY = dragMoved.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                                alpha = 0.85f
                                shadowElevation = 12f
                            }
                        }
                        .let { if (slotBorder != null) it.border(slotBorder, RoundedCornerShape(4.dp)) else it }
                        .pointerInput(leaf.id, scale, geometry) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startOffset ->
                                    draggingLeafId = leaf.id
                                    hoverLeafId = null
                                    dragStart = startOffset
                                    dragMoved = Offset.Zero
                                },
                                onDragEnd = {
                                    val target = hoverLeafId
                                    draggingLeafId = null
                                    hoverLeafId = null
                                    if (target != null && target != leaf.id) {
                                        onDragSwapLatest(leaf.id, target)
                                    }
                                },
                                onDragCancel = {
                                    draggingLeafId = null
                                    hoverLeafId = null
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    // From the start point and the total movement: the card moves under the finger,
                                    // so the pointer's position inside it stays put.
                                    dragMoved += amount
                                    val carX = rect.left + (dragStart.x + dragMoved.x) / density / scale
                                    val carY = rect.top + (dragStart.y + dragMoved.y) / density / scale
                                    hoverLeafId = leafAtPoint(geometry, carX, carY)?.id?.takeIf { it != leaf.id }
                                },
                            )
                        }
                        .clickable { onTapLatest(leaf.id) },
                ) {
                Surface(
                    shape = phoneCardShape(corner, LocalThemeCorner.current, scale),
                    color = containerColor,
                    border = border,
                    modifier = Modifier
                        .offset(x = ((card.left - rect.left) * scale).dp, y = ((card.top - rect.top) * scale).dp)
                        .size(tileW, tileH),
                ) {
                    val selectedVeil = if (isSelected && !isDragging && !isDropTarget && ownColor != null) {
                        Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                    } else Modifier
                    Box(
                        Modifier
                            .fillMaxSize()
                            .let { if (picture != null) it.paint(BitmapPainter(picture), contentScale = ContentScale.Crop) else it }
                            .let { if (picture != null && ownColor != null) it.background(ownColor) else it }
                            .then(selectedVeil),
                    ) {
                        // Clear of round corners, as on the car (whose themes' corners need nothing more).
                        Column(
                            Modifier.fillMaxSize().padding(pad),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                dashCardIcon(leaf.cardId),
                                contentDescription = slotLabel(leaf),
                                tint = ownText ?: if (isSelected || isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (tileH < 44.dp) 16.dp else 22.dp),
                            )
                            if (showLabel) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    // A shared slot: its first card and how many more, as a tile is narrow.
                                    if (leaf.more.isEmpty()) cardLabel(leaf.cardId) else "${cardLabel(leaf.cardId)} +${leaf.more.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ownText ?: Color.Unspecified,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (leaf.hideWhenEmpty) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = stringResource(if (leaf.shrinksWhenEmpty) R.string.dash_layout_shrinks_empty else R.string.dash_layout_hides_empty),
                                tint = ownText ?: MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = maxOf(3.dp, inset * 0.6f), end = maxOf(3.dp, inset))
                                    .size(14.dp),
                            )
                        }
                    }
                }
                }
              }
            }

            // 1b. Where a tray card would go: a bar along that side of the card under it.
            dropHint?.let { (leafId, side) ->
                shownGeometry.rectOf(leafId)?.let { r ->
                    val bar = 6f
                    val x = (if (side == AddSide.RIGHT) r.right * scale - bar else r.left * scale)
                    val y = (if (side == AddSide.BELOW) r.bottom * scale - bar else r.top * scale)
                    val w = if (side == AddSide.LEFT || side == AddSide.RIGHT) bar else r.width * scale
                    val h = if (side == AddSide.ABOVE || side == AddSide.BELOW) bar else r.height * scale
                    Box(Modifier.offset(x = x.dp, y = y.dp).size(w.dp, h.dp).zIndex(1f).clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.primary))
                }
            }

            // 2. Draggable divider handles (expanded touch strip so scaled gutters stay easy to grab)
            val minHitDp = 24f
            geometry.dividers.forEach { div ->
                val verticalBar = div.orientation == DividerOrientation.VERTICAL
                val scaledLeft = div.rect.left * scale
                val scaledTop = div.rect.top * scale
                val scaledW = div.rect.width * scale
                val scaledH = div.rect.height * scale

                val hitW = if (verticalBar) maxOf(scaledW, minHitDp) else scaledW
                val hitH = if (verticalBar) scaledH else maxOf(scaledH, minHitDp)
                val hitLeft = if (verticalBar) {
                    (scaledLeft + scaledW / 2f - hitW / 2f).coerceIn(0f, (contentWidthDp * fit.scale - hitW).coerceAtLeast(0f))
                } else {
                    scaledLeft
                }
                val hitTop = if (verticalBar) {
                    scaledTop
                } else {
                    (scaledTop + scaledH / 2f - hitH / 2f).coerceIn(0f, (contentHeightDp * fit.scale - hitH).coerceAtLeast(0f))
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = hitLeft.dp, y = hitTop.dp)
                        .size(hitW.dp, hitH.dp)
                        .pointerInput(div.id, scale, tree, contentWidthDp, contentHeightDp, gapDp) {
                            var bounds: DividerBounds? = null
                            var rawDeltaCarDp = 0f
                            detectDragGestures(
                                onDragStart = {
                                    bounds = dividerBounds(
                                        tree, div.id, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES,
                                    )
                                    rawDeltaCarDp = 0f
                                    draggingDivider = div
                                    draggingDividerDeltaCarDp = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaPx = if (div.splitAxis == SplitAxis.HORIZONTAL) dragAmount.x else dragAmount.y
                                    rawDeltaCarDp += deltaPx / density / scale
                                    draggingDividerDeltaCarDp = bounds?.clampDelta(rawDeltaCarDp) ?: 0f
                                },
                                onDragEnd = {
                                    val finalRaw = rawDeltaCarDp
                                    draggingDivider = null
                                    draggingDividerDeltaCarDp = 0f
                                    if (bounds != null) onCommitDividerLatest(div.id, finalRaw)
                                },
                                onDragCancel = {
                                    draggingDivider = null
                                    draggingDividerDeltaCarDp = 0f
                                },
                            )
                        },
                ) {
                    val active = draggingDivider?.id == div.id
                    val pillW = if (verticalBar) 4.dp else minOf(28.dp, (hitW * 0.5f).dp)
                    val pillH = if (verticalBar) minOf(28.dp, (hitH * 0.5f).dp) else 4.dp
                    Box(
                        Modifier
                            .size(pillW, pillH)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                            ),
                    )
                }
            }

            // 3. Live clamped overlay bar while dragging a divider (tree commits on release only)
            draggingDivider?.let { div ->
                val verticalBar = div.orientation == DividerOrientation.VERTICAL
                val shift = draggingDividerDeltaCarDp * scale
                val barX = if (verticalBar) div.rect.left * scale + shift else div.rect.left * scale
                val barY = if (verticalBar) div.rect.top * scale else div.rect.top * scale + shift
                val barW = if (verticalBar) maxOf(div.rect.width * scale, 4f) else div.rect.width * scale
                val barH = if (verticalBar) div.rect.height * scale else maxOf(div.rect.height * scale, 4f)
                Box(
                    Modifier
                        .offset(x = barX.dp, y = barY.dp)
                        .size(barW.dp, barH.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                )
            }
        }
        }
    }
}

// ---------------------------------------------------------------- card tray (drag a card into the layout)

private data class TrayDrag(val cardId: String, val position: Offset)

/** The canvas's top-left in the root (px) and its scale (canvas dp per car dp). */
internal data class CanvasPlace(val origin: Offset, val scale: Float)

/** A tray card dropped on [targetLeafId] (or tapped, with the selected card): [side] if the drop said, else ask. */
private data class PendingDrop(val cardId: String, val targetLeafId: String, val side: AddSide?)

/** The card under [position] (px in the root) and its nearest side, or null off the canvas. */
@Composable
private fun dropTarget(tree: DashNode, contentW: Float, contentH: Float, gap: Float, place: CanvasPlace, position: Offset): Pair<String, AddSide>? {
    val density = LocalDensity.current.density
    return dropTargetAt(tree, contentW, contentH, place, position, density, gap)
}

internal fun dropTargetAt(tree: DashNode, contentW: Float, contentH: Float, place: CanvasPlace, position: Offset, density: Float, gap: Float = DEFAULT_GUTTER_DP): Pair<String, AddSide>? {
    if (place.scale <= 0f) return null
    val x = (position.x - place.origin.x) / density / place.scale
    val y = (position.y - place.origin.y) / density / place.scale
    val geometry = layoutGeometry(tree, contentW, contentH, gap)
    val leaf = leafAtPoint(geometry, x, y) ?: return null
    val r = geometry.rectOf(leaf.id) ?: return null
    return leaf.id to nearestSide(r.width, r.height, x - r.left, y - r.top)
}

/** The side of a [w] x [h] card closest to the point ([x], [y]) inside it, relative to its size. */
internal fun nearestSide(w: Float, h: Float, x: Float, y: Float): AddSide {
    val fx = if (w > 0f) x / w else 0.5f
    val fy = if (h > 0f) y / h else 0.5f
    return listOf(AddSide.LEFT to fx, AddSide.RIGHT to 1f - fx, AddSide.ABOVE to fy, AddSide.BELOW to 1f - fy).minBy { it.second }.first
}

@Composable
private fun CardTray(
    dragging: String?,
    onTap: (String) -> Unit,
    onDragStart: (String, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_tray_title), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.dash_layout_tray_hint_short),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            (DashCard.entries.map { it.id } + LocalOwnCards.current.keys).forEach { cardId ->
                var origin by remember { mutableStateOf(Offset.Zero) }
                val onDragStartLatest by rememberUpdatedState(onDragStart)
                val onDragLatest by rememberUpdatedState(onDrag)
                val onDragEndLatest by rememberUpdatedState(onDragEnd)
                val onDragCancelLatest by rememberUpdatedState(onDragCancel)
                TrayChip(
                    cardId,
                    Modifier
                        .onGloballyPositioned { origin = it.positionInRoot() }
                        .alpha(if (dragging == cardId) 0.4f else 1f)
                        .pointerInput(cardId) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { at -> onDragStartLatest(cardId, origin + at) },
                                onDrag = { change, amount -> change.consume(); onDragLatest(amount) },
                                onDragEnd = { onDragEndLatest() },
                                onDragCancel = { onDragCancelLatest() },
                            )
                        }
                        .clickable { onTap(cardId) },
                )
            }
        }
    }
}

@Composable
private fun TrayChip(cardId: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(dashCardIcon(cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(cardLabel(cardId), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Where the dropped card goes: Left / Right / Above / Below the card it landed on ([preset] first), or in its place. */
@Composable
private fun DropSideDialog(
    cardId: String,
    targetCardId: String?,
    preset: AddSide,
    onSide: (AddSide) -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(dashCardIcon(cardId), null) },
        title = { Text(stringResource(R.string.dash_layout_drop_title, cardLabel(cardId))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                targetCardId?.let {
                    Text(stringResource(R.string.dash_layout_drop_beside, cardLabel(it)), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Above on top, Left and Right side by side, Below at the bottom: like where they'll go.
                @Composable fun SideButton(side: AddSide, modifier: Modifier = Modifier) {
                    val content: @Composable RowScope.() -> Unit = {
                        Icon(side.icon, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(side.label))
                    }
                    if (side == preset) Button(onClick = { onSide(side) }, modifier, content = content)
                    else OutlinedButton(onClick = { onSide(side) }, modifier, content = content)
                }
                SideButton(AddSide.ABOVE, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SideButton(AddSide.LEFT, Modifier.weight(1f))
                    SideButton(AddSide.RIGHT, Modifier.weight(1f))
                }
                SideButton(AddSide.BELOW, Modifier.fillMaxWidth())
                if (targetCardId != null && targetCardId != cardId) {
                    TextButton(onClick = onReplace, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.dash_layout_drop_replace, cardLabel(targetCardId)))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

// ---------------------------------------------------------------- dialogs & card metadata

/** Which remembered car a layout's copy goes to; [initial] (the layout's own) is picked first. */
@Composable
private fun CopyLayoutDialog(
    headUnits: List<HeadUnitKey>,
    initial: HeadUnitKey,
    onConfirm: (HeadUnitKey) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_copy_to)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                headUnits.forEach { hu ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { picked = hu }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = picked == hu, onClick = { picked = hu })
                        Column(Modifier.weight(1f)) {
                            Text(hu.headUnitName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(R.string.dash_layout_hu_size, hu.widthDp, hu.heightDp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(picked) }) { Text(stringResource(R.string.dash_layout_copy)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
private fun RenameLayoutDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = text.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.dash_layout_rename_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed) }, enabled = trimmed.isNotEmpty()) {
                Text(stringResource(R.string.common_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
private fun CardPickerDialog(
    title: String,
    /** Adding: the side to start with, and the Left / Right / Above / Below choice is shown. Null: changing a card. */
    initialSide: AddSide?,
    onPick: (String, AddSide?) -> Unit,
    onDismiss: () -> Unit,
) {
    var side by remember { mutableStateOf(initialSide) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (side != null) {
                    Text(stringResource(R.string.dash_layout_add_where), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AddSide.entries.forEach { s ->
                            FilterChip(
                                selected = side == s,
                                onClick = { side = s },
                                label = { Text(stringResource(s.label)) },
                                leadingIcon = { Icon(s.icon, null, modifier = Modifier.size(18.dp)) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                }
                (DashCard.entries.map { it.id } + LocalOwnCards.current.keys).forEach { cardId ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(cardId, side) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(dashCardIcon(cardId), null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(cardLabel(cardId), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** The switch for several cards in the selected slot and, while it's on, the button to choose them. */
@Composable
private fun SharedSlotRow(on: Boolean, onToggle: (Boolean) -> Unit, onChoose: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).toggleable(value = on, role = Role.Switch, onValueChange = onToggle).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.ViewCarousel, null,
                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.dash_layout_shared_title), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.dash_layout_shared_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = on, onCheckedChange = null)
        }
        if (on) FilledTonalButton(onClick = onChoose, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.dash_layout_shared_choose))
        }
    }
}

/**
 * The cards sharing a slot: those in it first, in the order they take turns, then the others; and
 * how often they change by themselves. Every change is saved at once, like the editor's others.
 */
@Composable
private fun SlotCardsDialog(leaf: DashNode.Leaf, onChange: (List<String>, Int) -> Unit, onDismiss: () -> Unit) {
    val chosen = leaf.cards
    val all = DashCard.entries.map { it.id } + LocalOwnCards.current.keys
    fun moved(from: Int, to: Int) = chosen.toMutableList().apply { add(to, removeAt(from)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_shared_title)) },
        text = {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxWidth().scrollbar(scroll).verticalScroll(scroll).padding(end = 8.dp)) {
                if (chosen.size > 1) {
                    Text(stringResource(R.string.dash_rotate_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rotateOptions(leaf.rotateSeconds).forEach { (value, label) ->
                            FilterChip(selected = value.toInt() == leaf.rotateSeconds, onClick = { onChange(chosen, value.toInt()) }, label = { Text(label) })
                        }
                    }
                    // Else a slot with, say, a calendar without events and an empty queue seems not to change.
                    Text(stringResource(R.string.dash_layout_shared_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
                // The map never shares its slot.
                (chosen + all.filter { it !in chosen && it != DashCard.MAP.id }).forEach { id ->
                    val i = chosen.indexOf(id)
                    // The last one stays: a slot has to have a card.
                    val canToggle = i < 0 || chosen.size > 1
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                                .toggleable(value = i >= 0, enabled = canToggle, role = Role.Checkbox) { on -> onChange(if (on) chosen + id else chosen - id, leaf.rotateSeconds) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = i >= 0, onCheckedChange = null, enabled = canToggle)
                            Spacer(Modifier.width(10.dp))
                            Text(cardLabel(id), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (i >= 0 && chosen.size > 1) {
                            IconButton(onClick = { onChange(moved(i, i - 1), leaf.rotateSeconds) }, enabled = i > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_up))
                            }
                            IconButton(onClick = { onChange(moved(i, i + 1), leaf.rotateSeconds) }, enabled = i < chosen.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.common_down))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) } },
    )
}

/** Half the width of a Material slider's thumb. */
private val SLIDER_THUMB_HALF = 2.dp

/** A slot's card, or all those sharing it. */
@Composable
private fun slotLabel(leaf: DashNode.Leaf): String = leaf.cards.map { cardLabel(it) }.joinToString(" · ")

@Composable
private fun cardLabel(cardId: String): String = when (cardId) {
    DashCard.MAP.id -> stringResource(R.string.dash_card_map)
    DashCard.MEDIA.id -> stringResource(R.string.dash_card_media)
    DashCard.CALENDAR.id -> stringResource(R.string.dash_card_calendar)
    DashCard.NOTIFICATION.id -> stringResource(R.string.dash_card_notification)
    DashCard.WEATHER.id -> stringResource(R.string.dash_card_weather)
    DashCard.HOME.id -> stringResource(R.string.dash_card_home)
    DashCard.CAR.id -> stringResource(R.string.obd_dash_card)
    DashCard.TRIP.id -> stringResource(R.string.dash_card_trip)
    DashCard.CLOCK.id -> stringResource(R.string.dash_card_clock)
    DashCard.PHONE.id -> stringResource(R.string.dash_card_phone)
    DashCard.SPEED.id -> stringResource(R.string.dash_card_speed)
    DashCard.VISUALIZER.id -> stringResource(R.string.dash_card_visualizer)
    DashCard.MONTH.id -> stringResource(R.string.dash_card_month)
    DashCard.VEHICLE.id -> stringResource(R.string.dash_card_vehicle)
    DashCard.QUEUE.id -> stringResource(R.string.dash_card_queue)
    DashCard.VIDEO.id -> stringResource(R.string.dash_card_video)
    // One of the user's cards, by its own name.
    else -> LocalOwnCards.current[cardId] ?: cardId
}

/** A layout's corners, 0 to [DASH_CORNER_MAX] dp, the theme's marked ([ThemedSlider]). */
@Composable
private fun LayoutCornerSlider(cornerDp: Int?, onChange: (Int?) -> Unit) = ThemedSlider(
    R.string.dash_layout_corners_title, R.string.dash_layout_corners_hint, cornerDp, LocalThemeCorner.current, DASH_CORNER_MAX,
    label = { cornerLabel(it, R.string.dash_layout_corners_theme) }, onChange,
)

/** A layout's gap between cards or its outer margin, 0 to [DASH_GAP_MAX] dp, the theme's marked ([ThemedSlider]). */
@Composable
private fun SpacingSlider(title: Int, hint: Int, dp: Int?, onChange: (Int?) -> Unit) = ThemedSlider(
    title, hint, dp, DEFAULT_GUTTER_DP, DASH_GAP_MAX, label = { stringResource(R.string.dash_layout_spacing_value, it) }, onChange,
)

/**
 * A layout's screen density: Auto (the car's own) at the far left, then [DASH_DENSITY_MIN] to
 * [DASH_DENSITY_MAX] dpi in steps of [DASH_DENSITY_STEP]. Saved when the thumb is let go.
 */
@Composable
private fun DensitySlider(densityDpi: Int?, carDensityDpi: Int, onChange: (Int?) -> Unit) {
    val steps = (DASH_DENSITY_MAX - DASH_DENSITY_MIN) / DASH_DENSITY_STEP + 1 // positions after Auto
    fun toPos(dpi: Int?) = if (dpi == null) 0f else ((dpi - DASH_DENSITY_MIN) / DASH_DENSITY_STEP + 1).toFloat()
    fun toDpi(pos: Float): Int? = Math.round(pos).let { p -> if (p <= 0) null else DASH_DENSITY_MIN + (p - 1) * DASH_DENSITY_STEP }
    var pos by remember(densityDpi) { mutableFloatStateOf(toPos(densityDpi)) }
    val shown = toDpi(pos)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_density_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                shown?.let { stringResource(R.string.dash_layout_density_value, it) }
                    ?: if (carDensityDpi > 0) stringResource(R.string.dash_layout_density_auto_long, carDensityDpi) else stringResource(R.string.dash_layout_density_auto_unknown),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dpi = toDpi(pos); if (dpi != densityDpi) onChange(dpi) },
            valueRange = 0f..steps.toFloat(),
            steps = steps - 1,
        )
        Text(stringResource(R.string.dash_layout_density_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A size of a layout's from 0 to [max] dp ([dp]; null: the theme's, [themeDp]). The theme's own, the
 * default, has a mark on the slider, where the thumb sticks ([snapToTheme]). Saved when it's let go.
 */
@Composable
private fun ThemedSlider(title: Int, hint: Int, dp: Int?, themeDp: Float, max: Int, label: @Composable (Int) -> String, onChange: (Int?) -> Unit) {
    var pos by remember(dp, themeDp) { mutableFloatStateOf(dp?.toFloat() ?: themeDp) }
    val shown = snapToTheme(pos, themeDp, max)
    val haptics = LocalHapticFeedback.current
    val mark = MaterialTheme.colorScheme.primary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                shown?.let { label(it) } ?: stringResource(R.string.dash_layout_spacing_theme, themeDp.roundToInt()),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { raw ->
                val v = snapToTheme(raw, themeDp, max)
                if (v == null && pos != themeDp) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                pos = v?.toFloat() ?: themeDp
            },
            onValueChangeFinished = { val v = snapToTheme(pos, themeDp, max); if (v != dp) onChange(v) },
            valueRange = 0f..max.toFloat(),
            modifier = Modifier.drawBehind {
                // The theme's: a tick under the track, which starts and ends half a thumb in.
                val inset = SLIDER_THUMB_HALF.toPx()
                val along = inset + (size.width - 2 * inset) * themeDp / max
                val x = if (rtl) size.width - along else along
                drawLine(mark, Offset(x, size.height - 6.dp.toPx()), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            },
        )
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A card's own corners: a switch, and while it's on a slider from 0 to [DASH_CORNER_MAX] dp, then
 * Round. Off: the layout's ([layoutCornerDp]), which is also where the slider starts.
 */
@Composable
private fun CardCornerOptions(cornerDp: Int?, layoutCornerDp: Int?, onChange: (Int?) -> Unit) {
    val roundPos = DASH_CORNER_MAX / DASH_CORNER_STEP + 1
    fun toPos(dp: Int) = if (dp >= DASH_CORNER_ROUND) roundPos.toFloat() else (dp / DASH_CORNER_STEP).toFloat()
    fun toDp(pos: Float): Int = Math.round(pos).let { p -> if (p >= roundPos) DASH_CORNER_ROUND else p * DASH_CORNER_STEP }
    var pos by remember(cornerDp) { mutableFloatStateOf(toPos(cornerDp ?: 0)) }
    val start = layoutCornerDp ?: LocalThemeCorner.current.roundToInt()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable { onChange(if (cornerDp == null) start else null) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.RoundedCorner, null,
            tint = if (cornerDp != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.dash_layout_card_own_corners), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (cornerDp != null) {
            Text(cornerLabel(toDp(pos), R.string.dash_layout_corners_layout), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
        }
        Switch(checked = cornerDp != null, onCheckedChange = { on -> onChange(if (on) start else null) })
    }
    if (cornerDp != null) {
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dp = toDp(pos); if (dp != cornerDp) onChange(dp) },
            valueRange = 0f..roundPos.toFloat(),
            steps = roundPos - 1,
        )
    }
}

/** Secondary panel for one card's visual style: background/picture/tint, corners, padding, and visualizer options. */
@Composable
private fun CardStyleDialog(
    leaf: DashNode.Leaf,
    layoutCornerDp: Int?,
    layoutColorArgb: Int?,
    layoutImageId: String?,
    importingImage: Boolean,
    onColorChange: (Int?) -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
    onCornerChange: (Int?) -> Unit,
    onPadChange: (Int) -> Unit,
    onChannelChange: (Mix) -> Unit,
    onBarColorsChange: (String?) -> Unit,
    onShowArtChange: (Boolean) -> Unit,
    onArtOpacityChange: (Int) -> Unit,
    onBorderChange: (Int?, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(dashCardIcon(leaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dash_layout_card_style_title, slotLabel(leaf)))
            }
        },
        text = {
            val scroll = rememberScrollState()
            Column(
                Modifier.fillMaxWidth().scrollbar(scroll).verticalScroll(scroll).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // First: with the art on, the background under it matters less.
                if (leaf.cards.any(::cardTakesArt)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(value = leaf.showArt, role = Role.Checkbox, onValueChange = onShowArtChange)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = leaf.showArt, onCheckedChange = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.dash_layout_card_show_art),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (leaf.showArt) ArtOpacitySlider(leaf.artOpacity, onArtOpacityChange)
                    HorizontalDivider()
                }
                if (cardTakesColor(leaf.cardId)) {
                    val hasPicture = resolveCardImage(leaf.imageId, layoutImageId) != null
                    CardColorPicker(
                        title = stringResource(if (hasPicture) R.string.dash_layout_bg_tint_title else R.string.dash_layout_bg_title),
                        opacityTitle = stringResource(if (hasPicture) R.string.dash_layout_bg_tint_strength else R.string.dash_layout_bg_opacity),
                        colorArgb = leaf.colorArgb,
                        defaultLabel = stringResource(if (layoutColorArgb != null && leaf.imageId == null) R.string.dash_layout_bg_layout else R.string.dash_layout_bg_theme),
                        onChange = onColorChange,
                        imageId = leaf.imageId,
                        inheritedPictureLabel = if (leaf.imageId == null && layoutImageId != null) stringResource(R.string.dash_layout_bg_layout) else null,
                        importingImage = importingImage,
                        onPickImage = onPickImage,
                        onRemoveImage = onRemoveImage,
                    )
                    HorizontalDivider()
                }
                CardCornerOptions(leaf.cornerDp, layoutCornerDp, onCornerChange)
                CardPadSlider(leaf.padDp, onPadChange)
                HorizontalDivider()
                CardBorderPicker(leaf.borderArgb, leaf.borderDp, onBorderChange)
                if (DashCard.VISUALIZER.id in leaf.cards) {
                    HorizontalDivider()
                    VisualizerChannelPicker(leaf.channel, onChannelChange)
                    VisualizerBarColorsPicker(leaf.barColors, onBarColorsChange)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) }
        },
    )
}

private const val CARD_PAD_STEP = 4

/** The album art's strength, [ART_OPACITY_STEP]% to 100%. */
@Composable
private fun ArtOpacitySlider(percent: Int, onChange: (Int) -> Unit) {
    val steps = 100 / ART_OPACITY_STEP
    fun toPercent(pos: Float) = clampArtOpacity(pos.roundToInt() * ART_OPACITY_STEP)
    var pos by remember(percent) { mutableFloatStateOf(percent.toFloat() / ART_OPACITY_STEP) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_card_art_opacity), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.dash_layout_percent_value, toPercent(pos)), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val p = toPercent(pos); if (p != percent) onChange(p) },
            valueRange = 1f..steps.toFloat(),
            steps = steps - 2,
        )
    }
}

/**
 * A thin bar on the right edge while [state]'s content is taller than its box, so it's clear there is
 * more below. Goes before [verticalScroll] in the chain, so it's drawn over the box, not the content.
 */
@Composable
private fun Modifier.scrollbar(state: ScrollState): Modifier {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    return drawWithContent {
        drawContent()
        val max = state.maxValue
        if (max <= 0 || max == Int.MAX_VALUE) return@drawWithContent
        val view = size.height
        val thumb = (view * view / (view + max)).coerceIn(minOf(32.dp.toPx(), view), view)
        val top = (view - thumb) * state.value / max
        val w = 4.dp.toPx()
        // On the end edge, where the callers leave room for it.
        val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - w
        drawRoundRect(color, Offset(x, top), Size(w, thumb), CornerRadius(w / 2))
    }
}

/** The line around a card: none or a colour, then its width (1..[MAX_CARD_BORDER] dp). */
@Composable
private fun CardBorderPicker(colorArgb: Int?, widthDp: Int, onChange: (Int?, Int) -> Unit) {
    val on = colorArgb != null && widthDp > 0
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.dash_layout_card_border_title), style = MaterialTheme.typography.titleSmall)
        FilterChip(selected = !on, onClick = { onChange(null, 0) }, label = { Text(stringResource(R.string.dash_layout_card_pad_none)) })
        ColorSwatchGrid(colorArgb = colorArgb.takeIf { on }, onSelect = { swatch ->
            onChange(swatch or (0xFF shl 24), if (on) widthDp else DEFAULT_CARD_BORDER)
        })
        if (on) {
            var pos by remember(widthDp) { mutableFloatStateOf(widthDp.toFloat()) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dash_layout_card_border_width), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.dash_layout_spacing_value, pos.roundToInt()), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = pos,
                onValueChange = { pos = it },
                onValueChangeFinished = { val w = pos.roundToInt(); if (w != widthDp) onChange(colorArgb, w) },
                valueRange = 1f..MAX_CARD_BORDER.toFloat(),
                steps = MAX_CARD_BORDER - 2,
            )
        }
    }
}

/** Per-card padding inside its slot: 0 ("None") to [MAX_CARD_PAD] dp in steps of [CARD_PAD_STEP]. */
@Composable
private fun CardPadSlider(padDp: Int, onChange: (Int) -> Unit) {
    val maxStep = MAX_CARD_PAD / CARD_PAD_STEP
    fun toPos(dp: Int) = (dp.toFloat() / CARD_PAD_STEP).coerceIn(0f, maxStep.toFloat())
    fun toDp(pos: Float) = (pos.roundToInt() * CARD_PAD_STEP).coerceIn(0, MAX_CARD_PAD)
    var pos by remember(padDp) { mutableFloatStateOf(toPos(padDp)) }
    val shown = toDp(pos)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_card_pad_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                if (shown == 0) stringResource(R.string.dash_layout_card_pad_none)
                else stringResource(R.string.dash_layout_spacing_value, shown),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dp = toDp(pos); if (dp != padDp) onChange(dp) },
            valueRange = 0f..maxStep.toFloat(),
            steps = maxStep - 1,
        )
    }
}

/** Visualizer channel choice: Left / Mono / Right. */
@Composable
private fun VisualizerChannelPicker(channel: Mix, onChange: (Mix) -> Unit) {
    val options = listOf(
        Mix.LEFT to R.string.dash_layout_viz_channel_left,
        Mix.MONO to R.string.dash_layout_viz_channel_mono,
        Mix.RIGHT to R.string.dash_layout_viz_channel_right,
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.dash_layout_viz_channel_title), style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { idx, (mix, labelRes) ->
                SegmentedButton(
                    selected = channel == mix,
                    onClick = { onChange(mix) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                    label = { Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        Text(
            stringResource(R.string.dash_layout_viz_channel_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Visualizer per-card bar colours: App's setting, Spectrum, Theme, or a chosen colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualizerBarColorsPicker(barColors: String?, onChange: (String?) -> Unit) {
    var colorDialogOpen by remember { mutableStateOf(false) }
    val customArgb = barColors?.let(::decodeColor)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.dash_layout_viz_bars_title), style = MaterialTheme.typography.titleSmall)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = barColors == null,
                onClick = { onChange(null) },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_app)) },
            )
            FilterChip(
                selected = barColors == BARS_SPECTRUM,
                onClick = { onChange(BARS_SPECTRUM) },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_spectrum)) },
            )
            FilterChip(
                selected = barColors == BARS_THEME,
                onClick = { onChange(BARS_THEME) },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_theme)) },
            )
            FilterChip(
                selected = customArgb != null,
                onClick = { colorDialogOpen = true },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_color)) },
                leadingIcon = if (customArgb != null) {
                    {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(withOpacity(customArgb, 100)))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                } else null,
            )
        }
    }
    if (colorDialogOpen) {
        BarColorPickerDialog(
            currentArgb = customArgb,
            onPick = { argb ->
                colorDialogOpen = false
                onChange(encodeColor(withOpacity(argb, 100)))
            },
            onDismiss = { colorDialogOpen = false },
        )
    }
}

/** Swatch + Custom HSV colour picker dialog for visualizer bar colours. */
@Composable
private fun BarColorPickerDialog(
    currentArgb: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var customOpen by remember { mutableStateOf(false) }
    val customSelected = isCustomCardColor(currentArgb)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_viz_bars_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ColorSwatchGrid(colorArgb = currentArgb, onSelect = onPick)
                FilterChip(
                    selected = customSelected,
                    onClick = { customOpen = true },
                    label = { Text(stringResource(R.string.dash_layout_bg_custom)) },
                    leadingIcon = if (customSelected && currentArgb != null) {
                        {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(withOpacity(currentArgb, 100)))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                            )
                        }
                    } else null,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
    if (customOpen) {
        CustomColorDialog(
            initialArgb = currentArgb,
            onConfirm = { picked ->
                customOpen = false
                onPick(picked)
            },
            onDismiss = { customOpen = false },
        )
    }
}

/** Shared grid of preset [CARD_SWATCHES] used by both background/tint and visualizer bar colour pickers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSwatchGrid(colorArgb: Int?, onSelect: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CARD_SWATCHES.forEach { swatch ->
            val selected = colorArgb != null && (colorArgb and 0x00FFFFFF) == (swatch and 0x00FFFFFF)
            val swatchHex = "#%06X".format(swatch and 0x00FFFFFF)
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(swatch))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .semantics { contentDescription = swatchHex }
                    .selectable(selected = selected, role = Role.RadioButton) {
                        onSelect(swatch)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = readableOn(Color(swatch)) ?: MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Shared background colour and picture picker for both the Card style panel and the Layout tab:
 * a null/default choice ("Layout's" or "Theme"), round preset swatches, a "Custom…" HSV dialog,
 * an opacity / tint-strength slider (enabled only when a colour is set), and a Picture row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardColorPicker(
    title: String,
    opacityTitle: String,
    colorArgb: Int?,
    defaultLabel: String,
    onChange: (Int?) -> Unit,
    imageId: String?,
    inheritedPictureLabel: String?,
    importingImage: Boolean,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
) {
    var customOpen by remember { mutableStateOf(false) }
    val customSelected = isCustomCardColor(colorArgb)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = colorArgb == null,
                onClick = { onChange(null) },
                label = { Text(defaultLabel) },
            )
            FilterChip(
                selected = customSelected,
                onClick = { customOpen = true },
                label = { Text(stringResource(R.string.dash_layout_bg_custom)) },
                leadingIcon = if (customSelected && colorArgb != null) {
                    {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(withOpacity(colorArgb, 100)))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                } else null,
            )
        }
        ColorSwatchGrid(colorArgb = colorArgb, onSelect = { swatch -> onChange(pickSwatchColor(colorArgb, swatch)) })
        val opacityEnabled = colorArgb != null
        val savedOpacity = colorArgb?.let(::opacityOf) ?: 100
        var opacityPos by remember(colorArgb) { mutableFloatStateOf(savedOpacity.toFloat()) }
        val shownPct = opacityPos.roundToInt().coerceIn(0, 100)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                opacityTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (opacityEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.dash_layout_percent_value, shownPct),
                style = MaterialTheme.typography.titleSmall,
                color = if (opacityEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = opacityPos,
            onValueChange = { opacityPos = it },
            onValueChangeFinished = {
                if (colorArgb != null) {
                    val pct = opacityPos.roundToInt().coerceIn(0, 100)
                    if (pct != savedOpacity) onChange(withOpacity(colorArgb, pct))
                }
            },
            valueRange = 0f..100f,
            enabled = opacityEnabled,
        )
        CardPictureRow(
            imageId = imageId,
            inheritedLabel = inheritedPictureLabel,
            importing = importingImage,
            onChoose = onPickImage,
            onRemove = onRemoveImage,
        )
    }
    if (customOpen) {
        CustomColorDialog(
            initialArgb = colorArgb,
            onConfirm = { picked ->
                customOpen = false
                onChange(picked)
            },
            onDismiss = { customOpen = false },
        )
    }
}

/** Picture chooser row under Background/Tint: header + optional thumbnail, Choose… and Remove buttons. */
@Composable
private fun CardPictureRow(
    imageId: String?,
    inheritedLabel: String?,
    importing: Boolean,
    onChoose: () -> Unit,
    onRemove: () -> Unit,
) {
    val thumb = rememberCardImage(imageId)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.dash_layout_picture_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (imageId != null) {
                Box(
                    Modifier
                        .size(44.dp, 28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .let { if (thumb != null) it.paint(BitmapPainter(thumb), contentScale = ContentScale.Crop) else it }
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                )
            } else if (inheritedLabel != null) {
                Text(
                    inheritedLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onChoose,
                enabled = !importing,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(stringResource(R.string.dash_layout_picture_choose))
            }
            if (imageId != null) {
                TextButton(
                    onClick = onRemove,
                    enabled = !importing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.dash_layout_remove))
                }
            }
        }
    }
}

private val HUE_RAINBOW = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
    Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
)

/** Compact HSV custom colour picker, keeping the caller's non-zero opacity (100 % when none was set). */
@Composable
private fun CustomColorDialog(
    initialArgb: Int?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val startHsv = remember(initialArgb) { argbToHsv(initialArgb ?: DEFAULT_CUSTOM_COLOR) }
    val opacity = remember(initialArgb) { initialArgb?.let(::opacityOf)?.takeIf { it > 0 } ?: 100 }
    var hue by remember(initialArgb) { mutableFloatStateOf(startHsv.hue) }
    var sat by remember(initialArgb) { mutableFloatStateOf(startHsv.saturation) }
    var value by remember(initialArgb) { mutableFloatStateOf(startHsv.value) }
    val previewOpaque = hsvToArgb(hue, sat, value, opacityPercent = 100)
    val previewFinal = withOpacity(previewOpaque, opacity)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_bg_custom_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(previewOpaque))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "#%06X".format(previewOpaque and 0x00FFFFFF),
                        style = MaterialTheme.typography.titleSmall,
                        color = readableOn(Color(previewOpaque)) ?: MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dash_layout_color_hue), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.dash_layout_color_hue_value, hue.roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Brush.horizontalGradient(HUE_RAINBOW)))
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dash_layout_color_saturation), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.dash_layout_percent_value, (sat * 100f).roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0f..1f)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dash_layout_color_brightness), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.dash_layout_percent_value, (value * 100f).roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = value, onValueChange = { value = it }, valueRange = 0f..1f)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(previewFinal) }) { Text(stringResource(R.string.common_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** Starting colour when opening Custom… from Theme / Layout's (saturated enough for Hue to show right away). */
private const val DEFAULT_CUSTOM_COLOR = 0xFF1F3A5F.toInt()

/** The corners of the car's theme, in dp: a layout's unless set, and where a card's own start. */
private val LocalThemeCorner = staticCompositionLocalOf { CarDimens().cardRadius.value }

/** A card's shape on the phone's canvas, drawn [scale] times the car's size; null: the theme's corners ([themeDp]). */
private fun phoneCardShape(cornerDp: Int?, themeDp: Float, scale: Float) = when {
    cornerDp != null && cornerDp >= DASH_CORNER_ROUND -> RoundedCornerShape(50)
    else -> RoundedCornerShape(((cornerDp?.toFloat() ?: themeDp) * scale).dp)
}

/** The "connected now" light on a head unit: green, readable on light and dark backgrounds. */
private val CONNECTED_GREEN = androidx.compose.ui.graphics.Color(0xFF2EA043)

/** What a delete confirmation is for: layout [layoutId] named [name], or (layoutId null) all of [key], named [name] after its car. */
private data class RemoveTarget(
    val key: HeadUnitKey,
    val layoutId: String?,
    val name: String,
)
