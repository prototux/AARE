package net.prototux.aare.media

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.LocalCarDimens
import kotlinx.coroutines.delay
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.theme.buttonColors

/**
 * Full-screen UI of one media app: a top bar (back, title or tabs, search, now playing) over the
 * browse tree, the now-playing view, the queue or the search keyboard.
 */
@Composable
internal fun MediaAppScreen(
    hub: DefaultMediaHub, app: MediaApp, driving: Boolean, modifier: Modifier,
    onShowVideo: (() -> Unit)? = null, onOpenApp: (() -> Unit)? = null,
) {
    val openedAtMove = remember(app.service) { CarFocusVisibility.knobMoves }
    val screenFocus = remember(app.service) { FocusRequester() }
    var screenHasFocus by remember(app.service) { mutableStateOf(false) }
    LaunchedEffect(app.service) { hub.select(app) }
    val current by hub.connection.collectAsState()
    val connection = current?.takeIf { it.app.service == app.service }
    if (connection == null) {
        Placeholder(stringResource(R.string.media_connecting_to, app.label), loading = true, modifier = modifier.background(MaterialTheme.colorScheme.background))
        return
    }
    val ui = remember(connection) { hub.uiFor(connection) }
    val status by connection.status.collectAsState()
    val source by connection.state.collectAsState()

    LaunchedEffect(status) { (status as? MediaConnection.Status.Ready)?.let(ui::onReady) }
    // subscribe to the levels the user can see, so lists refresh when the app changes them
    val watched = ui.watched
    LaunchedEffect(connection, watched) { connection.watch(watched) }
    // Opening the app: Now playing if it's playing. On a car with a knob, also for a paused track
    // (its play/pause takes the focus, see NowPlayingView), so the track info is waited for, up to
    // OPEN_NOW_PLAYING_MS, unless the knob moves first. Without a knob, decided at once, as before.
    val hasInfo = source.info != null
    val playing = source.info?.playing == true
    val knob = CarFocusVisibility.rotary && CarFocusVisibility.keyInput
    LaunchedEffect(ui, hasInfo, playing) {
        if (ui.opened || (knob && !hasInfo)) return@LaunchedEffect
        val openNowPlaying = shouldOpenNowPlaying(
            opened = ui.opened, hasInfo = hasInfo, playing = playing,
            rotary = CarFocusVisibility.rotary, keyInput = CarFocusVisibility.keyInput,
            view = ui.view, hasStack = ui.stack.isNotEmpty(),
            knobUnmoved = CarFocusVisibility.knobMoves == openedAtMove,
        )
        ui.opened = true
        if (openNowPlaying) ui.view = MediaView.NOW_PLAYING
    }
    LaunchedEffect(ui, status) {
        if (!ui.opened && status !is MediaConnection.Status.Connecting) {
            delay(OPEN_NOW_PLAYING_MS)
            ui.opened = true
        }
    }
    // No library to show, and since the last time its player went too: what can be done with it, not an empty player.
    LaunchedEffect(ui) {
        if (connection.status.value is MediaConnection.Status.ControlsOnly && connection.state.value.info == null && ui.view != MediaView.BROWSE) {
            ui.view = MediaView.BROWSE
            ui.playerShown = false
        }
    }
    // No library to show: to its player, as soon as there is one.
    LaunchedEffect(ui, status, hasInfo) {
        if (status is MediaConnection.Status.ControlsOnly && hasInfo && !ui.playerShown) {
            ui.playerShown = true
            if (ui.view == MediaView.BROWSE) ui.view = MediaView.NOW_PLAYING
        }
    }
    // While connecting, the screen has nothing to focus and the knob's focus can fall back to the
    // rail; once content arrives (outside Now playing, which focuses play/pause itself), it's
    // pulled back in, unless the knob has moved since.
    val level = ui.level
    val itemCount = level?.loader?.items?.size ?: 0
    val hasError = level?.loader?.error != null
    LaunchedEffect(status, hasInfo, ui.view, level, itemCount, hasError) {
        if (ui.view == MediaView.NOW_PLAYING || !knob) return@LaunchedEffect
        withFrameNanos { }
        if (ui.view != MediaView.NOW_PLAYING && !screenHasFocus && CarFocusVisibility.knobMoves == openedAtMove) {
            runCatching { screenFocus.requestFocus() }
        }
    }
    BackHandler(enabled = ui.canGoBack) { ui.back() }

    // With a visualizer, now playing takes the whole screen: the bar's two buttons float over it.
    // Not while driving: the visual is off then, and the usual top bar is back.
    @Suppress("UNUSED_EXPRESSION") hub.visualSettings // recompose when they change
    val floating = ui.view == MediaView.NOW_PLAYING && NowPlayingVisuals.onNowPlaying(hub.settings.nowPlayingVisual, driving) != null
    Box(
        modifier
            .background(MaterialTheme.colorScheme.background)
            .onFocusChanged { screenHasFocus = it.hasFocus }
            .focusRequester(screenFocus),
    ) {
    // First for the knob (a turn either way reaches the screen below), drawn on top.
    if (floating) FloatingBar(ui, Modifier.zIndex(1f))
    Column(Modifier.fillMaxSize()) {
        if (!floating) TopBar(app, ui, status, source, onShowVideo, onOpenApp.takeUnless { driving })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = ui.view,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "media-view",
            ) { view ->
                when (view) {
                    MediaView.BROWSE -> BrowseBody(hub, ui, status, source, driving, onOpenApp)
                    MediaView.NOW_PLAYING -> NowPlayingView(
                        hub, connection, source, driving, floatingBar = floating, canBrowse = status !is MediaConnection.Status.ControlsOnly,
                    ) { ui.view = it }
                    MediaView.QUEUE -> QueueView(connection, source) { ui.view = MediaView.NOW_PLAYING }
                    MediaView.SEARCH -> SearchView(ui, driving)
                }
            }
        }
    }
    }
}

