package moe.boundless.kmp.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.PanelRadii
import moe.boundless.core.model.design.StatusTones
import moe.boundless.core.model.design.SurfaceTokens
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.panel.BadgeCorner
import moe.boundless.kmp.ui.panel.CornerBadgeStack
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * The traffic light colors of the Flutter app (`StatusTones`), kept so a rating or a status reads the same on both. They are
 * meaning, not theme: a badge sits on a cover, which is any color, so they are opaque and do not follow dynamic color.
 */
internal object BadgeColors {
    val safe = Color(StatusTones.SAFE_GREEN)
    val caution = Color(StatusTones.CAUTION_ORANGE)
    val danger = Color(StatusTones.DANGER_RED)
    val completed = Color(StatusTones.COMPLETED_BLUE)

    /** A rating nobody declared. */
    val unknown = Color(StatusTones.UNKNOWN_RATING)

    /** Near black reads on all four tones (contrast 5.7 or better). */
    val onTone = Color(0xFF111111)
}

/** What a badge says and its color. */
@Immutable
internal class BadgeStyle(
    @StringRes val label: Int,
    val color: Color,
)

private val MatureStyle = BadgeStyle(R.string.common_rating_mature, BadgeColors.caution)
private val RestrictedStyle = BadgeStyle(R.string.common_rating_restricted, BadgeColors.danger)
private val OngoingStyle = BadgeStyle(R.string.common_status_ongoing, BadgeColors.safe)
private val CompletedStyle = BadgeStyle(R.string.common_status_completed, BadgeColors.completed)
private val HiatusStyle = BadgeStyle(R.string.common_status_hiatus, BadgeColors.caution)
private val CancelledStyle = BadgeStyle(R.string.common_status_cancelled, BadgeColors.danger)

/** The badge for this rating, or null when there is nothing to say: an unknown rating gets none, as in the Flutter app. */
internal fun ContentRating.badgeStyle(): BadgeStyle? =
    when (this) {
        ContentRating.Unknown -> null
        ContentRating.Mature -> MatureStyle
        ContentRating.Restricted -> RestrictedStyle
    }

/** The badge for this status, or null for an unknown one: most sources omit it, and a grey "Unknown" on every card is noise. */
internal fun MangaStatus.badgeStyle(): BadgeStyle? =
    when (this) {
        MangaStatus.Unknown -> null
        MangaStatus.Ongoing -> OngoingStyle
        MangaStatus.Completed -> CompletedStyle
        MangaStatus.Hiatus -> HiatusStyle
        MangaStatus.Cancelled -> CancelledStyle
    }

/** The string a source rating pill says. */
@StringRes
internal fun SourceContentRating.pillLabel(): Int =
    when (this) {
        SourceContentRating.Safe -> R.string.look_rating_safe
        SourceContentRating.Mature -> R.string.common_rating_mature
        SourceContentRating.Restricted -> R.string.common_rating_restricted
    }

/** The kinds of chip that sit on a cover. */
internal enum class ChipKind {
    /** A publication status. */
    Status,

    /** A title's content rating. */
    Rating,

    /** A count, such as new or unread chapters. */
    Count,
}

/** How a chip's border is drawn. */
internal enum class ChipBorder {
    /** None. */
    None,

    /** A 1 dp line in the chip's own tone. */
    Tone,

    /** A 1 dp line in the theme's hairline. */
    Hairline,

    /** A 1 dp line of white at 14 percent. */
    GlassRim,
}

/** Everything one chip draws, as plain numbers. */
@Immutable
internal class ChipSpec(
    /** The alpha of the black fill. */
    val fillAlpha: Float,
    /** The corner radius in dp; a capsule when 99. */
    val cornerDp: Float,
    /** The border. */
    val border: ChipBorder,
    /** The padding across, in dp. */
    val paddingX: Float,
    /** The padding down, in dp. */
    val paddingY: Float,
    /** The text size in sp. */
    val textSp: Float,
    /** The text weight. */
    val textWeight: Int,
    /** The letter spacing in sp. */
    val trackingSp: Float,
    /** Whether the text is the chip's tone; else white. */
    val toneText: Boolean,
    /** Whether a tone dot leads the text. */
    val dot: Boolean,
    /** Whether the text is set in capitals. */
    val capitals: Boolean,
)

