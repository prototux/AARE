package net.prototux.aare.player

import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.CircleButton
import net.prototux.aare.media.Placeholder
import net.prototux.aare.media.formatTime
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.theme.LocalCarDimens

/** Where the Videos app is: a page of a list, or a video playing. */
sealed interface VideoPage {
    data object Home : VideoPage
    data object Recent : VideoPage
    data class Folder(val folder: VideoFolder) : VideoPage
    data class Jellyfin(val parentId: String?, val title: String) : VideoPage
    /** Jellyfin's Live TV: favourites, recent, search and all channels ([LiveTvPane]). */
    data object LiveTv : VideoPage
    /** [item] playing; [queue] is the list it came from, which next and previous step through (live channels). */
    data class Playing(val item: VideoItem, val queue: List<VideoItem> = emptyList()) : VideoPage
}

/**
 * What the Videos app remembers while AARE runs: the page it was on, and where each video was
 * left (with whether it was playing), so leaving and coming back carries on. Main thread.
 */
internal object VideosMemory {
    /** The page stack; state, so the floating window opening the player shows on a Videos screen already up. */
    var stack: List<VideoPage> by mutableStateOf(listOf(VideoPage.Home))

    /** [item] playing on top of the stack (once: going back from it returns to the list). */
    fun openPlaying(item: VideoItem, queue: List<VideoItem> = emptyList()) {
        val top = stack.last()
        if (top is VideoPage.Playing && top.item.uri == item.uri) return
        stack = stack.filterNot { it is VideoPage.Playing } + VideoPage.Playing(item, queue)
    }
    private class Spot(val positionMs: Long, val playing: Boolean)
    private val spots = object : LinkedHashMap<String, Spot>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Spot>?) = size > KEEP
    }

    /** Where to start [uri]: where it was left, or 0. */
    fun resumeAt(uri: String): Long = spots[uri]?.positionMs ?: 0L

    /** Whether [uri] should play on opening: yes, unless it was left paused. */
    fun wasPlaying(uri: String): Boolean = spots[uri]?.playing ?: true

    /** The video closed at [positionMs]: kept unless it hardly started or was (nearly) finished. */
    fun save(uri: String, positionMs: Long, durationMs: Long, playing: Boolean, ended: Boolean) {
        val nearEnd = durationMs > 0 && positionMs > durationMs - END_MARGIN_MS
        if (ended || nearEnd || positionMs < START_MARGIN_MS) spots.remove(uri)
        else spots[uri] = Spot(positionMs, playing)
    }

    private const val KEEP = 50
    private const val START_MARGIN_MS = 5_000L
    private const val END_MARGIN_MS = 15_000L
}

/** One row of a Videos list. [thumb] loads its picture, off the main thread. */
data class VideoRow(
    val key: String,
    val title: String,
    val subtitle: String?,
    val icon: ImageVector,
    val thumb: (suspend () -> Bitmap?)? = null,
    val open: VideoPage,
)

/**
 * The car screen's Videos app: the phone's own videos (by folder, or the newest first) and, once
 * set up on the phone, a Jellyfin server; a video plays in [VideoPlayerScreen]. Lists are for
 * parked use, like the picture: while driving a playing video keeps its sound.
 */
