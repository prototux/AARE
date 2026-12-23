package net.prototux.aare.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.media.CarKeyboard
import net.prototux.aare.media.CircleButton
import net.prototux.aare.media.Placeholder
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.buttonColors
import net.prototux.aare.ui.theme.buttonShape

/** The Live TV page's lists. Favourites first: with thousands of channels, they're the ones that matter. */
enum class LiveTab { FAVORITES, RECENT, SEARCH, ALL }

/**
 * What the Live TV page remembers while AARE runs (the tab, the search), and the channels
 * watched last, kept in the settings. Main thread.
 */
internal object LiveTvMemory {
    var tab = LiveTab.FAVORITES
    var query = ""

    fun recent(settings: Settings): List<String> = settings.liveTvRecent.split(',').filter { it.isNotBlank() }

    /** [channelId] was just played: first in Recent. */
    fun played(settings: Settings, channelId: String) {
        settings.liveTvRecent = recentWith(recent(settings), channelId).joinToString(",")
    }
}

/** [recent] with [id] moved (or added) to the front, at most [RECENT_CHANNELS] long. */
internal fun recentWith(recent: List<String>, id: String): List<String> = (listOf(id) + recent.filter { it != id }).take(RECENT_CHANNELS)

/** The player's item for [channel]; [VideoItem.liveChannelId] makes it open a live stream. */
internal fun liveItem(channel: JellyfinChannel) =
    VideoItem("jellyfin-live:${channel.id}", channel.name, channel.nowPlaying, liveChannelId = channel.id)

/**
 * Jellyfin's Live TV on the car screen: Favourites (hearted in Jellyfin, or starred here), the
 * channels watched last, a search (the car keyboard; the server searches), and every channel a
 * page at a time. Like the other Videos lists it is for parked use or passenger mode
 * ([VideosScreen] decides). [onPlay] gets the channel and the list it was picked from, which
 * next and previous step through.
 */
@Composable
internal fun LiveTvPane(client: JellyfinClient, settings: Settings, onPlay: (VideoItem, List<VideoItem>) -> Unit, modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(LiveTvMemory.tab) }
    /** Stars pressed here, until the lists load them from the server again. */
    val starred = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    fun star(c: JellyfinChannel) {
        val now = !(starred[c.id] ?: c.favorite)
        starred[c.id] = now
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.setFavorite(c.id, now) } }
                .onFailure { starred[c.id] = !now; DiagLog.add("live tv: couldn't change the favourite: ${it.message}") }
        }
    }
    fun play(c: JellyfinChannel, list: List<JellyfinChannel>) = onPlay(liveItem(c), list.map(::liveItem))

    androidx.compose.runtime.CompositionLocalProvider(LocalLiveClient provides client) { Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabChip(Icons.Rounded.Star, stringResource(R.string.live_tv_favorites), tab == LiveTab.FAVORITES) { tab = LiveTab.FAVORITES; LiveTvMemory.tab = tab }
            TabChip(Icons.Rounded.History, stringResource(R.string.videos_recent), tab == LiveTab.RECENT) { tab = LiveTab.RECENT; LiveTvMemory.tab = tab }
            TabChip(Icons.Rounded.Search, stringResource(R.string.live_tv_search), tab == LiveTab.SEARCH) { tab = LiveTab.SEARCH; LiveTvMemory.tab = tab }
            TabChip(Icons.Rounded.ViewList, stringResource(R.string.live_tv_all), tab == LiveTab.ALL) { tab = LiveTab.ALL; LiveTvMemory.tab = tab }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                LiveTab.FAVORITES -> LoadedChannels(tab, stringResource(R.string.live_tv_no_favorites), starred, ::star, ::play) {
                    client.favoriteChannels()
                }
                LiveTab.RECENT -> LoadedChannels(tab, stringResource(R.string.live_tv_no_recent), starred, ::star, ::play) {
                    client.channelsById(LiveTvMemory.recent(settings))
                }
                LiveTab.SEARCH -> SearchChannels(client, starred, ::star, ::play)
                LiveTab.ALL -> AllChannels(client, starred, ::star, ::play)
            }
        }
    } }
}

/** A list loaded once per visit by [load] (IO thread). */
@Composable
private fun LoadedChannels(
    key: Any, empty: String, starred: Map<String, Boolean>, onStar: (JellyfinChannel) -> Unit,
    onPlay: (JellyfinChannel, List<JellyfinChannel>) -> Unit, load: suspend () -> List<JellyfinChannel>,
) {
    val result by produceState<Result<List<JellyfinChannel>>?>(null, key) { value = withContext(Dispatchers.IO) { runCatching { load() } } }
    val r = result
    when {
        r == null -> Placeholder(stringResource(R.string.common_loading), loading = true)
        r.isFailure -> Placeholder(stringResource(R.string.videos_load_failed, r.exceptionOrNull()?.message ?: ""), loading = false, icon = Icons.Rounded.LiveTv)
        r.getOrThrow().isEmpty() -> Placeholder(empty, loading = false, icon = Icons.Rounded.LiveTv)
        else -> ChannelList(r.getOrThrow(), starred, onStar, onPlay)
    }
}