/** The chip recipes of design 7.1 and the geometry of the pinned chip. Pure, so a test pins every number. */
internal object BadgeRecipes {
    /** The black fill of a Normal chip. */
    const val FLAT_FILL_ALPHA = 0.70f

    /** The black fill of a Liquid Glass chip. */
    const val GLASS_FILL_ALPHA = 0.58f

    /** The black fill of a Liquid Glass count chip. */
    const val GLASS_COUNT_FILL_ALPHA = 0.62f

    /** The alpha of the white rim of a Liquid Glass chip. */
    const val GLASS_RIM_ALPHA = 0.14f

    /** A Normal chip's corner, the pill radius. */
    const val FLAT_CORNER_DP = PanelRadii.PILL.toFloat()

    /** A Liquid Glass chip is a capsule. */
    const val CAPSULE_DP = 99f

    /** The border width. */
    const val BORDER_DP = 1f

    /** The dot of a Liquid Glass status chip. */
    const val DOT_DP = 5

    /** The gap between that dot and the text. */
    const val DOT_GAP_DP = 5

    /** The pinned chip's side. */
    const val PINNED_DP = 22

    /** The pin glyph in it. */
    const val PINNED_GLYPH_DP = 12

    /** The black fill of the pinned chip in Normal. */
    const val PINNED_FLAT_ALPHA = 0.55

    /** The accent tint laid over the black of a pinned chip in Liquid Glass, and that black. */
    const val PINNED_GLASS_TINT_ALPHA = 0.35
    const val PINNED_GLASS_BLACK_ALPHA = 0.45

    /** The rim of the pinned chip in Liquid Glass, white at this alpha on dark and light surfaces. */
    const val PINNED_RIM_ALPHA_DARK = 0.16
    const val PINNED_RIM_ALPHA_LIGHT = 0.40

    /** The pill of a source's rating: the tone at this alpha under the word. */
    const val PILL_PADDING_X_DP = 6
    const val PILL_PADDING_Y_DP = 2
    const val PILL_TEXT_SP = 10.5f

    /** The recipe of a chip of [kind] in the look in use. */
    fun chip(
        kind: ChipKind,
        liquidGlass: Boolean,
    ): ChipSpec =
        when {
            !liquidGlass && kind == ChipKind.Count -> {
                ChipSpec(FLAT_FILL_ALPHA, FLAT_CORNER_DP, ChipBorder.Hairline, 6f, 3f, 9f, 800, 0f, false, false, false)
            }

            !liquidGlass -> {
                ChipSpec(FLAT_FILL_ALPHA, FLAT_CORNER_DP, ChipBorder.Tone, 5f, 3f, 9f, 800, 0.1f, true, false, false)
            }

            kind == ChipKind.Count -> {
                ChipSpec(GLASS_COUNT_FILL_ALPHA, CAPSULE_DP, ChipBorder.None, 8f, 4f, 10f, 800, 0f, false, false, false)
            }

            kind == ChipKind.Rating -> {
                ChipSpec(GLASS_FILL_ALPHA, CAPSULE_DP, ChipBorder.GlassRim, 7f, 4f, 10f, 900, 0f, true, false, false)
            }

            else -> {
                ChipSpec(GLASS_FILL_ALPHA, CAPSULE_DP, ChipBorder.GlassRim, 7f, 4f, 9f, 800, 0.6f, false, true, true)
            }
        }

    /** The tone of a title's content rating. */
    fun ratingTone(rating: ContentRating): Int = StatusTones.contentRatingTone(rating)

    /** The tone of a publication status, or null for an unknown one. */
    fun statusTone(status: MangaStatus): Int? = StatusTones.statusTone(status)

    /** The tone of a source's rating. */
    fun sourceRatingTone(rating: SourceContentRating): Int = StatusTones.ratingTone(rating)

    /** The fill of the pinned chip: black under the accent tint in Liquid Glass, plain black in Normal. */
    fun pinnedFill(
        liquidGlass: Boolean,
        tint: Int,
    ): Int =
        if (liquidGlass) {
            Argb.blend(Argb.withAlpha(tint, PINNED_GLASS_TINT_ALPHA), Argb.withAlpha(Argb.BLACK, PINNED_GLASS_BLACK_ALPHA))
        } else {
            Argb.withAlpha(Argb.BLACK, PINNED_FLAT_ALPHA)
        }

