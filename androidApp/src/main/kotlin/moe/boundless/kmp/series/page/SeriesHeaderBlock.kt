package moe.boundless.kmp.series.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ShadowSpec
import moe.boundless.core.model.design.TextRole
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.LocalSeriesFlightKey
import moe.boundless.kmp.navigation.coverFlightTarget
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.series.SeriesTags
import moe.boundless.kmp.ui.TestTags
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.components.RatingBadge
import moe.boundless.kmp.ui.components.StatusBadge
import moe.boundless.kmp.ui.components.badgeStyle
import moe.boundless.kmp.ui.images.CoverImage
import moe.boundless.kmp.ui.panel.GradientButtonSurface
import moe.boundless.kmp.ui.panel.PanelSurfaceSpec
import moe.boundless.kmp.ui.panel.PosterCover
import moe.boundless.kmp.ui.panel.PosterCovers
import moe.boundless.kmp.ui.panel.panelSurface
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import java.util.Locale

/**
 * The top of the page: the poster, the title and what the details say about it, the genre tags and the synopsis. Every field a
 * source left out is null or empty and draws nothing. A cover the content rules hide is blurred and a tap shows it
 * ([onRevealCover]). Over the backdrop of Liquid Glass the title and lines are white, in Normal they are the theme's ink.
 */
@Composable
internal fun SeriesHeaderBlock(
    header: SeriesHeader,
    facts: HeroFacts,
    synopsisExpanded: Boolean,
    onToggleSynopsis: () -> Unit,
    onRevealCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val onArt = HeroInk.onArt(glass, BackdropRecipes.shown(header.cover != null, header.coverBlurred))
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.screenGutter)
                .padding(top = HeroRecipes.TOP_PADDING_DP.dp, bottom = HeroRecipes.BOTTOM_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceM),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(HeroRecipes.coverGapDp(glass).dp),
            verticalAlignment = if (glass) Alignment.Bottom else Alignment.Top,
        ) {
            Cover(header = header, onReveal = onRevealCover)
            Details(header = header, facts = facts, onArt = onArt, modifier = Modifier.weight(1f))
        }
        if (header.tags.isNotEmpty()) Tags(tags = header.tags)
        val synopsis = header.synopsis
        if (synopsis != null) Synopsis(text = synopsis, expanded = synopsisExpanded, onToggle = onToggleSynopsis)
    }
}

