package net.prototux.aare.ui.car

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.ui.theme.LocalCarTheme

/** An app's icon to be cut in the theme's shape. [whole]: it has its corners, and fills that shape by itself. */
@Immutable
internal class UncutIcon(val image: ImageBitmap, val whole: Boolean)

/**
 * [app]'s picture to be cut in the theme's shape. Android gives out icons cut in the phone's shape already, mostly round:
 * a theme with other ones needs the corners back. Until they are there, the icon as it came.
 */
@Composable
internal fun appPicture(app: CarAppEntry): UncutIcon? {
    val icon = app.icon ?: return null
    if (LocalCarTheme.current.appIcon == CircleShape) return UncutIcon(icon.asImageBitmap(), whole = false)
    val context = LocalContext.current
    val uncut by produceState(UncutIcons.now(icon), icon) { value = UncutIcons.of(context, app.packageName, icon) }
    return uncut ?: UncutIcon(icon.asImageBitmap(), whole = false)
}

private object UncutIcons {
    /** By the icon as it came. */
    private val known = Collections.synchronizedMap(WeakHashMap<Bitmap, UncutIcon>())

    fun now(icon: Bitmap): UncutIcon? = known[icon]

    suspend fun of(context: Context, packageName: String, icon: Bitmap): UncutIcon = known[icon]
        ?: withContext(Dispatchers.Default) { uncut(context, packageName, icon) }.also { known[icon] = it }

    private fun uncut(context: Context, packageName: String, icon: Bitmap): UncutIcon {
        val asItCame = UncutIcon(icon.asImageBitmap(), whole = false)
        val (w, h) = icon.width to icon.height
        // One from the graphics memory can't be read.
        val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && icon.config == Bitmap.Config.HARDWARE) icon.copy(Bitmap.Config.ARGB_8888, false) ?: return asItCame else icon
        val pixels = IntArray(w * h).also { readable.getPixels(it, 0, w, 0, 0, w, h) }
        if (Color.alpha(pixels[0]) == 255) return UncutIcon(asItCame.image, whole = true)
        // Its own colour goes on in the corners: also right for an icon that isn't the app's own one, like a calendar's with the date.
        edgeColor(pixels, w, h)?.let { color ->
            return UncutIcon(createBitmap(w, h).also { Canvas(it).run { drawColor(color); drawBitmap(readable, 0f, 0f, null) } }.asImageBitmap(), whole = true)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageName.isEmpty() || packageName == context.packageName) return asItCame
        return runCatching { layers(context.packageManager.getApplicationIcon(packageName) as? AdaptiveIconDrawable, w, h) }.getOrNull()
            ?.let { UncutIcon(it.asImageBitmap(), whole = true) } ?: asItCame
    }

    /** The icon from its layers, as much of them as an icon's cut shows: they are half as large again. */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun layers(icon: AdaptiveIconDrawable?, w: Int, h: Int): Bitmap? {
        val back = icon?.background ?: return null
        val bitmap = createBitmap(w, h)
        val canvas = Canvas(bitmap)
        for (layer in listOfNotNull(back, icon.foreground)) {
            layer.setBounds(-w / 4, -h / 4, w + w / 4, h + h / 4)
            layer.draw(canvas)
        }
        return bitmap
    }
}

/** The colour an icon of [w] by [h] [pixels] has all along its edge, null if it has several or doesn't reach it. */
internal fun edgeColor(pixels: IntArray, w: Int, h: Int): Int? {
    val inX = w / 20
    val inY = h / 20
    val edge = listOf(pixels[inY * w + w / 2], pixels[(h - 1 - inY) * w + w / 2], pixels[h / 2 * w + inX], pixels[h / 2 * w + w - 1 - inX])
    val first = edge[0]
    fun near(a: Int, b: Int, shift: Int) = abs((a ushr shift and 0xFF) - (b ushr shift and 0xFF)) <= SAME_COLOR
    return first.takeIf { edge.all { c -> c ushr 24 == 255 && near(c, first, 16) && near(c, first, 8) && near(c, first, 0) } }
}

private const val SAME_COLOR = 10
