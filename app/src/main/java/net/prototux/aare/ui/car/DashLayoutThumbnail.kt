package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.LocalCarDimens
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CarRepair
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A card's icon, for the layout thumbnails and the phone's editor. */
internal fun dashCardIcon(cardId: String): ImageVector = when (cardId) {
    DashCard.MAP.id -> Icons.Rounded.Map
    DashCard.MEDIA.id -> Icons.Rounded.MusicNote
    DashCard.CALENDAR.id -> Icons.Rounded.Event
    DashCard.NOTIFICATION.id -> Icons.Rounded.Notifications
    DashCard.WEATHER.id -> Icons.Rounded.WbSunny
    DashCard.HOME.id -> Icons.Rounded.Home
    DashCard.CAR.id -> Icons.Rounded.CarRepair
    DashCard.TRIP.id -> Icons.Rounded.TurnRight
    DashCard.CLOCK.id -> Icons.Rounded.Schedule
    DashCard.PHONE.id -> Icons.Rounded.PhoneAndroid
    DashCard.SPEED.id -> Icons.Rounded.Speed
    DashCard.VEHICLE.id -> Icons.Rounded.DirectionsCar
    DashCard.QUEUE.id -> Icons.AutoMirrored.Rounded.QueueMusic
    DashCard.VISUALIZER.id -> Icons.Rounded.GraphicEq
    DashCard.MONTH.id -> Icons.Rounded.CalendarMonth
    DashCard.VIDEO.id -> Icons.Rounded.Movie
    else -> Icons.Rounded.Widgets
}

/**
 * [root] drawn small, to the proportions of a [widthDp] x [heightDp] dashboard: each card a rounded
 * box with its icon ([dashCardIcon]), where the layout puts it. For the layout picker.
 */
@Composable
internal fun DashLayoutThumbnail(root: DashNode, widthDp: Float, heightDp: Float, modifier: Modifier = Modifier, cornerDp: Int? = null) {
    val themeRadius = LocalCarDimens.current.cardRadius
    val geometry = remember(root, widthDp, heightDp) { layoutGeometry(root, widthDp, heightDp) }
    BoxWithConstraints(modifier.aspectRatio((widthDp / heightDp).coerceIn(0.5f, 4f))) {
        val scale = maxWidth.value / widthDp
        geometry.leaves.forEach { l ->
            val w = (l.rect.width * scale).dp
            val h = (l.rect.height * scale).dp
            Box(
                Modifier.offset((l.rect.left * scale).dp, (l.rect.top * scale).dp).size(w, h)
                    .clip(thumbnailShape(resolveCardCorner(l.leaf.cornerDp, cornerDp), themeRadius, scale)).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                val icon = minOf(w, h) * 0.5f
                if (icon >= 8.dp) Icon(dashCardIcon(l.leaf.cardId), null, tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(minOf(icon, 40.dp)))
            }
        }
    }
}

/**
 * One choice of the layout picker: the layout's thumbnail with its name under it (and a star if
 * starred). [current]: the layout shown now, outlined.
 */
@Composable
internal fun DashLayoutTile(
    name: String, root: DashNode, widthDp: Float, heightDp: Float, current: Boolean, starred: Boolean,
    modifier: Modifier = Modifier, thumbWidth: Dp = 200.dp, cornerDp: Int? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DashLayoutThumbnail(
            root, widthDp, heightDp,
            Modifier.width(thumbWidth).clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(if (current) 3.dp else 1.dp, if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .padding(6.dp),
            cornerDp = cornerDp,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (starred) {
                Icon(Icons.Rounded.Star, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(thumbWidth - 24.dp))
        }
    }
}

/** A card's shape ([cardShape]) drawn [scale] times its size: a round card stays round. */
private fun thumbnailShape(cornerDp: Int?, themeRadius: Dp, scale: Float) = when {
    cornerDp != null && cornerDp >= DASH_CORNER_ROUND -> RoundedCornerShape(50)
    else -> RoundedCornerShape(((cornerDp?.toFloat() ?: themeRadius.value) * scale).dp)
}
