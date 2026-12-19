package moe.boundless.ui.app.series

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.series.metadata.InfoCollapse
import moe.boundless.feature.series.metadata.InfoPart
import moe.boundless.feature.series.metadata.InfoSections
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.ScoreBreakdown
import moe.boundless.feature.series.metadata.ScoreTile
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.about_alt_titles
import moe.boundless.ui.app.resources.about_breakdown
import moe.boundless.ui.app.resources.about_characters
import moe.boundless.ui.app.resources.about_details
import moe.boundless.ui.app.resources.about_failed
import moe.boundless.ui.app.resources.about_from
import moe.boundless.ui.app.resources.about_hide_spoilers
import moe.boundless.ui.app.resources.about_links
import moe.boundless.ui.app.resources.about_loading
import moe.boundless.ui.app.resources.about_scores
import moe.boundless.ui.app.resources.about_show_spoilers
import moe.boundless.ui.app.resources.about_tags
import moe.boundless.ui.app.resources.series_retry
import moe.boundless.ui.app.resources.series_show_less
import moe.boundless.ui.app.resources.series_show_more
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/**
 * What the databases know about the title, under the page's own fields: scores, ranks, details, other names, tags, characters and
 * where to read or buy it. Long lists fold; spoiler tags stay hidden until asked for.
 */
@Composable
internal fun AboutSections(
    state: MetadataUiState,
    onEvent: (MetadataEvent) -> Unit,
) {
    val sections = state.sections
    when {
        sections != null && !sections.isEmpty -> {
            Sections(sections, state, onEvent)
        }

        state.isLoading -> {
            Field(stringResource(Res.string.about_details)) { MonoLabel(stringResource(Res.string.about_loading)) }
        }

        state.error != null -> {
            Field(stringResource(Res.string.about_details)) {
                BasicText(stringResource(Res.string.about_failed), style = MintType.body(LocalMintFonts.current))
                MintTextAction(stringResource(Res.string.series_retry), { onEvent(MetadataEvent.Retry) }, Modifier.offset(x = (-6).dp))
            }
        }
    }
}

@Composable
private fun Sections(
    sections: InfoSections,
    state: MetadataUiState,
    onEvent: (MetadataEvent) -> Unit,
) {
    val open = LocalUriHandler.current
    if (sections.scores.isNotEmpty()) {
        Field(stringResource(Res.string.about_scores)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                sections.scores.forEach { tile -> Score(tile) { tile.url?.let(open::openUri) } }
            }
            sections.ranks.forEach { MonoLabel(it, color = MintColors.Bone) }
        }
    } else if (sections.ranks.isNotEmpty()) {
        Field(stringResource(Res.string.about_scores)) { sections.ranks.forEach { MonoLabel(it, color = MintColors.Bone) } }
    }
    sections.breakdown?.let { Breakdown(it) }
    if (sections.details.isNotEmpty()) {
        val all = InfoPart.Details in state.expanded
        Field(stringResource(Res.string.about_details)) {
            val shown = if (all) sections.details else sections.details.take(InfoCollapse.DETAILS)
            shown.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MonoLabel(row.label, Modifier.width(112.dp).padding(top = 3.dp))
                    BasicText(row.value, Modifier.weight(1f), style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Bone))
                }
            }
            if (sections.details.size > InfoCollapse.DETAILS) More(all) { onEvent(MetadataEvent.ToggleExpanded(InfoPart.Details)) }
        }
    }
    if (sections.altTitles.isNotEmpty()) {
        val all = InfoPart.AltTitles in state.expanded
        Field(stringResource(Res.string.about_alt_titles)) {
            val shown = if (all) sections.altTitles else sections.altTitles.take(InfoCollapse.ALT_TITLES)
            shown.forEach { BasicText(it, style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Bone)) }
            if (sections.altTitles.size > InfoCollapse.ALT_TITLES) More(all) { onEvent(MetadataEvent.ToggleExpanded(InfoPart.AltTitles)) }
        }
    }
    if (sections.tags.isNotEmpty() || sections.hasSpoilerTags) {
        val all = InfoPart.Tags in state.expanded
        Field(stringResource(Res.string.about_tags)) {
            val accent = LocalMintAccent.current
            val shown = if (all) sections.tags else sections.tags.take(InfoCollapse.TAGS)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.forEach { MonoLabel(it.name, color = if (it.spoiler) accent else MintColors.Bone) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (sections.tags.size > InfoCollapse.TAGS) More(all) { onEvent(MetadataEvent.ToggleExpanded(InfoPart.Tags)) }
                if (sections.hasSpoilerTags) {
                    val word = if (state.showSpoilers) Res.string.about_hide_spoilers else Res.string.about_show_spoilers
                    Toggle(stringResource(word)) { onEvent(MetadataEvent.ToggleSpoilers) }
                }
            }
        }
    }
    sections.characters.forEach { group ->
        Field(group.title.ifBlank { stringResource(Res.string.about_characters) }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                group.people.forEach { person ->
                    Column(Modifier.widthIn(max = 150.dp)) {
                        BasicText(person.name, style = MintType.title(LocalMintFonts.current), maxLines = 2)
                    }
                }
            }
        }
    }
    if (sections.links.isNotEmpty()) {
        Field(stringResource(Res.string.about_links)) {
            FlowRow(Modifier.offset(x = (-6).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                sections.links.forEach { link -> MintTextAction(link.label, { open.openUri(link.url) }) }
            }
        }
    }
    if (sections.credits.isNotBlank()) {
        MonoLabel(stringResource(Res.string.about_from, sections.credits), Modifier.padding(bottom = 16.dp), maxLines = 2)
    }
}

/** One database's score: the big figure, its scale beside it, and the votes under; a tap opens the title on that site. */
@Composable
private fun Score(
    tile: ScoreTile,
    onOpen: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    Column(
        Modifier.then(if (tile.url != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MonoLabel(tile.site)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(tile.display, style = MintType.figure(fonts).copy(fontSize = 30.sp))
            tile.outOf?.let { MonoLabel(it, Modifier.padding(bottom = 4.dp)) }
        }
        tile.votes?.let { MonoLabel(it) }
    }
}

/** How readers scored it, as thin bars, and what they did with it. */
@Composable
private fun Breakdown(breakdown: ScoreBreakdown) {
    val accent = LocalMintAccent.current
    Field(stringResource(Res.string.about_breakdown)) {
        if (breakdown.bars.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().height(72.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                breakdown.bars.forEach { bar ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(bar.fraction.coerceAtLeast(0.02f))
                                .background(if (bar.fraction >= 1f) accent else MintColors.Bone.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                MonoLabel(breakdown.bars.first().label, Modifier.weight(1f))
                MonoLabel(breakdown.bars.last().label)
            }
        }
        if (breakdown.lists.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                breakdown.lists.forEach { MonoLabel("${it.label} ${(it.share * 100).toInt()}%", color = MintColors.Bone) }
            }
        }
        if (breakdown.facts.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                breakdown.facts.forEach { MonoLabel("${it.label} ${it.value}", color = MintColors.Bone) }
            }
        }
    }
}

@Composable
private fun More(
    all: Boolean,
    onToggle: () -> Unit,
) = Toggle(stringResource(if (all) Res.string.series_show_less else Res.string.series_show_more), onToggle)

@Composable
private fun Toggle(
    text: String,
    onToggle: () -> Unit,
) {
    Box(
        Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onToggle).padding(end = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) { MonoLabel(text, color = MintColors.Bone) }
}
