package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.CoverCard
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.VideoStream
import moe.boundless.feature.series.SeriesHeader

/**
 * What a source can add to a title page beyond its facts: a trailer, the cast, photos and other titles like it. Each is its own part of
 * the About half and shows only when the source sends it. [rule] draws the hairline above the trailer, the first of them.
 */
internal fun LazyListScope.extrasItems(
    header: SeriesHeader,
    series: SeriesRef,
    nav: InkNavigator,
    drifting: Modifier,
    onTrailer: (String) -> Unit,
    onPhoto: (Int) -> Unit,
) {
    header.trailer?.let { trailer ->
        item(key = "trailer") {
            AboutPart("Trailer", Modifier.animateItem().then(drifting)) {
                TrailerTile(header) { onTrailer(trailer) }
            }
        }
    }
    if (header.cast.isNotEmpty()) {
        item(key = "cast") {
            AboutPart("Cast", Modifier.animateItem().then(drifting)) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(header.cast, key = { i, p -> "$i:${p.name}" }) { _, person ->
                        val feed = person.feed
                        Column(
                            Modifier
                                .width(84.dp)
                                .inkClickable(enabled = feed != null, role = Role.Button, scale = 0.95f) {
                                    if (feed != null) nav.push(InkPage.Source(series.sourceId, person = feed to person.name))
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .size(
                                        68.dp,
                                    ).clip(CircleShape)
                                    .background(Ink.colors.tile)
                                    .border(1.dp, Ink.colors.hairline, CircleShape),
                            ) {
                                if (person.photo != null) {
                                    InkImage(person.photo, Modifier.fillMaxSize())
                                } else {
                                    // No photo: the initials, so the row keeps its rhythm.
                                    BasicText(
                                        initials(person.name),
                                        Modifier.align(Alignment.Center),
                                        style = InkText.title().copy(color = Ink.colors.muted),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            BasicText(
                                person.name,
                                style = InkText.small().copy(color = Ink.colors.text, textAlign = TextAlign.Center),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            person.role?.let {
                                BasicText(
                                    it,
                                    style = InkText.small().copy(textAlign = TextAlign.Center),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (header.photos.isNotEmpty()) {
        item(key = "photos") {
            AboutPart("Photos", Modifier.animateItem().then(drifting)) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(header.photos, key = { i, p -> "$i:${p.image.url}" }) { i, photo ->
                        InkImage(
                            photo.image,
                            Modifier
                                .height(if (photo.poster) 150.dp else 124.dp)
                                .aspectRatio(if (photo.poster) 2f / 3f else 16f / 9f)
                                .clip(InkShapes.Card)
                                .border(1.dp, Ink.colors.hairline, InkShapes.Card)
                                .inkClickable(enabled = !header.coverBlurred, role = Role.Button, scale = 0.96f) { onPhoto(i) },
                            blurred = header.coverBlurred,
                        )
                    }
                }
            }
        }
    }
    if (header.related.isNotEmpty()) {
        item(key = "related") {
            AboutPart("More like this", Modifier.animateItem().then(drifting)) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(header.related, key = { _, r -> r.mangaId }) { _, title ->
                        val ref = SeriesRef(series.sourceId, title.mangaId)
                        CoverCard(
                            title.title,
                            title.cover,
                            { nav.push(InkPage.Series(ref)) },
                            Modifier.width(RowCoverWidth),
                            // A related title is rated only when it opens, so it is hidden whenever this one is.
                            blurred = header.coverBlurred,
                            caption = title.year,
                            series = ref,
                        )
                    }
                }
            }
        }
    }
}

// A wide picture of the title with a play disc on it, so the trailer reads as something to watch, not another fact.
@Composable
private fun TrailerTile(
    header: SeriesHeader,
    onClick: () -> Unit,
) {
    val picture = header.banner ?: header.photos.firstOrNull { !it.poster }?.image ?: header.cover
    Box(
        Modifier
            .padding(horizontal = InkSpace.Gutter)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(InkShapes.Card)
            .border(1.dp, Ink.colors.hairline, InkShapes.Card)
            .inkClickable(role = Role.Button, scale = 0.98f, onClick = onClick),
    ) {
        InkImage(picture, Modifier.fillMaxSize(), blurred = header.coverBlurred)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
        Box(
            Modifier
                .align(Alignment.Center)
                .size(60.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center,
        ) { InkIcon(InkIcons.Play, tint = Color.White, size = 28.dp, description = "Play the trailer") }
        BasicText(
            "Watch the trailer",
            Modifier.align(Alignment.BottomStart).padding(14.dp),
            style = InkText.action().copy(color = Color.White),
        )
    }
}

/** The trailer over the whole page, in the platform's player. Where video does not play, the address opens outside the app instead. */
@Composable
internal fun TrailerPlayer(
    url: String,
    title: String,
    onClose: () -> Unit,
) {
    val host = LocalInkstoneHost.current
    val video = host.rememberVideo()
    host.BackHandler(enabled = true, onBack = onClose)
    if (video == null) {
        LaunchedEffect(url) {
            host.openUrl(url)
            onClose()
        }
        return
    }
    val state by video.state.collectAsState()
    LaunchedEffect(url) { video.load(VideoStream(url, "Trailer"), 0, title, "Trailer") }
    DisposableEffect(video) { onDispose { video.stop() } }
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(press, null) { if (state.playing) video.pause() else video.play() },
    ) {
        host.VideoSurface(video, Modifier.fillMaxSize())
        if (!state.playing && !state.buffering) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) { InkIcon(if (state.ended) InkIcons.Refresh else InkIcons.Play, tint = Color.White, size = 30.dp) }
        }
        state.error?.let {
            BasicText(
                "The trailer did not play.",
                Modifier.align(Alignment.Center).padding(top = 110.dp),
                style = InkText.small().copy(color = Color.White),
            )
        }
        InkIconButton(
            InkIcons.Close,
            "Close the trailer",
            onClose,
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp),
            tint = Color.White,
        )
    }
}

/** The title's photos one at a time over the page, swiped across, starting at [start]. A tap on the dark or the close button leaves. */
@Composable
internal fun PhotoViewer(
    header: SeriesHeader,
    start: Int,
    onClose: () -> Unit,
) {
    val host = LocalInkstoneHost.current
    host.BackHandler(enabled = true, onBack = onClose)
    val photos = header.photos
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (photos.size - 1).coerceAtLeast(0))) { photos.size }
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.94f))
            .clickable(press, null, onClick = onClose),
    ) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val photo = photos[page]
            Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                InkImage(
                    photo.image,
                    Modifier
                        .widthIn(max = if (photo.poster) 420.dp else 960.dp)
                        .fillMaxWidth()
                        .aspectRatio(if (photo.poster) 2f / 3f else 16f / 9f)
                        .clip(InkShapes.Card),
                )
            }
        }
        BasicText(
            "${pager.currentPage + 1} of ${photos.size}",
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 18.dp),
            style = InkText.kicker().copy(color = Color.White.copy(alpha = 0.8f)),
        )
        InkIconButton(
            InkIcons.Close,
            "Close",
            onClose,
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp),
            tint = Color.White,
        )
    }
}

private fun initials(name: String): String =
    name
        .split(' ')
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