@Composable
private fun Cover(
    header: SeriesHeader,
    onReveal: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val hidden = header.coverBlurred
    val revealLabel = stringResource(R.string.series_reveal_cover)
    val shadow =
        remember(theme.isGlass) {
            PanelSurfaceSpec(
                radiusDp = PosterCovers.radiusDp(theme.isGlass).toFloat(),
                shadow =
                    ShadowSpec(
                        color = HeroRecipes.coverShadow(),
                        dx = 0.0,
                        dy = HeroRecipes.COVER_SHADOW_DY,
                        blur = HeroRecipes.COVER_SHADOW_BLUR,
                        spread = 0.0,
                    ),
            )
        }
    Box(modifier = Modifier.width(HeroRecipes.coverWidthDp(theme.isGlass).dp).panelSurface(shadow)) {
        PosterCover(
            modifier = Modifier.fillMaxWidth().coverFlightTarget(LocalSeriesFlightKey.current).tag(SeriesTags.COVER),
            overlay =
                if (hidden) {
                    { HiddenCoverMark(label = revealLabel, onReveal = onReveal) }
                } else {
                    null
                },
        ) {
            CoverImage(ref = header.cover, blurred = hidden, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BoxScope.HiddenCoverMark(
    label: String,
    onReveal: () -> Unit,
) {
    Box(modifier = Modifier.matchParentSize().clickable(onClickLabel = label, onClick = onReveal), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Outlined.VisibilityOff,
            contentDescription = stringResource(R.string.series_cover_hidden),
            modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(Dimens.spaceS).size(24.dp),
            tint = Color.White,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(
    header: SeriesHeader,
    facts: HeroFacts,
    onArt: Boolean,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val inks = remember(theme, onArt) { DetailInks.of(theme, onArt) }
    val styles = remember(theme, inks, onArt) { DetailStyles.of(theme, inks, onArt) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs)) {
        Text(
            text = header.title,
            style = styles.title,
            maxLines = HeroRecipes.TITLE_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        val rating = header.rating
        if (glass) {
            val byline = bylineOf(header.author, header.publisher)
            if (byline.isNotEmpty()) Text(byline, style = styles.byline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(Dimens.spaceXs))
            if (facts.kinds().isNotEmpty()) FactsLine(facts = facts, styles = styles, inks = inks)
            if (rating != null && rating != ContentRating.Unknown) RatingBadge(rating)
        } else {
            val author = header.author
            if (author !=
                null
            ) {
                Text(
                    stringResource(R.string.series_by_author, author),
                    style = styles.byline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val publisher = header.publisher
            if (publisher != null) {
                Text(
                    stringResource(R.string.series_published_by, publisher),
                    style = styles.byline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val showsBadges = header.status != MangaStatus.Unknown || (rating != null && rating != ContentRating.Unknown)
            if (showsBadges) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(header.status)
                    if (rating != null) RatingBadge(rating)
                }
            }
            val score = header.communityRating
            if (score != null) Score(score = score, ink = theme.textMuted, style = styles.byline)
        }
        Text(
            text = stringResource(R.string.series_source_line, header.sourceName, stringResource(header.medium.seriesLabelRes())),
            style = styles.byline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The inks of the lines beside the poster. */
private class DetailInks(
    val title: Color,
    val byline: Color,
    val facts: Color,
    val star: Color,
) {
    companion object {
        fun of(
            theme: PanelTheme,
            onArt: Boolean,
        ): DetailInks =
            DetailInks(
                title = Color(HeroInk.title(onArt, theme.look.surface.text)),
                byline = Color(HeroInk.byline(onArt, theme.look.surface.textMuted)),
                facts = Color(HeroInk.facts(onArt, theme.look.surface.textMuted)),
                star =
                    Color(
                        Argb.lerp(
                            theme.look.accent.accent
                                .last(),
                            Argb.WHITE,
                            STAR_LIGHTEN,
                        ),
                    ),
            )
    }
}

private const val STAR_LIGHTEN = 0.35

/** The text styles of the lines beside the poster. */
private class DetailStyles(
    val title: TextStyle,
    val byline: TextStyle,
    val facts: TextStyle,
) {
    companion object {
        fun of(
            theme: PanelTheme,
            inks: DetailInks,
            onArt: Boolean,
        ): DetailStyles {
            val glass = theme.isGlass
            val shadow =
                if (onArt) {
                    Shadow(Color.Black.copy(alpha = HeroRecipes.TEXT_SHADOW_ALPHA.toFloat()), blurRadius = HeroRecipes.TEXT_SHADOW_BLUR)
                } else {
                    null
                }
            val base = theme.typography.style(TextRole.Title).copy(color = inks.title, shadow = shadow)
            val title =
                if (glass) {
                    base.copy(
                        fontSize = HeroRecipes.titleSp(true).sp,
                        lineHeight = (HeroRecipes.titleSp(true) * HeroRecipes.TITLE_GLASS_LINE).sp,
                        fontWeight = FontWeight(HeroRecipes.TITLE_GLASS_WEIGHT),
                        letterSpacing = HeroRecipes.TITLE_GLASS_TRACKING_SP.sp,
                    )
                } else {
                    base.copy(fontSize = HeroRecipes.titleSp(false).sp)
                }
            val byline =
                theme.typography.style(TextRole.RowSubtitle).copy(
                    fontSize = HeroRecipes.bylineSp(glass).sp,
                    color = inks.byline,
                    shadow = shadow,
                )
            val facts =
                theme.typography.style(TextRole.Meta).copy(
                    fontSize = HeroRecipes.FACTS_SP.sp,
                    fontWeight = FontWeight(HeroRecipes.FACTS_WEIGHT),
                    letterSpacing = HeroRecipes.FACTS_TRACKING_SP.sp,
                    color = inks.facts,
                    shadow = shadow,
                )
            return DetailStyles(title, byline, facts)
        }
    }
}

/** The source's own score to one decimal, in the reader's number format ("8.3", or "8,3" where a comma is the mark). */
internal fun scoreText(
    score: Double,
    locale: Locale = Locale.getDefault(),
): String = String.format(locale, "%.1f", score)

@Composable
private fun Score(
    score: Double,
    ink: Color,
    style: TextStyle,
) {
    val text = scoreText(score)
    val description = stringResource(R.string.series_score_description, text)
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
    ) {
        Icon(Icons.Outlined.Star, contentDescription = null, modifier = Modifier.size(HeroRecipes.STAR_DP.dp), tint = ink)
        Text(text = text, style = style)
    }
}

/** Status, score and chapter count as one letterspaced line of capitals, dots between. Real data only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactsLine(
    facts: HeroFacts,
    styles: DetailStyles,
    inks: DetailInks,
) {
    val kinds = facts.kinds()
    val statusLabel =
        facts.status
            .badgeStyle()
            ?.label
            ?.let { stringResource(it) }
    val scoreText = facts.score?.let { scoreText(it) }
    val spoken =
        buildList {
            if (FactKind.Status in kinds && statusLabel != null) add(statusLabel)
            if (FactKind.Score in kinds && scoreText != null) add(stringResource(R.string.series_score_description, scoreText))
            if (FactKind.Chapters in kinds) add(pluralStringResource(R.plurals.series_chapter_count, facts.chapters, facts.chapters))
        }.joinToString(", ")
    val dot = remember(inks) { Color.White.copy(alpha = HeroRecipes.FACTS_DOT_ALPHA.toFloat()) }
    FlowRow(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(HeroRecipes.FACTS_GAP_DP.dp),
        verticalArrangement = Arrangement.spacedBy(HeroRecipes.FACTS_LINE_GAP_DP.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        kinds.forEachIndexed { index, kind ->
            key(kind) {
                if (index > 0) Box(Modifier.size(HeroRecipes.FACTS_DOT_DP.dp).background(dot, CircleShape))
                when (kind) {
                    FactKind.Status -> {
                        Text(statusLabel.orEmpty().uppercase(), style = styles.facts)
                    }

                    FactKind.Score -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(
                                Icons.Outlined.Star,
                                contentDescription = null,
                                modifier = Modifier.size(HeroRecipes.STAR_GLASS_DP.dp),
                                tint = inks.star,
                            )
                            Text(scoreText.orEmpty(), style = styles.facts)
                        }
                    }

                    FactKind.Chapters -> {
                        Text(stringResource(R.string.series_facts_chapters, facts.chapters), style = styles.facts)
                    }
                }
            }
        }
    }
}

/** The genre tags: the first few, and "+N more" that opens the rest in place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(tags: List<String>) {
    var expanded by rememberSaveable(tags) { mutableStateOf(false) }
    val shown = TagRecipes.shownCount(tags.size, expanded)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TagRecipes.GAP_DP.dp),
        verticalArrangement = Arrangement.spacedBy(TagRecipes.GAP_DP.dp),
    ) {
        for (index in 0 until shown) key(tags[index]) { TagPill(label = tags[index]) }
        if (TagRecipes.canCollapse(tags.size)) {
            val label =
                if (expanded) {
                    stringResource(R.string.series_tags_less)
                } else {
                    stringResource(R.string.series_tags_more, TagRecipes.hiddenCount(tags.size))
                }
            TagPill(label = label, toggle = true, onClick = { expanded = !expanded }, modifier = Modifier.tag(SeriesTags.TAGS_TOGGLE))
        }
    }
}

@Composable
private fun TagPill(
    label: String,
    modifier: Modifier = Modifier,
    toggle: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val (across, down) = TagRecipes.paddingDp(glass)
    val shape = theme.shapes.pill
    val fill = if (glass) Color(theme.look.surface.glassInk(TagRecipes.GLASS_FILL_ALPHA)) else theme.surfaceSolid
    val line = if (glass) Color(theme.look.surface.glassInk(TagRecipes.GLASS_LINE_ALPHA)) else theme.border
    val style =
        remember(theme, toggle) {
            val ink =
                when {
                    toggle -> theme.accentInk
                    glass -> theme.text.copy(alpha = HeroRecipes.FACTS_ALPHA.toFloat())
                    else -> theme.textMuted
                }
            theme.typography.style(TextRole.RowSubtitle).copy(
                fontSize = TagRecipes.TAG_SP.sp,
                color = ink,
                fontWeight = if (toggle || glass) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    // The press keeps the pill's own size, so the toggle lines up with the tags beside it; touch still reaches 48 dp through
    // Compose's own expansion of a small target.
    val press = if (onClick != null) Modifier.clip(shape).clickable(role = Role.Button, onClick = onClick) else Modifier
    Text(
        text = label,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .then(press)
                .background(fill, shape)
                .border(TagRecipes.BORDER_DP.dp, line, shape)
                .padding(horizontal = across.dp, vertical = down.dp),
    )
}

/** The synopsis, collapsed to four lines with a native toggle that exists only when there is more to show. */
@Composable
private fun Synopsis(
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val theme = MaterialTheme.panel
    // Set once the collapsed text is seen to overflow; it stays set while expanded, when nothing overflows.
    var overflows by remember(text) { mutableStateOf(false) }
    val style =
        remember(theme) {
            theme.typography.style(TextRole.Body).copy(
                color = theme.text.copy(alpha = SYNOPSIS_INK_ALPHA),
                lineHeight =
                    (
                        SYNOPSIS_SP *
                            SYNOPSIS_LINE
                    ).sp,
                fontSize = SYNOPSIS_SP.sp,
            )
        }
    Column {
        Text(
            text = text,
            style = style,
            maxLines = if (expanded) Int.MAX_VALUE else SYNOPSIS_COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow) overflows = true },
        )
        if (overflows || expanded) SynopsisToggle(expanded = expanded, onToggle = onToggle)
    }
}

/**
 * More or Less under the synopsis: the word in the accent ink and a chevron that turns over, starting at the text's own edge. The
 * press area reaches [SYNOPSIS_TOGGLE_REACH] past the word on each side without moving it.
 */
@Composable
private fun SynopsisToggle(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val style =
        remember(theme) {
            theme.typography.style(TextRole.Body).copy(
                color = theme.accentInk,
                fontSize = SYNOPSIS_TOGGLE_SP.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = (SYNOPSIS_TOGGLE_SP * SYNOPSIS_TOGGLE_LINE).sp,
            )
        }
    val calm = rememberReduceMotion()
    val turn by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (calm) snap() else tween(SYNOPSIS_TURN_MS),
        label = "synopsis_chevron",
    )
    Row(
        modifier =
            Modifier
                .offset(x = -SYNOPSIS_TOGGLE_REACH)
                .clip(theme.shapes.button)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = SYNOPSIS_TOGGLE_REACH, vertical = Dimens.spaceM)
                .tag(SeriesTags.SYNOPSIS_TOGGLE),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = stringResource(if (expanded) R.string.series_synopsis_less else R.string.series_synopsis_more),
            style = style,
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = theme.accentInk,
            modifier = Modifier.size(16.dp).rotate(turn),
        )
    }
}

private const val SYNOPSIS_SP = 15f
private const val SYNOPSIS_LINE = 1.55f
private const val SYNOPSIS_INK_ALPHA = 0.9f
private const val SYNOPSIS_TOGGLE_SP = 13.5f
private const val SYNOPSIS_TOGGLE_LINE = 1.2f
private const val SYNOPSIS_TURN_MS = 220
private val SYNOPSIS_TOGGLE_REACH = 8.dp

/**
 * The Continue or Start reading button, with the chapter it opens. The title says what a tap does ("Continue", "Continue, 45%"
 * once the reader stopped partway, "Start reading") and the line under it names the chapter, which the holder authored ("Chapter
 * N" for an unnamed one). While the chapters load it waits with a spinner in place of the play mark.
 */
@Composable
internal fun ResumeButton(
    slot: ResumeSlot,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val loading = slot == ResumeSlot.Loading
    val copy = (slot as? ResumeSlot.Ready)?.resume?.buttonCopy()
    val title =
        when {
            copy == null -> stringResource(R.string.series_loading_chapters)
            copy.percent == null -> stringResource(copy.titleRes)
            else -> stringResource(copy.titleRes, copy.percent)
        }
    val padding = PaddingValues(horizontal = BUTTON_PAD_X.dp, vertical = (if (theme.isGlass) BUTTON_PAD_GLASS_Y else BUTTON_PAD_Y).dp)
    GradientButtonSurface(
        onClick = onResume,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = Dimens.screenGutter, end = Dimens.screenGutter, bottom = Dimens.spaceM)
                .tag(TestTags.CONTINUE_BUTTON),
        enabled = !loading,
        contentPadding = padding,
    ) { ink ->
        if (loading) {
            AppSpinner(modifier = Modifier.size(BUTTON_SPINNER_DP.dp), strokeWidth = 2.dp, color = ink)
        } else {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = ink, modifier = Modifier.size(BUTTON_ICON_DP.dp))
        }
        Spacer(Modifier.width(BUTTON_GAP_DP.dp))
        Column(modifier = Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                color = ink,
                fontSize = BUTTON_TITLE_SP.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = (BUTTON_TITLE_SP * BUTTON_LINE).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (copy != null) {
                Text(
                    text = copy.subtitle,
                    color = ink.copy(alpha = ink.alpha * BUTTON_SUBTITLE_ALPHA),
                    fontSize = BUTTON_SUBTITLE_SP.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = (BUTTON_SUBTITLE_SP * BUTTON_LINE).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private const val BUTTON_PAD_X = 20
private const val BUTTON_PAD_Y = 14
private const val BUTTON_PAD_GLASS_Y = 16
private const val BUTTON_ICON_DP = 20
private const val BUTTON_SPINNER_DP = 16
private const val BUTTON_GAP_DP = 10
private const val BUTTON_TITLE_SP = 15f
private const val BUTTON_SUBTITLE_SP = 12f
private const val BUTTON_LINE = 1.2f
private const val BUTTON_SUBTITLE_ALPHA = 0.8f

internal fun previewHeader(blurred: Boolean = false): SeriesHeader =
    SeriesHeader(
        title = "The Demon King's Friend",
        cover = ImageRef(url = "https://example.com/cover.jpg", sourceId = "alpha"),
        coverBlurred = blurred,
        author = "A. Writer",
        synopsis = "A long synopsis. ".repeat(40),
        tags = listOf("Action", "Fantasy", "Comedy", "Slice of life", "Isekai", "Drama", "Romance"),
        status = MangaStatus.Ongoing,
        publisher = "Alpha Press",
        rating = ContentRating.Mature,
        communityRating = 8.3,
        sourceName = "Alpha Scans",
        medium = SourceMedium.Comics,
    )

private val PreviewFacts = HeroFacts(status = MangaStatus.Ongoing, score = 8.3, chapters = 120)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SeriesHeaderBlockPreview() =
    PreviewLooks {
        Column {
            SeriesHeaderBlock(
                header = previewHeader(),
                facts = PreviewFacts,
                synopsisExpanded = false,
                onToggleSynopsis = {},
                onRevealCover = {},
            )
            ResumeButton(
                slot = ResumeSlot.Ready(ResumeAction("c12", "Chapter 12", isContinue = true, progressFraction = 0.45)),
                onResume = {},
            )
        }
    }

@Preview(name = "Hidden cover, all six looks", showBackground = true)
@Composable
private fun SeriesHeaderBlockHiddenPreview() =
    PreviewLooks {
        SeriesHeaderBlock(
            header = previewHeader(blurred = true),
            facts = PreviewFacts,
            synopsisExpanded = true,
            onToggleSynopsis = {},
            onRevealCover = {},
        )
    }

@Preview(name = "Resume button, all six looks", showBackground = true)
@Composable
private fun ResumeButtonPreview() =
    PreviewLooks {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceM), modifier = Modifier.padding(vertical = Dimens.spaceM)) {
            ResumeButton(slot = ResumeSlot.Ready(ResumeAction("c12", "Chapter 12", isContinue = true)), onResume = {})
            ResumeButton(slot = ResumeSlot.Ready(ResumeAction("c1", "Chapter 1", isContinue = false)), onResume = {})
            ResumeButton(slot = ResumeSlot.Loading, onResume = {})
        }
    }