@Composable
internal fun VideosScreen(runtime: CarRuntime, driving: Boolean, settings: Settings, modifier: Modifier) {
    // Kept outside the screen: coming back to Videos opens the page (or video) it was on.
    val stack = VideosMemory.stack
    val page = stack.last()
    fun go(s: List<VideoPage>) { VideosMemory.stack = s }
    fun open(p: VideoPage) = go(stack + p)
    fun up() { if (stack.size > 1) go(stack.dropLast(1)) }

    if (page is VideoPage.Playing) {
        val queue = page.queue
        val step: ((Int) -> Unit)? = if (queue.size > 1) { d ->
            val at = queue.indexOfFirst { it.uri == page.item.uri }.coerceAtLeast(0)
            go(stack.dropLast(1) + VideoPage.Playing(queue[(at + d).mod(queue.size)], queue))
        } else null
        // Not keyed on item.uri: VideoSession owns the player and state, so a channel step
        // replaces the stream in place without disposing the full view into the floating window.
        VideoPlayerScreen(runtime, driving, page.item, settings, onClose = ::up, onStep = step, queue = queue, modifier = modifier)
        return
    }
    DisposableEffect(page) {
        val back: () -> Boolean = { if (stack.size > 1) { up(); true } else false }
        runtime.registerScreenBack(CarRuntime.VIDEOS_ID, back)
        onDispose { runtime.unregisterScreenBack(CarRuntime.VIDEOS_ID, back) }
    }
    val context = LocalContext.current
    val title = when (page) {
        VideoPage.Home -> stringResource(R.string.videos_app_label)
        VideoPage.Recent -> stringResource(R.string.videos_recent)
        is VideoPage.Folder -> page.folder.name
        is VideoPage.Jellyfin -> page.title
        VideoPage.LiveTv -> stringResource(R.string.live_tv)
        is VideoPage.Playing -> page.item.title
    }
    // Read again on each page: signing in or out on the phone shows the next time a list loads.
    val jellyfin = JellyfinAccount.load(settings)
    val rows by produceState<Result<List<VideoRow>>?>(null, page) {
        value = if (page == VideoPage.LiveTv) Result.success(emptyList()) else withContext(Dispatchers.IO) { runCatching { rowsFor(context, page, jellyfin) } }
    }
    Column(modifier.background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().height(LocalCarDimens.current.touchTarget + 16.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (stack.size > 1) CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), onClick = ::up)
            else Box(Modifier.size(LocalCarDimens.current.touchTarget), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val r = rows
            when {
                driving -> Placeholder(stringResource(R.string.videos_parked_only), loading = false, icon = Icons.Rounded.Movie)
                page == VideoPage.LiveTv -> if (jellyfin == null) Placeholder(stringResource(R.string.videos_jellyfin_not_set_up), loading = false, icon = Icons.Rounded.LiveTv)
                    else {
                        val client = remember(jellyfin) { JellyfinClient(jellyfin) }
                        LiveTvPane(client, settings, onPlay = { item, queue -> open(VideoPage.Playing(item, queue)) }, Modifier.fillMaxSize())
                    }
                r == null -> Placeholder(stringResource(R.string.common_loading), loading = true)
                r.isFailure -> {
                    val ex = r.exceptionOrNull()
                    val msg = if (ex is PlainHttpRefused) ex.userMessage(context) else ex?.message ?: ""
                    Placeholder(stringResource(R.string.videos_load_failed, msg), loading = false, icon = Icons.Rounded.Movie)
                }
                r.getOrThrow().isEmpty() -> Placeholder(emptyText(context, page), loading = false, icon = Icons.Rounded.VideoLibrary)
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    items(r.getOrThrow(), key = { it.key }) { row -> RowView(row) { open(row.open) } }
                }
            }
        }
    }
}

private fun emptyText(context: android.content.Context, page: VideoPage): String = when {
    page == VideoPage.Home && !LocalVideos.granted(context) -> context.getString(R.string.videos_no_permission)
    page is VideoPage.Jellyfin -> context.getString(R.string.videos_jellyfin_empty)
    else -> context.getString(R.string.videos_none)
}

