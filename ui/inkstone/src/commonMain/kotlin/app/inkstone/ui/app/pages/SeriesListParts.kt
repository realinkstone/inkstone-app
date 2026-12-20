package app.inkstone.ui.app.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkChip
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.SeasonTab
import moe.boundless.feature.series.SeriesEvent

/**
 * The line over the chapter or volume list: the languages the chapters come in (only when there is more than one), the
 * sort and, where chapters can be saved, the download arrow with its choices. A language chip shows only that language;
 * tapping it again shows them all.
 */
@Composable
internal fun ListTools(
    languages: List<String>,
    language: String?,
    sort: ChapterSort,
    canSort: Boolean,
    onEvent: (SeriesEvent) -> Unit,
    canDownload: Boolean = false,
    downloaded: Int = 0,
) {
    val c = Ink.colors
    var choices by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = InkSpace.Gutter, end = 8.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (languages.size > 1) {
                    InkChip("All", selected = language == null, onClick = { onEvent(SeriesEvent.SelectLanguage(null)) })
                    for (code in languages) {
                        val on = code == language
                        InkChip(
                            languageName(code),
                            selected = on,
                            onClick = { onEvent(SeriesEvent.SelectLanguage(if (on) null else code)) },
                        )
                    }
                }
            }
            if (canSort) {
                val newest = sort == ChapterSort.NewestFirst
                Row(
                    Modifier
                        .padding(start = 8.dp)
                        .clip(InkShapes.Pill)
                        .inkClickable(role = Role.Button, scale = 0.94f) {
                            onEvent(SeriesEvent.SetSort(if (newest) ChapterSort.OldestFirst else ChapterSort.NewestFirst))
                        }.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InkIcon(InkIcons.Direction, tint = c.text, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    BasicText(if (newest) "Newest first" else "Oldest first", style = InkText.action().copy(color = c.text))
                }
            }
            if (canDownload) {
                InkIconButton(
                    InkIcons.Download,
                    if (choices) "Close download options" else "Download",
                    { choices = !choices },
                    tint = if (choices) c.seal else c.text,
                )
            }
        }
        // What to download, opened from the arrow: a single chapter is a swipe to the right on its row.
        AnimatedVisibility(choices && canDownload) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = InkSpace.Gutter, end = InkSpace.Gutter, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val pick: (SeriesEvent) -> Unit = {
                    onEvent(it)
                    choices = false
                }
                InkChip("Next 5", selected = false, onClick = { pick(SeriesEvent.DownloadNext(5)) })
                InkChip("Unread", selected = false, onClick = { pick(SeriesEvent.DownloadUnread) })
                InkChip("All", selected = false, onClick = { pick(SeriesEvent.DownloadAll) })
                if (downloaded > 0) InkChip("Remove $downloaded", selected = false, onClick = { pick(SeriesEvent.DeleteAllDownloads) })
            }
        }
    }
}

/** The seasons of a video title, one chip each with its episode count. */
@Composable
internal fun SeasonChips(
    seasons: List<SeasonTab>,
    selected: String?,
    onPick: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (season in seasons) {
            InkChip(
                "${season.label} · ${season.count}",
                selected = season.id == selected,
                onClick = { onPick(season.id) },
            )
        }
    }
}

/** One volume: its cover, 2 by 3, with its name and the source's line under it. A read volume is quieter and carries a check. */
@Composable
internal fun VolumeCard(
    row: ChapterRow,
    sourceId: String,
    headers: Map<String, String>?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Ink.colors
    val cover = row.thumbnail?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) }
    Column(modifier.inkClickable(role = Role.Button, scale = 0.95f, onClick = onOpen).semantics { contentDescription = row.title }) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(InkShapes.Cover)
                .border(1.dp, c.hairline, InkShapes.Cover),
        ) {
            if (cover != null) {
                InkImage(cover, Modifier.fillMaxSize())
            } else {
                // No picture: the volume's number large on the tile, so the grid still reads.
                Box(Modifier.fillMaxSize().background(c.tile), contentAlignment = Alignment.Center) {
                    BasicText(row.numberText.ifEmpty { "?" }, style = InkText.figure(32).copy(color = c.muted))
                }
            }
            if (row.isRead) {
                Box(Modifier.fillMaxSize().background(c.paper.copy(alpha = 0.45f)))
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(c.seal),
                    contentAlignment = Alignment.Center,
                ) { InkIcon(InkIcons.Check, tint = c.onSeal, size = 14.dp) }
            } else if (row.progressFraction > 0.0) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))),
                )
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(row.progressFraction.toFloat().coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(c.seal),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        BasicText(
            row.title,
            style = InkText.title().copy(color = if (row.isRead) c.muted else c.ink),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        // The source's line for the volume, such as "9 chapters".
        row.scanlator?.let { BasicText(it, style = InkText.small(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** How many volume covers fit side by side in [width] dp: at least three, each about 120 wide. */
internal fun volumeColumns(width: Float): Int = (width / VOLUME_WIDTH).toInt().coerceAtLeast(3)

/** A chapter's language as a reader says it. Codes the table does not know show as written, in capitals. */
internal fun languageName(code: String): String = LANGUAGE_NAMES[code] ?: LANGUAGE_NAMES[code.substringBefore('-')] ?: code.uppercase()

/** How long ago a chapter came out, short: today, 3 d, 5 w, 4 mo, 2 y. */
internal fun chapterAge(
    millis: Long,
    now: Long,
): String {
    val days = (now - millis) / DAY_MS
    return when {
        days < 1 -> "today"
        days < 14 -> "$days d ago"
        days < 60 -> "${days / 7} w ago"
        days < 365 -> "${days / 30} mo ago"
        else -> "${days / 365} y ago"
    }
}

private const val VOLUME_WIDTH = 120f
private const val DAY_MS = 86_400_000L

private val LANGUAGE_NAMES =
    mapOf(
        "en" to "English",
        "fr" to "French",
        "es" to "Spanish",
        "es-la" to "Spanish (Latin America)",
        "es-419" to "Spanish (Latin America)",
        "pt" to "Portuguese",
        "pt-br" to "Portuguese (Brazil)",
        "de" to "German",
        "it" to "Italian",
        "ru" to "Russian",
        "pl" to "Polish",
        "tr" to "Turkish",
        "ar" to "Arabic",
        "id" to "Indonesian",
        "vi" to "Vietnamese",
        "th" to "Thai",
        "ja" to "Japanese",
        "ko" to "Korean",
        "zh" to "Chinese",
        "zh-hk" to "Chinese (Hong Kong)",
        "uk" to "Ukrainian",
        "nl" to "Dutch",
        "hi" to "Hindi",
        "fil" to "Filipino",
        "ms" to "Malay",
    )
