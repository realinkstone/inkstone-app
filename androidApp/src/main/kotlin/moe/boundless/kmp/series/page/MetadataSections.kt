package moe.boundless.kmp.series.page

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextRole
import moe.boundless.data.metadata.MetaLink
import moe.boundless.feature.series.metadata.BreakdownBar
import moe.boundless.feature.series.metadata.DetailRow
import moe.boundless.feature.series.metadata.InfoCollapse
import moe.boundless.feature.series.metadata.InfoPart
import moe.boundless.feature.series.metadata.InfoSections
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.ScoreBreakdown
import moe.boundless.feature.series.metadata.ScoreGridRules
import moe.boundless.feature.series.metadata.ScoreTile
import moe.boundless.feature.series.metadata.TagChip
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.panel.PanelCard
import moe.boundless.kmp.ui.panel.SecondaryTextButton
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.ink
import moe.boundless.kmp.ui.theme.panel

private const val CHIP_ALPHA = 0.14f
private const val STRONG_CHIP_ALPHA = 0.28f
private const val SEPARATOR_ALPHA = 0.10f
private const val TRACK_ALPHA = 0.06f
private const val CELL_WIDTH_DP = 150
private const val GRID_MAX = 4
private const val HISTOGRAM_HEIGHT_DP = 64
private const val SCORE_SIZE_SP = 26
private const val INLINE_SCORE_SIZE_SP = 22
private const val CAPS_SIZE_SP = 10.5f
private const val RANK_ICON_DP = 15
private const val CHEVRON_DP = 18
private const val DETAIL_COLUMNS = 2
private const val MIN_FILL = 0.03f
private const val MAX_LINKS = 8

// One card of the Info page: a title, an optional line under it, then the part's own content.
@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val theme = MaterialTheme.panel
    PanelCard(modifier = modifier.fillMaxWidth(), onClick = onClick, onClickLabel = onClickLabel) {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = theme.ink(TextRole.Title))
                if (!subtitle.isNullOrEmpty()) Text(subtitle, style = theme.ink(TextRole.Meta))
            }
            content()
        }
    }
}

// A small rounded pill: accent tinted for the scores and genres, neutral for the rest.
@Composable
internal fun Chip(
    text: String,
    strong: Boolean = false,
) {
    val theme = MaterialTheme.panel
    // Ink stays the page's text color so it reads on any surface; the accent only tints the pill.
    val tint = if (strong) theme.accentInk else theme.text
    Text(
        text = text,
        style = theme.ink(TextRole.Meta).copy(color = theme.text, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium),
        modifier =
            Modifier
                .background(tint.copy(alpha = if (strong) STRONG_CHIP_ALPHA else CHIP_ALPHA), theme.shapes.pill)
                .padding(horizontal = Dimens.spaceM, vertical = Dimens.spaceXs + 2.dp),
    )
}

// The Flutter Scores card: its title, then cells split by hairlines edge to edge, the rankings as lines and Breakdown for the rest.
@Composable
internal fun ScoresCard(sections: InfoSections) {
    val theme = MaterialTheme.panel
    val grid = sections.scores.take(GRID_MAX)
    val extra = sections.scores.drop(GRID_MAX)
    val breakdown = sections.breakdown
    var open by rememberSaveable { mutableStateOf(false) }
    PanelCard(modifier = Modifier.fillMaxWidth().animateContentSize(), padding = PaddingValues(0.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.metadata_scores),
                style = theme.ink(TextRole.Title),
                modifier =
                    Modifier
                        .padding(
                            start = Dimens.panelCardPadding,
                            top = Dimens.panelCardPadding,
                            end = Dimens.panelCardPadding,
                            bottom = 10.dp,
                        ).semantics { heading() },
            )
            if (grid.isNotEmpty()) ScoreGrid(grid)
            if (sections.ranks.isNotEmpty()) {
                Hairline()
                Column(Modifier.padding(vertical = 6.dp)) { for (rank in sections.ranks) RankLine(rank) }
            }
            if (breakdown != null || extra.isNotEmpty()) {
                Hairline()
                BreakdownToggle(open = open, moreSites = extra.size, onClick = { open = !open })
                if (open) {
                    Box(Modifier.padding(start = Dimens.panelCardPadding, top = 2.dp, end = Dimens.panelCardPadding, bottom = 18.dp)) {
                        BreakdownBody(extra = extra, breakdown = breakdown)
                    }
                }
            }
        }
    }
}