    /** The rim of the pinned chip in Liquid Glass. */
    fun pinnedRim(dark: Boolean): Int = Argb.withAlpha(Argb.WHITE, if (dark) PINNED_RIM_ALPHA_DARK else PINNED_RIM_ALPHA_LIGHT)

    /** The ink on a count chip filled with the accent gradient: the accent's ink, or the better of white and near black. */
    fun accentInk(theme: PanelTheme): Int =
        AccentPalettes.accentFillInk(
            accent = theme.look.accent,
            glass = false,
            painted = true,
            over = theme.look.surface.background,
            highContrast = theme.highContrast,
        )

    /**
     * The word of a rating pill as ink over its own 14 percent fill on [surface]: the tone where it reads at 4.5, else pulled toward
     * the text ink. The border stays the tone itself.
     */
    fun pillInk(
        tone: Int,
        surface: SurfaceTokens,
    ): Int {
        val ground = Argb.blend(Argb.withAlpha(tone, StatusTones.PILL_FILL_ALPHA), surface.surfaceSolid)
        return Argb.liftToContrast(tone, surface.text, ground, Argb.TEXT_CONTRAST)
    }
}

/** A small chip saying a title is mature or restricted. Draws nothing for an unknown rating. */
@Composable
internal fun RatingBadge(
    rating: ContentRating,
    modifier: Modifier = Modifier,
) {
    val style = rating.badgeStyle() ?: return
    ToneChip(ChipKind.Rating, stringResource(style.label), style.color, modifier.tag(CommonTags.RATING_BADGE))
}

/** A small chip with a title's publication status. Draws nothing for an unknown status. */
@Composable
internal fun StatusBadge(
    status: MangaStatus,
    modifier: Modifier = Modifier,
) {
    val style = status.badgeStyle() ?: return
    StatusChip(label = stringResource(style.label), tone = style.color, modifier = modifier.tag(CommonTags.STATUS_BADGE))
}

/**
 * A status on a cover: a dark pill with a 1 dp border and the word in the [tone] in Normal, a black capsule with a lit rim, a tone
 * dot and the word in capitals in Liquid Glass. The word is always there; the tone is extra.
 */
@Composable
internal fun StatusChip(
    label: String,
    tone: Color,
    modifier: Modifier = Modifier,
) = ToneChip(ChipKind.Status, label, tone, modifier)

/**
 * A count on a cover, such as "+3 New" or "12 Unread". With [accent] it is filled with the accent gradient, as the new chapters
 * count is; else it is a dark chip. [description] is what a screen reader says in place of the short text.
 */
@Composable
internal fun CountChip(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    description: String? = null,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val spec = remember(glass) { BadgeRecipes.chip(ChipKind.Count, glass) }
    val shape = remember(spec) { RoundedCornerShape(spec.cornerDp.dp) }
    val ink = remember(theme, accent) { if (accent) Color(BadgeRecipes.accentInk(theme)) else Color.White }
    val text = remember(theme, spec, ink) { chipTextStyle(theme, spec, ink) }
    Text(
        text = label,
        style = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
                .then(
                    if (accent) {
                        Modifier.background(theme.accent.brush, shape)
                    } else {
                        Modifier.background(Color.Black.copy(alpha = spec.fillAlpha), shape)
                    },
                ).then(chipBorder(spec, theme, Color.Unspecified, shape))
                .padding(horizontal = spec.paddingX.dp, vertical = spec.paddingY.dp),
    )
}

/** The chapters of a title that are saved on the device: a download glyph and the count, in the dark chip of the count. */
@Composable
internal fun DownloadedChip(
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val spec = remember(glass) { BadgeRecipes.chip(ChipKind.Count, glass) }
    val shape = remember(spec) { RoundedCornerShape(spec.cornerDp.dp) }
    val text = remember(theme, spec) { chipTextStyle(theme, spec, Color.White) }
    Row(
        modifier =
            modifier
                .then(
                    if (description !=
                        null
                    ) {
                        Modifier.semantics(mergeDescendants = true) { contentDescription = description }
                    } else {
                        Modifier
                    },
                ).background(Color.Black.copy(alpha = spec.fillAlpha), shape)
                .then(chipBorder(spec, theme, Color.Unspecified, shape))
                .padding(horizontal = spec.paddingX.dp, vertical = spec.paddingY.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DOWNLOADED_GLYPH_GAP_DP.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = null,
            modifier = Modifier.size((spec.textSp + DOWNLOADED_GLYPH_EXTRA_SP).dp),
            tint = Color.White,
        )
        Text(text = label, style = text, maxLines = 1)
    }
}

