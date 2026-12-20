package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkRule
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.metadata.DetailRow
import moe.boundless.feature.series.metadata.InfoCollapse
import moe.boundless.feature.series.metadata.InfoPart
import moe.boundless.feature.series.metadata.InfoSections
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.ScoreTile

/**
 * The details that fill out a title page: what the source says (status, score, author, publisher) and, when a public database knows
 * the title, its scores, facts, other names, tags and characters. Each part is a kicker over its content, the parts parted by a
 * hairline, so the half reads like a set page. [rule] draws the hairline above the first part.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeriesAbout(
    header: SeriesHeader,
    about: MetadataUiState,
    onEvent: (MetadataEvent) -> Unit,
    rule: Boolean = true,
) {
    val sections = about.sections?.takeUnless { it.isEmpty }
    Column(Modifier.fillMaxWidth()) {
        AboutPart("Details", rule = rule, note = if (about.isLoading) "Looking it up" else null) {
            sections?.scores?.takeIf { it.isNotEmpty() }?.let { Scores(it) }
            sections?.ranks?.takeIf { it.isNotEmpty() }?.let { ranks ->
                BasicText(
                    ranks.joinToString("  ·  "),
                    Modifier.padding(start = InkSpace.Gutter, end = InkSpace.Gutter, bottom = 20.dp),
                    style = InkText.small(),
                )
            }
            Facts(ownFacts(header, sections) + sections?.details.orEmpty())
        }
        sections?.altTitles?.takeIf { it.isNotEmpty() }?.let { names ->
            val open = InfoPart.AltTitles in about.expanded
            AboutPart("Other names") {
                val shown = if (open) names else names.take(InfoCollapse.ALT_TITLES)
                Column(Modifier.padding(horizontal = InkSpace.Gutter), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.forEach { BasicText(it, style = InkText.body()) }
                }
                if (names.size > InfoCollapse.ALT_TITLES) {
                    AboutLink(
                        if (open) "Show fewer" else "Show all ${names.size}",
                    ) { onEvent(MetadataEvent.ToggleExpanded(InfoPart.AltTitles)) }
                }
            }
        }
        sections?.tags?.filter { !it.genre && (!it.spoiler || about.showSpoilers) }?.takeIf { it.isNotEmpty() }?.let { tags ->
            val open = InfoPart.Tags in about.expanded
            AboutPart("Tags") {
                FlowRow(
                    Modifier.padding(horizontal = InkSpace.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (if (open) tags else tags.take(InfoCollapse.TAGS)).forEach { tag ->
                        BasicText(
                            tag.name,
                            Modifier
                                .clip(InkShapes.Pill)
                                .border(1.dp, if (tag.spoiler) Ink.colors.seal.copy(alpha = 0.4f) else Ink.colors.hairline, InkShapes.Pill)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            style = InkText.small().copy(color = if (tag.spoiler) Ink.colors.seal else Ink.colors.text),
                            maxLines = 1,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (tags.size > InfoCollapse.TAGS) {
                        AboutLink(
                            if (open) "Show fewer" else "Show all ${tags.size}",
                        ) { onEvent(MetadataEvent.ToggleExpanded(InfoPart.Tags)) }
                    }
                    if (sections.hasSpoilerTags) {
                        AboutLink(if (about.showSpoilers) "Hide spoilers" else "Show spoilers") { onEvent(MetadataEvent.ToggleSpoilers) }
                    }
                }
            }
        }
        sections?.characters?.firstOrNull()?.takeIf { it.people.isNotEmpty() }?.let { group ->
            AboutPart(group.title) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = InkSpace.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    group.people.take(CHARACTERS).forEach { person ->
                        Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(64.dp).clip(CircleShape).border(1.dp, Ink.colors.hairline, CircleShape)) {
                                InkImage(person.imageUrl?.let { ImageRef(it) }, Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.height(8.dp))
                            BasicText(
                                person.name,
                                style = InkText.small().copy(color = Ink.colors.text, textAlign = TextAlign.Center),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        sections?.let { found ->
            val host = LocalInkstoneHost.current
            InkRule(Modifier.padding(horizontal = InkSpace.Gutter))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(enabled = found.pageUrl != null, role = Role.Button) { found.pageUrl?.let(host::openUrl) }
                    .padding(horizontal = InkSpace.Gutter, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { BasicText(found.credits.ifBlank { "Details from ${found.provider}" }, style = InkText.small()) }
        }
    }
}

/** A part of the About half: a hairline, the kicker (and a quiet note at its end), then the content, which sets its own sides. */
@Composable
internal fun AboutPart(
    title: String,
    modifier: Modifier = Modifier,
    rule: Boolean = true,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (rule) InkRule(Modifier.padding(horizontal = InkSpace.Gutter))
        Row(Modifier.padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 22.dp, bottom = 12.dp)) {
            InkKicker(title, Modifier.weight(1f))
            note?.let { InkKicker(it, color = Ink.colors.seal) }
        }
        content()
        Spacer(Modifier.height(20.dp))
    }
}