@Composable
private fun separatorColor(): Color =
    Color(
        MaterialTheme.panel.look.surface
            .glassInk(SEPARATOR_ALPHA.toDouble()),
    )

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(separatorColor()))
}

// The cells in rows of balanced columns (see ScoreGridRules), split by hairlines; one column stacks them as label and value rows.
@Composable
private fun ScoreGrid(tiles: List<ScoreTile>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ScoreGridRules.columns(tiles.size, maxWidth.value, CELL_WIDTH_DP.toFloat())
        Column(Modifier.fillMaxWidth()) {
            tiles.chunked(columns).forEachIndexed { index, row ->
                if (index > 0) Hairline()
                if (columns == 1) {
                    ScoreCell(row.single(), stacked = false, modifier = Modifier.fillMaxWidth())
                } else {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        for (column in 0 until columns) {
                            val tile = row.getOrNull(column)
                            if (column > 0) {
                                Box(
                                    Modifier.width(1.dp).fillMaxHeight().background(
                                        if (tile !=
                                            null
                                        ) {
                                            separatorColor()
                                        } else {
                                            Color.Transparent
                                        },
                                    ),
                                )
                            }
                            if (tile != null) {
                                ScoreCell(tile, stacked = true, modifier = Modifier.weight(1f).fillMaxHeight())
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

// The site in small caps, the number big with what it is out of, and how many readers gave it. A page that is known opens on tap.
@Composable
private fun ScoreCell(
    tile: ScoreTile,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    val uri = LocalUriHandler.current
    val link = tile.url
    val tap = if (link != null) Modifier.clickable(role = Role.Button) { uri.openUri(link) } else Modifier
    val spoken = listOfNotNull(tile.site, tile.display, tile.outOf, tile.votes).joinToString(" ")
    Box(modifier.then(tap).semantics(mergeDescendants = true) { contentDescription = spoken }) {
        if (stacked) {
            Column(Modifier.fillMaxWidth().padding(start = Dimens.panelCardPadding, top = 14.dp, end = 10.dp, bottom = 14.dp)) {
                ScoreLabel(tile.site)
                ScoreValue(tile, SCORE_SIZE_SP, Modifier.padding(top = 6.dp))
                tile.votes?.let { ScoreVotes(it, Modifier.padding(top = 4.dp)) }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Dimens.panelCardPadding, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ScoreLabel(tile.site)
                    tile.votes?.let { ScoreVotes(it) }
                }
                ScoreValue(tile, INLINE_SCORE_SIZE_SP)
            }
        }
    }
}

@Composable
private fun capsStyle(): TextStyle {
    val theme = MaterialTheme.panel
    return theme
        .ink(
            TextRole.Meta,
        ).copy(color = theme.textMuted, fontWeight = FontWeight.Bold, fontSize = CAPS_SIZE_SP.sp, letterSpacing = 1.sp)
}

@Composable
private fun ScoreLabel(site: String) {
    Text(site.uppercase(), style = capsStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ScoreValue(
    tile: ScoreTile,
    size: Int,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            tile.display,
            style =
                theme.ink(TextRole.Title).copy(
                    fontSize = size.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    fontFeatureSettings = "tnum",
                ),
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
        tile.outOf?.let {
            Text(
                it,
                style = theme.ink(TextRole.Meta).copy(color = theme.textMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

@Composable
private fun ScoreVotes(
    text: String,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    Text(
        text,
        style = theme.ink(TextRole.Meta).copy(color = theme.textMuted, fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

// "#12 Highest Rated All Time", the number set bold, with a small ranking mark before it.
@Composable
private fun RankLine(rank: String) {
    val theme = MaterialTheme.panel
    val number = rank.substringBefore(' ').takeIf { it.startsWith("#") }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Dimens.panelCardPadding, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Outlined.Leaderboard,
            contentDescription = null,
            tint = theme.accentInk,
            modifier = Modifier.padding(top = 2.dp).size(RANK_ICON_DP.dp),
        )
        Text(
            text =
                buildAnnotatedString {
                    if (number != null) {
                        withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = theme.text)) { append(number) }
                        withStyle(SpanStyle(color = theme.text.copy(alpha = 0.84f))) { append(rank.removePrefix(number)) }
                    } else {
                        withStyle(SpanStyle(color = theme.text.copy(alpha = 0.84f))) { append(rank) }
                    }
                },
            style = theme.ink(TextRole.RowLabel).copy(fontSize = 13.5.sp),
        )
    }
}

// The full width Breakdown row, 48 high, with a turning chevron and how many more sites wait inside.
@Composable
private fun BreakdownToggle(
    open: Boolean,
    moreSites: Int,
    onClick: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "breakdown-chevron")
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { stateDescription = if (open) "expanded" else "collapsed" }
                .padding(start = Dimens.panelCardPadding, top = 10.dp, end = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.metadata_breakdown),
            style =
                theme
                    .ink(
                        TextRole.RowLabel,
                    ).copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = theme.text.copy(alpha = 0.9f)),
            modifier = Modifier.weight(1f),
        )
        if (moreSites > 0) {
            Text(
                pluralStringResource(R.plurals.metadata_more_sites, moreSites, moreSites),
                style = theme.ink(TextRole.Meta).copy(color = theme.textMuted, fontSize = 12.5.sp),
            )
        }
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = theme.text.copy(alpha = 0.6f),
            modifier = Modifier.size(CHEVRON_DP.dp + 4.dp).rotate(turn),
        )
    }
}

// What opens: the scores past the grid, how readers scored it, what they do with it and how many care.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BreakdownBody(
    extra: List<ScoreTile>,
    breakdown: ScoreBreakdown?,
) {
    val theme = MaterialTheme.panel
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (extra.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.metadata_more_scores).uppercase(), style = capsStyle())
                for (tile in extra) MoreScoreRow(tile)
            }
        }
        if (breakdown == null) return@Column
        if (breakdown.bars.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val title = breakdown.source?.let { stringResource(R.string.metadata_score_histogram_of, it) }
                Text((title ?: stringResource(R.string.metadata_score_histogram)).uppercase(), style = capsStyle())
                Histogram(breakdown.bars)
            }
        }
        if (breakdown.lists.isNotEmpty()) {
            val palette =
                listOf(
                    theme.accent.stops.first(),
                    theme.accent.stops.last(),
                    theme.text.copy(alpha = 0.7f),
                    theme.textMuted,
                    theme.textMuted.copy(alpha = 0.5f),
                    theme.accent.tint.copy(alpha = 0.5f),
                )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val title = breakdown.source?.let { stringResource(R.string.metadata_list_shares_of, it) }
                Text((title ?: stringResource(R.string.metadata_list_shares)).uppercase(), style = capsStyle())
                Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    breakdown.lists.forEachIndexed { index, slice ->
                        Box(Modifier.weight(slice.share.coerceAtLeast(0.01f)).fillMaxHeight().background(palette[index % palette.size]))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    breakdown.lists.forEachIndexed { index, slice ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(palette[index % palette.size]))
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = theme.textMuted)) { append(slice.label + " ") }
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = theme.text.copy(alpha = 0.88f))) {
                                        append(String.format("%,d", slice.count))
                                    }
                                },
                                style = theme.ink(TextRole.Meta).copy(fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                }
            }
        }
        if (breakdown.facts.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.spaceXl)) {
                for (fact in breakdown.facts) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(fact.label.uppercase(), style = capsStyle())
                        Text(
                            fact.value,
                            style =
                                theme
                                    .ink(
                                        TextRole.Title,
                                    ).copy(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

// A score past the grid: the site and its ratings, then its value on its own scale. A page that is known opens on tap.
@Composable
private fun MoreScoreRow(tile: ScoreTile) {
    val theme = MaterialTheme.panel
    val uri = LocalUriHandler.current
    val link = tile.url
    val tap = if (link != null) Modifier.clickable(role = Role.Button) { uri.openUri(link) } else Modifier
    Row(
        Modifier
            .fillMaxWidth()
            .then(tap)
            .padding(vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = theme.text.copy(alpha = 0.88f))) { append(tile.site) }
                tile.votes?.let { withStyle(SpanStyle(color = theme.textMuted)) { append(" · $it") } }
            },
            style = theme.ink(TextRole.RowLabel).copy(fontSize = 13.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).alignByBaseline(),
        )
        Text(
            tile.display,
            style = theme.ink(TextRole.Title).copy(fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
            modifier = Modifier.alignByBaseline(),
        )
        tile.outOf?.let {
            Text(
                it,
                style = theme.ink(TextRole.Meta).copy(color = theme.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

// Every step of the scale, the ones nobody gave left as an empty track. A bar is its share of the tallest, with a floor so one
// reader still shows.
@Composable
private fun Histogram(bars: List<BreakdownBar>) {
    val theme = MaterialTheme.panel
    val track = Color(theme.look.surface.glassInk(TRACK_ALPHA.toDouble()))
    val fill = Brush.verticalGradient(theme.accent.stops.reversed())
    Row(Modifier.fillMaxWidth()) {
        for (bar in bars) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "${bar.label}: ${String.format("%,d", bar.count)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(HISTOGRAM_HEIGHT_DP.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(track),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (bar.count > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(bar.fraction.coerceIn(MIN_FILL, 1f))
                                .clip(RoundedCornerShape(4.dp))
                                .background(fill),
                        )
                    }
                }
                Text(
                    bar.label,
                    style = theme.ink(TextRole.Meta).copy(color = theme.textMuted, fontSize = 10.sp, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
            }
        }
    }
}

// Two columns of small caps label over value. The first rows show; More opens the rest.
@Composable
internal fun DetailsCard(
    sections: InfoSections,
    state: MetadataUiState,
    tapToExpand: Boolean,
    onEvent: (MetadataEvent) -> Unit,
) {
    val theme = MaterialTheme.panel
    val open = InfoPart.Details in state.expanded
    val rows: List<DetailRow> = if (open) sections.details else sections.details.take(InfoCollapse.DETAILS)
    val tap = foldTap(tapToExpand, InfoPart.Details, open, sections.details.size, InfoCollapse.DETAILS, onEvent)
    SectionCard(
        title = stringResource(R.string.metadata_details),
        subtitle = sections.credits.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.metadata_credits, it) },
        modifier = Modifier.animateContentSize(),
        onClick = tap?.first,
        onClickLabel = tap?.second,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            for (pair in rows.chunked(DETAIL_COLUMNS)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
                    for (row in pair) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                row.label.uppercase(),
                                style =
                                    theme
                                        .ink(
                                            TextRole.Meta,
                                        ).copy(color = theme.textMuted, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                            )
                            Text(row.value, style = theme.ink(TextRole.RowLabel))
                        }
                    }
                    if (pair.size < DETAIL_COLUMNS) Box(Modifier.weight(1f))
                }
            }
        }
        MoreButton(InfoPart.Details, open, sections.details.size, rows.size, InfoCollapse.DETAILS, onEvent)
    }
}

