package net.prototux.aare.ui.car

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.ui.decodeWallpaper
import java.io.File
import java.util.UUID

/**
 * Pictures behind dashboard cards ([DashNode.Leaf.imageId], [NamedDashLayout.cardImageId]): photos the
 * user picked, copied into AARE's own files (no storage permission), scaled down, under an id the
 * layouts keep. Not in the settings backup: they belong to this phone (a restored layout without
 * its picture just has none).
 */
internal object CardImages {
    private const val DIR = "card-images"
    /** A card is at most about half a wide car screen: this is plenty, and keeps each file small. */
    private const val MAX_PX = 1280
    /** In memory: about 24 MB of pictures, counted in KB, the most recently drawn kept. */
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }
    /** A temporary file younger than this may be an import still being written: cleanup leaves it. */
    private const val TMP_GRACE_MS = 60_000L

    /** Only for an id made here ([validCardImageId]): nothing else can name a file outside the folder. */
    private fun file(context: Context, id: String): File {
        require(validCardImageId(id)) { "not a card picture id" }
        return File(File(context.filesDir, DIR), "$id.jpg")
    }

    /** Copies [uri] in (call off the main thread); its new id, or null if it can't be read or written. */
    fun import(context: Context, uri: Uri): String? {
        val id = UUID.randomUUID().toString()
        val out = file(context, id)
        val tmp = File(out.path + ".tmp")
        return runCatching {
            out.parentFile?.mkdirs()
            val bmp = decodeWallpaper(context, uri, MAX_PX)
            try { tmp.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 88, it)) } } finally { bmp.recycle() }
            check(tmp.renameTo(out))
            id
        }.onFailure { tmp.delete() }.getOrNull()
    }

    /** Deletes the pictures no saved layout uses any more (call off the main thread). */
    fun prune(context: Context, used: Set<String>) {
        val now = System.currentTimeMillis()
        File(context.filesDir, DIR).listFiles()?.forEach { f ->
            when {
                f.name.endsWith(".tmp") -> if (now - f.lastModified() > TMP_GRACE_MS) f.delete()
                f.nameWithoutExtension !in used -> { f.delete(); cache.remove(f.nameWithoutExtension) }
            }
        }
    }

    /** The picture if it's already in memory, without touching the disk (for the first frame). */
    fun peek(id: String): ImageBitmap? = cache.get(id)

    /**
     * The picture (call off the main thread), or null if it's gone. One at a time: cards that share
     * a layout's picture wait for the first to decode it, then all draw that same one.
     */
    @Synchronized
    fun load(context: Context, id: String): ImageBitmap? {
        if (!validCardImageId(id)) return null
        cache.get(id)?.let { return it }
        return runCatching { BitmapFactory.decodeFile(file(context, id).path)?.asImageBitmap() }.getOrNull()?.also { cache.put(id, it) }
    }
}

/** The picture [id] for a card, loaded off the main thread; null without one or until it's ready. */
@Composable
internal fun rememberCardImage(id: String?): ImageBitmap? {
    val context = LocalContext.current
    // Keyed on the id, so another picture (or none) replaces the last one; already in memory, it's
    // drawn from the first frame, with no flash of the plain card.
    var image by remember(id) { mutableStateOf(id?.let(CardImages::peek)) }
    LaunchedEffect(id) {
        if (id != null && image == null) image = withContext(Dispatchers.IO) { CardImages.load(context.applicationContext, id) }
    }
    return image
}

/** The picture behind the card being drawn (see [Card]); null: none. */
internal val LocalCardImage = staticCompositionLocalOf<ImageBitmap?> { null }

/** Over a picture with no colour of its own: dark enough for the card's light text to read. */
internal val CARD_IMAGE_SHADE = Color.Black.copy(alpha = 0.55f)

/**
 * What a card is tinted with: its own colour; else, over its own picture, [CARD_IMAGE_SHADE] (the
 * layout's colour is for the layout's picture, and an opaque one hid the card's picture); else
 * the layout's colour, or the shade when the layout's picture shows. [hasImage]: a picture shows;
 * [ownImage]: the card names a picture of its own.
 */
internal fun resolveCardTint(leafArgb: Int?, layoutArgb: Int?, ownImage: Boolean, hasImage: Boolean): Color? = when {
    leafArgb != null -> Color(leafArgb)
    ownImage && hasImage -> CARD_IMAGE_SHADE
    ownImage -> layoutArgb?.let(::Color) // its picture is missing (not restored with the settings): as its neighbours
    layoutArgb != null -> Color(layoutArgb)
    hasImage -> CARD_IMAGE_SHADE
    else -> null
}

/** Picture ids are made by [CardImages]: a UUID, so nothing from a backup or a layout file can point outside its folder. */
internal fun validCardImageId(id: String): Boolean = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)

/** The picture behind a card: its own, else its layout's. */
internal fun resolveCardImage(leafId: String?, layoutId: String?): String? = leafId ?: layoutId
