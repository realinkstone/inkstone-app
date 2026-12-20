package app.inkstone.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef

/** A picture from the platform's loader, on a tile while it loads. */
@Composable
internal fun InkImage(
    ref: ImageRef?,
    modifier: Modifier = Modifier,
    blurred: Boolean = false,
) {
    Box(modifier.background(Ink.colors.tileHover)) {
        if (ref != null) LocalInkstoneHost.current.Image(ref, blurred, Modifier.fillMaxSize())
    }
}

/**
 * A title as a cover: 2 by 3, 12 corners, a hairline edge, the title in two lines under it and a quiet caption (how many chapters,
 * or where it comes from). On the cover: the age mark top start, [badge] (new chapters) or the saved ribbon top end, and the
 * status at the foot over a dark fade so it reads on any picture. [progress] (0 to 1) is a seal line along the foot. A blurred
 * cover says it is hidden and that a tap shows it.
 */
@Composable
internal fun CoverCard(
    title: String,
    cover: ImageRef?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    blurred: Boolean = false,
    caption: String? = null,
    badge: String? = null,
    progress: Float? = null,
    rating: ContentRating? = null,
    status: MangaStatus? = null,
    saved: Boolean = false,
    series: SeriesRef? = null,
) {
    val c = Ink.colors
    val statusWord = status?.let(::statusWord)
    val open = {
        // The title's page opens on what this card shows while its source answers.
        if (series != null && !blurred) SeriesPeeks.put(series, SeriesPeek(title, cover))
        onClick()
    }
    Column(modifier.inkClickable(role = Role.Button, scale = 0.95f, onClick = open)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .sharedCover(series.takeIf { !blurred })
                .clip(InkShapes.Cover)
                .border(1.dp, c.hairline, InkShapes.Cover),
        ) {
            InkImage(cover, Modifier.fillMaxSize(), blurred)
            if (blurred) {
                Column(
                    Modifier.fillMaxSize().background(c.scrim),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    InkIcon(InkIcons.Eye, tint = Color.White, size = 22.dp)
                    Spacer(Modifier.height(4.dp))
                    BasicText("Tap to show", style = InkText.kicker().copy(color = Color.White))
                }
            } else if (statusWord != null || (progress != null && progress > 0f)) {
                // A dark fade at the foot, so the status and the progress line read on light covers too.
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .fillMaxHeight(0.34f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                )
            }
            if (rating == ContentRating.Restricted || rating == ContentRating.Mature) {
                val restricted = rating == ContentRating.Restricted
                BasicText(
                    if (restricted) "18+" else "16+",
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(InkShapes.Pill)
                        .background(if (restricted) c.seal else Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = InkText.kicker().copy(color = if (restricted) c.onSeal else Color.White, letterSpacing = 0.04.em),
                )
            }
            if (badge != null) {
                BasicText(
                    badge,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(InkShapes.Pill)
                        .background(c.seal)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    style = InkText.kicker().copy(color = c.onSeal),
                )
            } else if (saved) {
                // The saved ribbon hangs from the top edge like a bookmark.
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 8.dp)
                        .size(width = 14.dp, height = 20.dp)
                        .clip(RibbonShape)
                        .background(c.seal),
                )
            }
            if (!blurred && statusWord != null) {
                Row(
                    Modifier.align(Alignment.BottomStart).padding(
                        start = 8.dp,
                        bottom =
                            if (progress != null &&
                                progress > 0f
                            ) {
                                9.dp
                            } else {
                                7.dp
                            },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(statusTint(status, c.seal)))
                    Spacer(Modifier.width(5.dp))
                    BasicText(statusWord, style = InkText.kicker().copy(color = Color.White), maxLines = 1)
                }
            }
            if (progress != null && progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.25f)),
                ) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(c.seal))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            title,
            style = InkText.title().copy(fontSize = 13.5.sp, lineHeight = 17.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!caption.isNullOrEmpty()) {
            Spacer(Modifier.height(2.dp))
            BasicText(
                caption,
                style = InkText.small().copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A bookmark tab with a notch at its foot. */
private val RibbonShape: Shape =
    GenericShape { size, _ ->
        moveTo(0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width, size.height)
        lineTo(size.width / 2f, size.height * 0.72f)
        lineTo(0f, size.height)
        close()
    }

/** The word for a status, or null when the source did not say. */
internal fun statusWord(status: MangaStatus): String? =
    when (status) {
        MangaStatus.Ongoing -> "Ongoing"
        MangaStatus.Completed -> "Complete"
        MangaStatus.Hiatus -> "On hiatus"
        MangaStatus.Cancelled -> "Cancelled"
        MangaStatus.Unknown -> null
    }

private fun statusTint(
    status: MangaStatus?,
    seal: Color,
): Color =
    when (status) {
        MangaStatus.Ongoing -> seal
        MangaStatus.Completed -> Color.White
        else -> Color.White.copy(alpha = 0.5f)
    }

/** "12 chapters", "24 episodes" or "1 episode", or null with no count. */
internal fun countCaption(
    count: Int?,
    video: Boolean,
): String? {
    if (count == null || count <= 0) return null
    val noun = if (video) "episode" else "chapter"
    return if (count == 1) "1 $noun" else "$count ${noun}s"
}

/** The widest a page of settings or reading runs. */
internal val ReadableWidth = 760.dp

/** On a wide window a page of settings keeps to [width]: the space past it becomes padding at the list's end, so it still scrolls. */
internal fun androidx.compose.foundation.layout.BoxWithConstraintsScope.readableEnd(width: androidx.compose.ui.unit.Dp = ReadableWidth) =
    (maxWidth - width).coerceAtLeast(0.dp)