@Composable
internal fun AltTitlesCard(
    sections: InfoSections,
    state: MetadataUiState,
    tapToExpand: Boolean,
    onEvent: (MetadataEvent) -> Unit,
) {
    val theme = MaterialTheme.panel
    val open = InfoPart.AltTitles in state.expanded
    val titles = if (open) sections.altTitles else sections.altTitles.take(InfoCollapse.ALT_TITLES)
    val tap = foldTap(tapToExpand, InfoPart.AltTitles, open, sections.altTitles.size, InfoCollapse.ALT_TITLES, onEvent)
    SectionCard(
        title = stringResource(R.string.metadata_alt_titles),
        modifier = Modifier.animateContentSize(),
        onClick = tap?.first,
        onClickLabel = tap?.second,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
            for (title in titles) Text(title, style = theme.ink(TextRole.RowLabel))
        }
        MoreButton(InfoPart.AltTitles, open, sections.altTitles.size, titles.size, InfoCollapse.ALT_TITLES, onEvent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagsCard(
    sections: InfoSections,
    state: MetadataUiState,
    tapToExpand: Boolean,
    onEvent: (MetadataEvent) -> Unit,
) {
    val open = InfoPart.Tags in state.expanded
    val chips: List<TagChip> = if (open) sections.tags else sections.tags.take(InfoCollapse.TAGS)
    val tap = foldTap(tapToExpand, InfoPart.Tags, open, sections.tags.size, InfoCollapse.TAGS, onEvent)
    SectionCard(
        title = stringResource(R.string.metadata_genres_tags),
        modifier = Modifier.animateContentSize(),
        onClick = tap?.first,
        onClickLabel = tap?.second,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceS),
        ) {
            for (tag in chips) Chip(tag.name, strong = tag.genre)
        }
        MoreButton(InfoPart.Tags, open, sections.tags.size, chips.size, InfoCollapse.TAGS, onEvent)
        if (sections.hasSpoilerTags) {
            SecondaryTextButton(
                label = stringResource(if (state.showSpoilers) R.string.metadata_hide_spoilers else R.string.metadata_show_spoilers),
                onClick = { onEvent(MetadataEvent.ToggleSpoilers) },
                dense = true,
            )
        }
    }
}