/** The rows of a list page (IO thread). */
private suspend fun rowsFor(context: android.content.Context, page: VideoPage, jellyfin: JellyfinAccount?): List<VideoRow> = when (page) {
    VideoPage.Home -> buildList {
        val videos = LocalVideos.all(context)
        if (jellyfin != null) add(VideoRow("jellyfin", context.getString(R.string.videos_jellyfin), jellyfin.serverLabel, Icons.Rounded.VideoLibrary,
            open = VideoPage.Jellyfin(null, context.getString(R.string.videos_jellyfin))))
        if (videos.isNotEmpty()) {
            add(VideoRow("recent", context.getString(R.string.videos_recent), context.resources.getQuantityString(R.plurals.videos_count, videos.size, videos.size),
                Icons.Rounded.History, open = VideoPage.Recent))
            LocalVideos.folders(videos).forEach { f ->
                add(VideoRow("folder:${f.id}", f.name.ifBlank { context.getString(R.string.videos_unnamed_folder) },
                    context.resources.getQuantityString(R.plurals.videos_count, f.count, f.count), Icons.Rounded.Folder, open = VideoPage.Folder(f)))
            }
        }
    }
    VideoPage.Recent -> LocalVideos.all(context).take(RECENT).map { localRow(context, it, showFolder = true) }
    is VideoPage.Folder -> LocalVideos.all(context).filter { it.folderId == page.folder.id }.map { localRow(context, it, showFolder = false) }
    is VideoPage.Jellyfin -> {
        val account = jellyfin ?: error(context.getString(R.string.videos_jellyfin_not_set_up))
        val client = JellyfinClient(account)
        val items = if (page.parentId == null) client.views() else client.items(page.parentId)
        // Live TV isn't a library of files: its own page, when the server has channels.
        val live = page.parentId == null && runCatching { client.channels(0, 1).total > 0 }.getOrDefault(false)
        (if (live) listOf(VideoRow("jf:livetv", context.getString(R.string.live_tv), null, Icons.Rounded.LiveTv, open = VideoPage.LiveTv)) else emptyList()) +
            items.map { jellyfinRow(client, it) }
    }
    VideoPage.LiveTv -> emptyList()
    is VideoPage.Playing -> emptyList()
}

private fun localRow(context: android.content.Context, v: LocalVideo, showFolder: Boolean): VideoRow {
    val parts = listOfNotNull(
        v.durationMs.takeIf { it > 0 }?.let(::formatTime),
        v.folder.takeIf { showFolder && it.isNotBlank() },
        DateUtils.getRelativeTimeSpanString(v.addedSec * 1000, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString(),
    )
    return VideoRow("local:${v.id}", v.title, parts.joinToString(" · "), Icons.Rounded.Movie,
        thumb = { LocalVideos.thumbnail(context, v, THUMB_W, THUMB_H) },
        open = VideoPage.Playing(VideoItem(v.uri.toString(), v.title, v.folder.takeIf { it.isNotBlank() })))
}

private fun jellyfinRow(client: JellyfinClient, item: JellyfinItem): VideoRow {
    val subtitle = listOfNotNull(
        item.runtimeMs?.let(::formatTime),
        item.year?.toString(),
        item.seriesName,
    ).joinToString(" · ").ifBlank { null }
    val open = if (item.isFolder) VideoPage.Jellyfin(item.id, item.name)
        else VideoPage.Playing(VideoItem(client.streamUrl(item.id), item.name, item.seriesName, jellyfinId = item.id))
    return VideoRow("jf:${item.id}", item.name, subtitle, if (item.isFolder) Icons.Rounded.Folder else Icons.Rounded.Movie,
        thumb = if (item.hasImage) ({ client.image(item.id, THUMB_H * 2) }) else null, open = open)
}

@Composable
private fun RowView(row: VideoRow, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = LocalCarDimens.current.touchTarget).clip(shape)
            .carClickable(shape, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumb by produceState<Bitmap?>(null, row.key) { value = row.thumb?.let { load -> withContext(Dispatchers.IO) { runCatching { load() }.getOrNull() } } }
        Box(Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center) {
            val t = thumb
            if (t != null) Image(t.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(row.icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            row.subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private const val RECENT = 50
private const val THUMB_W = 320
private const val THUMB_H = 180