/** A word in the seal that does something (Read more, Show spoilers), as tall as a finger. */
@Composable
internal fun AboutLink(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .padding(start = InkSpace.Gutter - 8.dp)
            .heightIn(min = 44.dp)
            .clip(InkShapes.Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) { BasicText(text, style = InkText.action().copy(color = Ink.colors.seal)) }
}

// Scores side by side: the site, the big figure in the serif with its scale on the same baseline, the votes under it.
@Composable
private fun Scores(tiles: List<ScoreTile>) {
    val host = LocalInkstoneHost.current
    Row(
        Modifier
            .horizontalScroll(
                rememberScrollState(),
            ).padding(PaddingValues(start = InkSpace.Gutter, end = InkSpace.Gutter, bottom = 14.dp)),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tiles.forEach { tile ->
            Column(
                Modifier
                    .widthIn(min = 112.dp)
                    .clip(InkShapes.Card)
                    .background(Ink.colors.tile)
                    .border(1.dp, Ink.colors.hairline, InkShapes.Card)
                    .clickable(enabled = tile.url != null, role = Role.Button) { tile.url?.let(host::openUrl) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                InkKicker(tile.site)
                Spacer(Modifier.height(6.dp))
                Row {
                    BasicText(tile.display, Modifier.alignByBaseline(), style = InkText.figure(32))
                    tile.outOf?.let { BasicText(" $it", Modifier.alignByBaseline(), style = InkText.small()) }
                }
                tile.votes?.let {
                    Spacer(Modifier.height(4.dp))
                    BasicText(it, style = InkText.small())
                }
            }
        }
    }
}

// Label over value, two to a row, so short facts fill the width instead of running down the page.
@Composable
private fun Facts(rows: List<DetailRow>) {
    if (rows.isEmpty()) return
    Column(Modifier.padding(horizontal = InkSpace.Gutter), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { row ->
                    Column(Modifier.weight(1f)) {
                        InkKicker(row.label)
                        Spacer(Modifier.height(4.dp))
                        BasicText(row.value, style = InkText.title(), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// What the source itself says, first, so a title no database knows still gets a filled page.
private fun ownFacts(
    header: SeriesHeader,
    sections: InfoSections?,
): List<DetailRow> {
    val known =
        sections
            ?.details
            .orEmpty()
            .map { it.label.lowercase() }
            .toSet()
    return buildList {
        statusWord(header.status)?.let { add(DetailRow("Status", it)) }
        header.year?.takeIf { it.isNotBlank() && "year" !in known && "released" !in known }?.let { add(DetailRow("Year", it)) }
        header.communityRating?.takeIf { it > 0.0 && sections?.scores.isNullOrEmpty() }?.let {
            add(DetailRow("Score", ((it * 10).toInt() / 10.0).toString()))
        }
        header.author?.takeIf { it.isNotBlank() && "author" !in known }?.let { add(DetailRow("Author", it)) }
        header.publisher?.takeIf { it.isNotBlank() && "publisher" !in known }?.let { add(DetailRow("Publisher", it)) }
        add(DetailRow("Source", header.sourceName))
    }.filterNot { it.label.lowercase() in known }
}

private fun statusWord(status: MangaStatus): String? =
    when (status) {
        MangaStatus.Ongoing -> "Ongoing"
        MangaStatus.Completed -> "Completed"
        MangaStatus.Hiatus -> "On hiatus"
        MangaStatus.Cancelled -> "Cancelled"
        MangaStatus.Unknown -> null
    }

private const val CHARACTERS = 12