/** The top bar's back and library buttons, floating in the corners over now playing. */
@Composable
private fun FloatingBar(ui: MediaUi, modifier: Modifier) {
    val scrim = Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape)
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), onClick = ui::back, modifier = scrim)
        Spacer(Modifier.weight(1f))
        CircleButton(Icons.Rounded.LibraryMusic, stringResource(R.string.media_action_browse), onClick = { ui.opened = true; ui.view = MediaView.BROWSE }, modifier = scrim)
    }
}

@Composable
private fun TopBar(
    app: MediaApp, ui: MediaUi, status: MediaConnection.Status, source: SourceState,
    onShowVideo: (() -> Unit)?, onOpenApp: (() -> Unit)?,
) {
    val d = LocalCarDimens.current
    val controlsOnly = status is MediaConnection.Status.ControlsOnly
    Row(
        Modifier.fillMaxWidth().height(d.touchTarget + 16.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui.canGoBack) {
            CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), onClick = ui::back)
        } else {
            Box(Modifier.size(d.touchTarget), contentAlignment = Alignment.Center) { AppBadge(app, 48) }
        }
        Spacer(Modifier.width(12.dp))
        val tabs = ui.tabs
        Box(Modifier.weight(1f)) {
            when {
                ui.view == MediaView.NOW_PLAYING -> Title(app.label)
                ui.view == MediaView.QUEUE -> Title(stringResource(R.string.media_queue_title))
                ui.view == MediaView.SEARCH -> Title(ui.query.ifEmpty { stringResource(R.string.media_search_app, app.label) })
                ui.stack.isNotEmpty() -> Title(ui.stack.last().title)
                !tabs.isNullOrEmpty() -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tabs.forEachIndexed { i, item -> Pill(item.titleText, selected = i == ui.tab, onClick = { ui.selectTab(i) }) }
                }
                else -> Title(app.label)
            }
        }
        if (controlsOnly && onOpenApp != null && ui.view != MediaView.SEARCH) {
            CircleButton(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.media_action_open_app, app.label), onClick = onOpenApp)
        } else if (onShowVideo != null && ui.view != MediaView.SEARCH) {
            CircleButton(Icons.Rounded.OndemandVideo, stringResource(R.string.media_action_show_video), onClick = onShowVideo)
        }
        val ready = status as? MediaConnection.Status.Ready
        if (ready?.searchSupported == true && ui.view == MediaView.BROWSE) {
            CircleButton(Icons.Rounded.Search, stringResource(R.string.media_action_search), onClick = { ui.opened = true; ui.view = MediaView.SEARCH })
        }
        if (ui.view == MediaView.NOW_PLAYING && !controlsOnly) {
            CircleButton(Icons.Rounded.LibraryMusic, stringResource(R.string.media_action_browse), onClick = { ui.opened = true; ui.view = MediaView.BROWSE })
        } else if (ui.view == MediaView.BROWSE && source.info != null) {
            NowPlayingChip(source) { ui.opened = true; ui.view = MediaView.NOW_PLAYING }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun AppBadge(app: MediaApp, sizeDp: Int) {
    if (app.icon != null) {
        Image(app.icon.asImageBitmap(), app.label, Modifier.size(sizeDp.dp).clip(CircleShape))
    } else {
        Box(Modifier.size(sizeDp.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Text(app.label.take(1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** Small "now playing" shortcut: the art with an equalizer badge. */
@Composable
private fun NowPlayingChip(source: SourceState, onClick: () -> Unit) {
    val info = source.info ?: return
    val (bg, fg) = buttonColors(solid = true, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
    Row(
        Modifier.height(64.dp).clip(MaterialTheme.shapes.extraLarge).background(bg)
            .carClickable(MaterialTheme.shapes.extraLarge, onClick = onClick).padding(start = 8.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtBox(info.art, Icons.Rounded.MusicNote, Modifier.size(48.dp), CircleShape)
        Spacer(Modifier.width(12.dp))
        ButtonIcon(
            if (info.playing) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow, stringResource(R.string.media_now_playing_label),
            tint = fg, modifier = Modifier.size(32.dp),
        )
    }
}

// ---------------------------------------------------------------- browse

@Composable
private fun BrowseBody(
    hub: DefaultMediaHub, ui: MediaUi, status: MediaConnection.Status, source: SourceState,
    driving: Boolean, onOpenApp: (() -> Unit)?,
) {
    val level = ui.level
    Column(Modifier.fillMaxSize()) {
        val error = (status as? MediaConnection.Status.Failed)?.error ?: source.error
        if (error != null) {
            ErrorCard(
                error,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                onRetry = if (status is MediaConnection.Status.Failed) ui.connection::retry else null,
            )
        }
        when {
            level != null -> BrowseLevel(hub, ui, level)
            status is MediaConnection.Status.Connecting -> Placeholder(stringResource(R.string.media_connecting_to, ui.connection.app.label), loading = true)
            status is MediaConnection.Status.Failed -> Unit
            status is MediaConnection.Status.ControlsOnly -> NoLibrary(ui, source, driving, onOpenApp)
            else -> Placeholder(stringResource(R.string.common_loading), loading = true)
        }
    }
}

/**
 * An app that opens its library to Android Auto alone: what can be done with it from here, in the
 * place of a list. [onOpenApp] is null when phone apps can't open on the car screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoLibrary(ui: MediaUi, source: SourceState, driving: Boolean, onOpenApp: (() -> Unit)?) {
    val app = ui.connection.app
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        AppBadge(app, 96)
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.media_no_library, app.label), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(if (onOpenApp != null) R.string.media_no_library_open_app else R.string.media_no_library_controls),
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (source.info != null) {
                Pill(stringResource(R.string.media_now_playing_label), selected = true, onClick = { ui.view = MediaView.NOW_PLAYING }, icon = Icons.Rounded.GraphicEq)
            } else {
                Pill(stringResource(R.string.media_action_play), selected = true, icon = Icons.Rounded.PlayArrow,
                    onClick = { ui.playerShown = true; ui.connection.playPause(); ui.view = MediaView.NOW_PLAYING })
            }
            if (onOpenApp != null && !driving) {
                Pill(stringResource(R.string.media_action_open_app, app.label), selected = false, onClick = onOpenApp, icon = Icons.AutoMirrored.Rounded.OpenInNew)
            }
        }
    }
}

/**
 * One level as a single lazy grid: grid sections take one cell per item, list rows and headers
 * span the whole line, so mixed levels (albums grid, then tracks list) scroll as one.
 */
@Composable
private fun BrowseLevel(hub: DefaultMediaHub, ui: MediaUi, level: Level) {
    val loader = level.loader
    LaunchedEffect(level) {
        if (loader.items.isEmpty() && !loader.end) loader.loadMore()
    }
    val items = loader.items
    if (items.isEmpty()) {
        when {
            loader.error != null -> ErrorCard(loader.error!!, Modifier.fillMaxWidth().padding(16.dp), onRetry = loader::retry)
            loader.loading || !loader.end -> Placeholder(stringResource(R.string.common_loading), loading = true)
            else -> Placeholder(stringResource(R.string.media_nothing_here), loading = false, icon = Icons.Rounded.Folder)
        }
        return
    }
    val sections = remember(items, level.hints) { sections(items.map { it.entryHints() }, level.hints) }
    // load the next page when the user nears the end
    LaunchedEffect(level, loader) {
        snapshotFlow { (level.grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to level.grid.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (last >= total - 10) loader.loadMore() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(170.dp),
        state = level.grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sections.forEach { section ->
            if (section.title != null) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") { SectionTitle(section.title) }
            }
            section.indices.forEach { i ->
                val item = items[i]
                if (section.style.isGrid) {
                    item(key = "${i}_${item.mediaId}", contentType = "tile") { Tile(hub, item, section.style) { ui.open(item) } }
                } else {
                    item(key = "${i}_${item.mediaId}", span = { GridItemSpan(maxLineSpan) }, contentType = "row") {
                        ItemRow(hub, item, section.style) { ui.open(item) }
                    }
                }
            }
        }
        if (loader.loading) {
            item(span = { GridItemSpan(maxLineSpan) }) { Placeholder("", loading = true, modifier = Modifier.height(96.dp)) }
        }
        // a later page failed: say so at the end, retrying only that page
        loader.error?.let { e ->
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "more-error") {
                ErrorCard(
                    e.copy(message = stringResource(R.string.media_couldnt_load_more)),
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    onRetry = loader::retryMore,
                )
            }
        }
    }
}

private fun placeholderFor(item: MediaItem) = when {
    item.isBrowsableItem -> Icons.Rounded.Album
    else -> Icons.Rounded.MusicNote
}

@Composable
private fun ItemRow(hub: DefaultMediaHub, item: MediaItem, style: ContentStyle, onClick: () -> Unit) {
    val md = item.mediaMetadata
    val art = rememberArt(hub.art, md.artworkUri, md.artworkData, hub.connection.value?.packageName, 192)
    Row(
        Modifier.fillMaxWidth().heightIn(min = LocalCarDimens.current.touchTarget).clip(MaterialTheme.shapes.medium)
            .carClickable(MaterialTheme.shapes.medium, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (style.isCategory) {
            // category icons are monochrome glyphs: tint them instead of framing them like art
            val tint = MaterialTheme.colorScheme.primary
            if (art != null) Icon(art.asImageBitmap(), null, tint = tint, modifier = Modifier.size(40.dp))
            else Icon(Icons.Rounded.Folder, null, tint = tint, modifier = Modifier.size(40.dp))
        } else {
            ArtBox(art, placeholderFor(item), Modifier.size(64.dp), MaterialTheme.shapes.small)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.isExplicit) ExplicitBadge()
                Text(item.titleText, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val sub = item.subtitleText
            if (sub.isNotEmpty() && !style.isCategory) {
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            item.completion?.let { done ->
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { done }, modifier = Modifier.width(120.dp).height(4.dp).clip(RoundedCornerShape(2.dp)))
            }
        }
        if (item.isBrowsableItem) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun Tile(hub: DefaultMediaHub, item: MediaItem, style: ContentStyle, onClick: () -> Unit) {
    val md = item.mediaMetadata
    val art = rememberArt(hub.art, md.artworkUri, md.artworkData, hub.connection.value?.packageName, 384)
    if (style.isCategory) {
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
                .carClickable(MaterialTheme.shapes.medium, onClick = onClick).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val tint = MaterialTheme.colorScheme.primary
            if (art != null) Icon(art.asImageBitmap(), null, tint = tint, modifier = Modifier.size(48.dp))
            else Icon(Icons.Rounded.Folder, null, tint = tint, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(10.dp))
            Text(item.titleText, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .carClickable(MaterialTheme.shapes.medium, onClick = onClick).padding(bottom = 8.dp),
    ) {
        ArtBox(art, placeholderFor(item), Modifier.fillMaxWidth().aspectRatio(1f), MaterialTheme.shapes.medium)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            if (item.isExplicit) ExplicitBadge()
            Text(item.titleText, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val sub = item.subtitleText
        if (sub.isNotEmpty()) {
            Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
private fun ExplicitBadge() {
    Box(
        Modifier.padding(end = 8.dp).size(24.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        // surfaceContainerHighest: opaque in every theme (a glass theme's surface is translucent).
        Text("E", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.surfaceContainerHighest)
    }
}

private const val OPEN_NOW_PLAYING_MS = 2_000L