/** Every channel, [ALL_PAGE] at a time, the next page loading as the list nears its end. */
@Composable
private fun AllChannels(client: JellyfinClient, starred: Map<String, Boolean>, onStar: (JellyfinChannel) -> Unit, onPlay: (JellyfinChannel, List<JellyfinChannel>) -> Unit) {
    val channels = remember { mutableStateListOf<JellyfinChannel>() }
    var total by remember { mutableIntStateOf(-1) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun more() {
        if (loading || (total >= 0 && channels.size >= total)) return
        loading = true
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.channels(channels.size, ALL_PAGE) } }
                .onSuccess { page -> channels += page.channels; total = if (page.channels.isEmpty()) channels.size else page.total }
                .onFailure { error = it.message ?: "" }
            loading = false
        }
    }
    LaunchedEffect(Unit) { more() }
    when {
        error != null && channels.isEmpty() -> Placeholder(stringResource(R.string.videos_load_failed, error!!), loading = false, icon = Icons.Rounded.LiveTv)
        channels.isEmpty() && total != 0 -> Placeholder(stringResource(R.string.common_loading), loading = true)
        channels.isEmpty() -> Placeholder(stringResource(R.string.live_tv_none), loading = false, icon = Icons.Rounded.LiveTv)
        else -> ChannelList(channels, starred, onStar, onPlay, onNearEnd = ::more)
    }
}

/**
 * The search: the car keyboard while typing, the server's matches once searched. Pressing the
 * field opens the keyboard again.
 */
@Composable
private fun SearchChannels(client: JellyfinClient, starred: Map<String, Boolean>, onStar: (JellyfinChannel) -> Unit, onPlay: (JellyfinChannel, List<JellyfinChannel>) -> Unit) {
    var query by remember { mutableStateOf(LiveTvMemory.query) }
    var typing by remember { mutableStateOf(LiveTvMemory.query.isBlank()) }
    /** The query searched, which the results are for. */
    var searched by remember { mutableStateOf(LiveTvMemory.query.takeIf { it.isNotBlank() }) }
    fun set(q: String) { query = q; LiveTvMemory.query = q }
    Column(Modifier.fillMaxSize()) {
        val shape = RoundedCornerShape(percent = 50)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(LocalCarDimens.current.touchTarget).clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).carClickable(shape) { typing = true }.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(query.ifEmpty { stringResource(R.string.live_tv_search_hint) }, style = MaterialTheme.typography.titleMedium,
                color = if (query.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val s = searched
            if (typing || s == null) {
                CarKeyboard(
                    onText = { set(query + it) },
                    onBackspace = { set(query.dropLast(1)) },
                    onClear = { set("") },
                    onSearch = { searched = query.trim(); typing = false },
                    searchEnabled = query.isNotBlank(),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else {
                LoadedChannels(s, stringResource(R.string.live_tv_no_results, s), starred, onStar, onPlay) { client.searchChannels(s, SEARCH_LIMIT) }
            }
        }
    }
}

@Composable
private fun ChannelList(
    channels: List<JellyfinChannel>, starred: Map<String, Boolean>, onStar: (JellyfinChannel) -> Unit,
    onPlay: (JellyfinChannel, List<JellyfinChannel>) -> Unit, onNearEnd: (() -> Unit)? = null,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        itemsIndexed(channels, key = { _, c -> c.id }) { i, c ->
            if (onNearEnd != null && i >= channels.size - NEAR_END) LaunchedEffect(channels.size) { onNearEnd() }
            ChannelRow(c, starred[c.id] ?: c.favorite, { onPlay(c, channels) }, { onStar(c) })
        }
    }
}

@Composable
private fun ChannelRow(channel: JellyfinChannel, favorite: Boolean, onClick: () -> Unit, onStar: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = LocalCarDimens.current.touchTarget).clip(shape)
                .carClickable(shape, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(channel)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(listOfNotNull(channel.number, channel.name).joinToString("  "), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                channel.nowPlaying?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        CircleButton(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            stringResource(if (favorite) R.string.live_tv_remove_favorite else R.string.live_tv_add_favorite), onClick = onStar)
    }
}

@Composable
private fun ChannelLogo(channel: JellyfinChannel) {
    val client = LocalLiveClient.current
    val logo by produceState<Bitmap?>(null, channel.id) {
        value = if (channel.hasImage && client != null) withContext(Dispatchers.IO) { runCatching { client.image(channel.id, LOGO_H * 2) }.getOrNull() } else null
    }
    Box(Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val l = logo
        if (l != null) Image(l.asImageBitmap(), null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
        else Icon(Icons.Rounded.LiveTv, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The client the channel logos load with (set by [VideosScreen] around the pane). */
internal val LocalLiveClient = androidx.compose.runtime.staticCompositionLocalOf<JellyfinClient?> { null }

@Composable
private fun TabChip(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = buttonShape(RoundedCornerShape(percent = 50))
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = buttonColors(selected, if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, if (selected) scheme.onPrimaryContainer else scheme.onSurface)
    Row(
        Modifier.height(LocalCarDimens.current.touchTarget).clip(shape)
            .background(bg)
            .carClickable(shape, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ButtonIcon(icon, null, if (selected) fg else scheme.onSurfaceVariant, Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        ButtonText(label, MaterialTheme.typography.titleSmall, fg)
    }
}

internal const val RECENT_CHANNELS = 12
private const val ALL_PAGE = 100
private const val NEAR_END = 10
private const val SEARCH_LIMIT = 100
private const val LOGO_H = 54