/** The score from a tracker: a star and the number, in the dark chip of the count. */
@Composable
internal fun ScoreChip(
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val spec = remember(glass) { BadgeRecipes.chip(ChipKind.Count, glass) }
    val shape = remember(spec) { RoundedCornerShape(spec.cornerDp.dp) }
    val text = remember(theme, spec) { chipTextStyle(theme, spec, Color.White) }
    Row(
        modifier =
            modifier
                .then(
                    if (description !=
                        null
                    ) {
                        Modifier.semantics(mergeDescendants = true) { contentDescription = description }
                    } else {
                        Modifier
                    },
                ).background(Color.Black.copy(alpha = spec.fillAlpha), shape)
                .then(chipBorder(spec, theme, Color.Unspecified, shape))
                .padding(horizontal = spec.paddingX.dp, vertical = spec.paddingY.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DOWNLOADED_GLYPH_GAP_DP.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = null,
            modifier = Modifier.size((spec.textSp + DOWNLOADED_GLYPH_EXTRA_SP).dp),
            tint = Color.White,
        )
        Text(text = label, style = text, maxLines = 1)
    }
}

/** The name of the source a title comes from, in the dark chip of the count and no wider than [SOURCE_CHIP_MAX_DP]. */
@Composable
internal fun SourceChip(
    label: String,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val spec = remember(glass) { BadgeRecipes.chip(ChipKind.Count, glass) }
    val shape = remember(spec) { RoundedCornerShape(spec.cornerDp.dp) }
    val text = remember(theme, spec) { chipTextStyle(theme, spec, Color.White) }
    Text(
        text = label,
        style = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .widthIn(max = SOURCE_CHIP_MAX_DP.dp)
                .background(Color.Black.copy(alpha = spec.fillAlpha), shape)
                .then(chipBorder(spec, theme, Color.Unspecified, shape))
                .padding(horizontal = spec.paddingX.dp, vertical = spec.paddingY.dp),
    )
}

/** The mark on a Browse or Search cover of a title that is already saved: a bookmarked stack in the accent, in the dark chip. */
@Composable
internal fun InLibraryChip(
    modifier: Modifier = Modifier,
    description: String = stringResource(R.string.look_badge_in_library),
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val spec = remember(glass) { BadgeRecipes.chip(ChipKind.Count, glass) }
    val shape = remember(spec) { RoundedCornerShape(spec.cornerDp.dp) }
    Box(
        modifier =
            modifier
                .background(Color.Black.copy(alpha = spec.fillAlpha), shape)
                .then(chipBorder(spec, theme, Color.Unspecified, shape))
                .padding(horizontal = spec.paddingX.dp, vertical = spec.paddingY.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.CollectionsBookmark,
            contentDescription = description,
            modifier = Modifier.size((spec.textSp + IN_LIBRARY_GLYPH_EXTRA_SP).dp),
            tint = remember(theme) { Color(theme.look.accent.tint) },
        )
    }
}

private const val SOURCE_CHIP_MAX_DP = 84
private const val IN_LIBRARY_GLYPH_EXTRA_SP = 3
private const val DOWNLOADED_GLYPH_GAP_DP = 2
private const val DOWNLOADED_GLYPH_EXTRA_SP = 1