// Where to read it or buy it, and the database's own page, as tappable chips.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LinksCard(
    sections: InfoSections,
    open: (String) -> Unit,
) {
    val links: List<MetaLink> = sections.links.take(MAX_LINKS)
    val page = sections.pageUrl
    if (links.isEmpty() && page == null) return
    SectionCard(title = stringResource(R.string.metadata_links)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceS),
        ) {
            for (link in links) LinkChip(link.label) { open(link.url) }
            if (page != null) LinkChip(stringResource(R.string.metadata_open_page, sections.provider)) { open(page) }
        }
    }
}

@Composable
private fun LinkChip(
    text: String,
    onClick: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val rim = Color(theme.look.surface.glassInk(CHIP_ALPHA.toDouble() + 0.02))
    Row(
        modifier =
            Modifier
                .clip(theme.shapes.pill)
                .background(Color(theme.look.surface.glassInk(CHIP_ALPHA.toDouble())), theme.shapes.pill)
                .border(1.dp, rim, theme.shapes.pill)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = Dimens.spaceM, vertical = Dimens.spaceXs + 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = theme.ink(TextRole.Meta).copy(color = theme.text, fontWeight = FontWeight.SemiBold))
        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = theme.text, modifier = Modifier.size(12.dp))
    }
}

/**
 * What a tap anywhere on a folding card does: the toggle and its spoken label, or null while the setting is off or when everything
 * already shows, so a card with nothing to open is not a button. It is the same event as the More button's, so both animate alike.
 */
