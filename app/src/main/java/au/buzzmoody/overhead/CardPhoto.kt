package au.buzzmoody.overhead

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape as CardShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where an open photo goes under the card, and what that leaves of the map. In dp. */
class PhotoPlace(
    val width: Float,
    val height: Float,
    /** The middle of the part of the map that nothing covers. */
    val freeX: Float,
    val freeY: Float,
    /** How much taller the map gets. */
    val growth: Float = 0f,
) {
    companion object {
        /** Around the card. */
        const val MARGIN = 10f

        /** The buttons and credit along the bottom of the map. */
        private const val BOTTOM = 44f

        /** Any smaller, and it isn't worth opening. */
        private const val SMALLEST = 72f

        /**
         * With a line for its [credit] under it. It goes across the whole card if that leaves enough of the map below, or if
         * the map [grows] to make room. Otherwise it's on the left, with the map on its right. Null if there's no room at all.
         */
        fun of(mapWidth: Float, mapHeight: Float, header: Float, aspect: Float, credit: Float, grows: Boolean): PhotoPlace? {
            val card = mapWidth - 2 * MARGIN
            val top = MARGIN + header
            val whole = card / aspect.coerceAtLeast(4 / 3f)
            val under = top + whole + credit
            if (grows) {
                val growth = whole + credit
                return PhotoPlace(card, whole, mapWidth / 2, (under + mapHeight + growth - BOTTOM) / 2, growth)
            }
            if (mapHeight - under >= maxOf(mapHeight * 0.3f, 150f)) {
                return PhotoPlace(card, whole, mapWidth / 2, (under + mapHeight - BOTTOM) / 2)
            }
            val tallest = mapHeight - top - credit - BOTTOM - MARGIN
            val width = minOf(tallest * aspect, card / 2)
            val height = width / aspect
            if (height < SMALLEST) return null
            return PhotoPlace(width, height, (MARGIN + width + mapWidth) / 2, (top + mapHeight - BOTTOM) / 2)
        }
    }
}

/** The card's photo, and how far it has [opened]: from 0 to 1. */
class CardPhoto(val large: LargePhoto, val place: PhotoPlace, val open: Boolean, val opened: Float, val onOpen: (Boolean) -> Unit) {
    val action = if (open) "Hide the photo" else "Show the photo"
}

/** The plane's large photo, once it's here. Null if there isn't one. */
@Composable
fun largePhotoOf(hex: String?): LargePhoto? {
    var photo by remember(hex) { mutableStateOf(hex?.let(Photos::latest)) }
    LaunchedEffect(hex) {
        if (hex == null || photo != null) return@LaunchedEffect
        photo = withContext(Dispatchers.IO) {
            try {
                Photos.largeOf(hex)
            } catch (e: IOException) {
                Log.w("Overhead", "Couldn't get the photo", e)
                null
            }
        }
    }
    return photo
}

/** The whole photo, with its credit under it. */
@Composable
fun DroppedPhoto(photo: CardPhoto, name: String) {
    val links = LocalUriHandler.current
    val page = photo.large.photo.link
    val height = photo.place.height + creditHeight()
    Box(Modifier.width(photo.place.width.dp).height((height * photo.opened).dp).clipToBounds()) {
        // Its full height from the start, so that it's uncovered from the top as it opens.
        Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true)) {
            Image(
                photo.large.picture.asImageBitmap(),
                "Photo of $name",
                Modifier
                    .width(photo.place.width.dp)
                    .height(photo.place.height.dp)
                    .clickable(enabled = page != null, onClickLabel = "Open the photo's page") { page?.let(links::openUri) },
            )
            PhotoCredit(photo.large.photo, "Photo", Modifier.padding(start = 12.dp, end = 12.dp, top = 3.dp))
        }
    }
}

/** For one line of writing and the space around it, whatever size the phone's writing is. */
@Composable
fun creditHeight(): Float = with(LocalDensity.current) { 14.sp.toDp().value } + 16

/** Who took a photo, with a link to its page. */
@Composable
fun PhotoCredit(photo: Photo, label: String, modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Text(
        photo.credit(label),
        modifier.clickable { links.openUri(photo.link ?: "https://hexdb.io") }.padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = text(11),
        maxLines = 1,
        textDecoration = TextDecoration.Underline,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The card with a photo under it. If the photo is narrower, the map shows beside it. */
class Dropped(private val header: Float, private val width: Dp, private val corners: Dp) : CardShape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val (across, round) = with(density) { width.toPx() to CornerRadius(corners.toPx()) }
        val whole = size.height <= header + 1 || across >= size.width - 1
        if (whole) return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, round))
        val card = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, header, round)) }
        val photo = Path().apply { addRoundRect(RoundRect(0f, 0f, across, size.height, round)) }
        return Outline.Generic(Path.combine(PathOperation.Union, card, photo))
    }
}