/** The round pin marker a pinned title carries on its cover: 22 dp, black in Normal and tinted with the accent in Liquid Glass. */
@Composable
internal fun PinnedChip(
    modifier: Modifier = Modifier,
    description: String = stringResource(R.string.look_badge_pinned),
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val fill = remember(theme) { Color(BadgeRecipes.pinnedFill(glass, theme.look.accent.tint)) }
    val rim = remember(theme) { Color(BadgeRecipes.pinnedRim(theme.isDark)) }
    Box(
        modifier =
            modifier
                .size(BadgeRecipes.PINNED_DP.dp)
                .background(fill, CircleShape)
                .then(if (glass) Modifier.border(BadgeRecipes.BORDER_DP.dp, rim, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.PushPin,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(BadgeRecipes.PINNED_GLYPH_DP.dp),
        )
    }
}

/**
 * The outlined word beside a source's name that tells its content rating: the tone at 14 percent as the fill, a 1 dp border in the
 * tone and the word in 10.5 sp bold. The corner follows the look: the pill radius, or a capsule in Liquid Glass.
 */
@Composable
internal fun RatingPill(
    rating: SourceContentRating,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val tone = remember(rating) { Color(BadgeRecipes.sourceRatingTone(rating)) }
    val ink = remember(theme, rating) { Color(BadgeRecipes.pillInk(tone.toArgb(), theme.look.surface)) }
    val style =
        remember(theme, ink) {
            theme.typography
                .style(TextRole.Badge)
                .copy(
                    color = ink,
                    fontSize = BadgeRecipes.PILL_TEXT_SP.sp,
                    lineHeight = BadgeRecipes.PILL_TEXT_SP.sp,
                    fontWeight = FontWeight.Bold,
                )
        }
    Text(
        text = stringResource(rating.pillLabel()),
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .background(tone.copy(alpha = StatusTones.PILL_FILL_ALPHA.toFloat()), theme.shapes.pill)
                .border(BadgeRecipes.BORDER_DP.dp, tone, theme.shapes.pill)
                .padding(horizontal = BadgeRecipes.PILL_PADDING_X_DP.dp, vertical = BadgeRecipes.PILL_PADDING_Y_DP.dp),
    )
}

@Composable
private fun ToneChip(
    kind: ChipKind,
    label: String,
    tone: Color,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val spec = remember(kind, glass) { BadgeRecipes.chip(kind, glass) }
    val shape = remember(spec) { RoundedCornerShape(spec.cornerDp.dp) }
    val ink = if (spec.toneText) tone else Color.White
    val text = remember(theme, spec, ink) { chipTextStyle(theme, spec, ink) }
    val shown = remember(label, spec.capitals) { if (spec.capitals) label.uppercase() else label }
    Row(
        modifier =
            modifier
                .background(Color.Black.copy(alpha = spec.fillAlpha), shape)
                .then(chipBorder(spec, theme, tone, shape))
                .padding(horizontal = spec.paddingX.dp, vertical = spec.paddingY.dp)
                .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (spec.dot) {
            Box(Modifier.size(BadgeRecipes.DOT_DP.dp).background(tone, CircleShape))
            Spacer(Modifier.width(BadgeRecipes.DOT_GAP_DP.dp))
        }
        Text(text = shown, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun chipTextStyle(
    theme: PanelTheme,
    spec: ChipSpec,
    ink: Color,
) = theme.typography
    .style(TextRole.Badge)
    .copy(
        color = ink,
        fontSize = spec.textSp.sp,
        lineHeight = spec.textSp.sp,
        fontWeight = FontWeight(spec.textWeight),
        letterSpacing = spec.trackingSp.sp,
    )

private fun chipBorder(
    spec: ChipSpec,
    theme: PanelTheme,
    tone: Color,
    shape: RoundedCornerShape,
): Modifier =
    when (spec.border) {
        ChipBorder.None -> Modifier
        ChipBorder.Tone -> Modifier.border(BadgeRecipes.BORDER_DP.dp, tone, shape)
        ChipBorder.Hairline -> Modifier.border(BadgeRecipes.BORDER_DP.dp, theme.border, shape)
        ChipBorder.GlassRim -> Modifier.border(BadgeRecipes.BORDER_DP.dp, Color.White.copy(alpha = BadgeRecipes.GLASS_RIM_ALPHA), shape)
    }

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun BadgesPreview() =
    PreviewLooks {
        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .size(width = 160.dp, height = 200.dp)
                    .background(Brush.linearGradient(listOf(Color(0xFF3D6FE0), Color(0xFF17AACB)))),
            ) {
                CornerBadgeStack(modifier = Modifier.size(width = 160.dp, height = 200.dp)) {
                    RatingBadge(ContentRating.Mature)
                    PinnedChip()
                    StatusBadge(MangaStatus.Ongoing, Modifier.corner(BadgeCorner.BottomStart))
                    CountChip("+3 New", Modifier.corner(BadgeCorner.TopEnd), accent = true)
                    CountChip("12 Unread", Modifier.corner(BadgeCorner.TopEnd))
                }
            }
            StatusBadge(MangaStatus.Completed)
            StatusBadge(MangaStatus.Hiatus)
            StatusBadge(MangaStatus.Cancelled)
            RatingBadge(ContentRating.Restricted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RatingPill(SourceContentRating.Safe)
                RatingPill(SourceContentRating.Mature)
                RatingPill(SourceContentRating.Restricted)
            }
        }
    }