@Composable
private fun foldTap(
    enabled: Boolean,
    part: InfoPart,
    open: Boolean,
    total: Int,
    limit: Int,
    onEvent: (MetadataEvent) -> Unit,
): Pair<() -> Unit, String>? {
    if (!enabled || total <= limit) return null
    val label = stringResource(if (open) R.string.metadata_show_less else R.string.metadata_show_more)
    return remember(part, onEvent, label) { { onEvent(MetadataEvent.ToggleExpanded(part)) } to label }
}

// More opens the rest of a folding part, Less folds it. Nothing is drawn when everything already shows.
@Composable
private fun MoreButton(
    part: InfoPart,
    open: Boolean,
    total: Int,
    shown: Int,
    limit: Int,
    onEvent: (MetadataEvent) -> Unit,
) {
    if (total <= limit) return
    val theme = MaterialTheme.panel
    Row(
        modifier =
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { onEvent(MetadataEvent.ToggleExpanded(part)) }
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (open) stringResource(R.string.metadata_less) else stringResource(R.string.metadata_more, total - shown),
            style = theme.ink(TextRole.Meta).copy(color = theme.accentInk, fontWeight = FontWeight.SemiBold),
        )
        Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = theme.accentInk,
            modifier = Modifier.size(CHEVRON_DP.dp),
        )
    }
}
