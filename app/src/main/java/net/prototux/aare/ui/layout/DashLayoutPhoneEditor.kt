package net.prototux.aare.ui.layout

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.ui.car.CardImages
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.FaceCard
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.LocalOwnCards
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.defaultDashLayout
import net.prototux.aare.ui.car.nextLayoutId
import net.prototux.aare.ui.car.nextLayoutName
import net.prototux.aare.ui.theme.CarThemes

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

/** What a delete confirmation is for: layout [layoutId] named [name], or (layoutId null) all of [key], named [name] after its car. */
private data class RemoveTarget(
    val key: HeadUnitKey,
    val layoutId: String?,
    val name: String,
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
