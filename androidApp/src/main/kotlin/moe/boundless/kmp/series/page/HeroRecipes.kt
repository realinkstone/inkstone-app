package moe.boundless.kmp.series.page

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.design.Argb
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.kmp.ui.panel.FadingEdges
import kotlin.math.min

/** The numbers of the series hero (`installed_source_series_screen.dart`, design 7.3). Pure, so a test pins them. */
internal object HeroRecipes {
    /** The poster: 110 wide in Normal, 120 in Liquid Glass. */
    const val COVER_WIDTH_DP = 110
    const val COVER_GLASS_WIDTH_DP = 120

    /** The gap between the poster and the text beside it. */
    const val COVER_GAP_DP = 14
    const val COVER_GLASS_GAP_DP = 16

    /** The soft shadow under the one large poster: black at 45 percent, 28 blur, 10 down. */
    const val COVER_SHADOW_ALPHA = 0.45
    const val COVER_SHADOW_BLUR = 28.0
    const val COVER_SHADOW_DY = 10.0

    /** The title: 18 in Normal; 24 in Liquid Glass, heavier, tracked -0.6 and set on a 1.1 line. */
    const val TITLE_SP = 18f
    const val TITLE_GLASS_SP = 24f
    const val TITLE_GLASS_WEIGHT = 800
    const val TITLE_GLASS_TRACKING_SP = -0.6f
    const val TITLE_GLASS_LINE = 1.1f
    const val TITLE_MAX_LINES = 4

    /** The soft black shadow behind white text on the backdrop: black at 60 percent, blur 16. */
    const val TEXT_SHADOW_ALPHA = 0.6
    const val TEXT_SHADOW_BLUR = 16f

    /** The byline over the backdrop: 12.5, white at 72 percent. In Normal the lines are 12 in the muted ink. */
    const val BYLINE_GLASS_SP = 12.5f
    const val BYLINE_SP = 12f
    const val BYLINE_ALPHA = 0.72

    /** The capitals facts line: 11.5, bold, tracked 1.1, white at 86 percent. */
    const val FACTS_SP = 11.5f
    const val FACTS_WEIGHT = 700
    const val FACTS_TRACKING_SP = 1.1f
    const val FACTS_ALPHA = 0.86

    /** The dot between two facts: 3 dp, white at half, with 9 either side and 6 between lines when they wrap. */
    const val FACTS_DOT_DP = 3
    const val FACTS_DOT_ALPHA = 0.5
    const val FACTS_GAP_DP = 9
    const val FACTS_LINE_GAP_DP = 6

    /** The star before a score: 15 in the capitals line, 13 in the Normal line. */
    const val STAR_GLASS_DP = 15
    const val STAR_DP = 13

    /** The page gutter's top and bottom around the hero, in dp. */
    const val TOP_PADDING_DP = 14
    const val BOTTOM_PADDING_DP = 16

    /** The width of the poster for the look in use. */
    fun coverWidthDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GLASS_WIDTH_DP else COVER_WIDTH_DP

    /** The gap beside the poster for the look in use. */
    fun coverGapDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GLASS_GAP_DP else COVER_GAP_DP

    /** The title size for the look in use. */
    fun titleSp(liquidGlass: Boolean): Float = if (liquidGlass) TITLE_GLASS_SP else TITLE_SP

    /** The size of the byline for the look in use. */
    fun bylineSp(liquidGlass: Boolean): Float = if (liquidGlass) BYLINE_GLASS_SP else BYLINE_SP

    /** The shadow color of the poster. */
    fun coverShadow(): Int = Argb.withAlpha(Argb.BLACK, COVER_SHADOW_ALPHA)

    /** Whether the capitals facts line replaces the plain status line: Liquid Glass sets facts over the backdrop. */
    fun usesCapsFacts(liquidGlass: Boolean): Boolean = liquidGlass
}

/**
 * The ink of the hero. Over the backdrop of Liquid Glass the text is white whatever the appearance, because that backdrop stays
 * dark under its scrim; everywhere else (Normal, a hidden cover, no cover) it is the theme's own ink, or Light would lose it.
 */
internal object HeroInk {
    /** Whether the hero text sits on the dark backdrop. */
    fun onArt(
        liquidGlass: Boolean,
        backdropShown: Boolean,
    ): Boolean = liquidGlass && backdropShown

    /** The title ink. */
    fun title(
        onArt: Boolean,
        themeText: Int,
    ): Int = if (onArt) Argb.WHITE else themeText

    /** The byline ink. */
    fun byline(
        onArt: Boolean,
        themeMuted: Int,
    ): Int = if (onArt) Argb.withAlpha(Argb.WHITE, HeroRecipes.BYLINE_ALPHA) else themeMuted

    /** The ink of the facts line. */
    fun facts(
        onArt: Boolean,
        themeMuted: Int,
    ): Int = if (onArt) Argb.withAlpha(Argb.WHITE, HeroRecipes.FACTS_ALPHA) else themeMuted
}

/** A fact of the capitals line. */
internal enum class FactKind {
    /** The publication status. */
    Status,

    /** The source's score. */
    Score,

    /** The number of chapters, as "N CH". */
    Chapters,
}

/** What the capitals line says. Only real data becomes a fact; whatever the source did not send is left out. */
@Immutable
internal data class HeroFacts(
    val status: MangaStatus,
    val score: Double?,
    val chapters: Int,
) {
    /** The facts that exist, in the order they show: status, score, chapter count. */
    fun kinds(): List<FactKind> =
        buildList {
            if (status != MangaStatus.Unknown) add(FactKind.Status)
            if (score != null) add(FactKind.Score)
            if (chapters > 0) add(FactKind.Chapters)
        }
}

private const val BYLINE_SEPARATOR = "  ·  "

/** The author and the publisher on one line, the parts that are there joined with a middle dot. Empty for none. */
internal fun bylineOf(
    author: String?,
    publisher: String?,
): String =
    listOfNotNull(author, publisher)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(BYLINE_SEPARATOR)

/** The tags under the hero: the first few, and an expand control for the rest. */
internal object TagRecipes {
    /** The tags shown before the "+N more" pill. */
    const val COLLAPSED_COUNT = 5

    /** The size of a tag, its border and its gap, in sp and dp. */
    const val TAG_SP = 11.5f
    const val BORDER_DP = 1
    const val GAP_DP = 6

    /** The padding of a tag: 8 by 4 in Normal, 11 by 5 in Liquid Glass. */
    fun paddingDp(liquidGlass: Boolean): Pair<Int, Int> = if (liquidGlass) 11 to 5 else 8 to 4

    /** The fill of a Liquid Glass tag and its line, as alphas of the glass ink. */
    const val GLASS_FILL_ALPHA = 0.08
    const val GLASS_LINE_ALPHA = 0.16

    /** The tags shown for a list of [total] when it is [expanded]. */
    fun shownCount(
        total: Int,
        expanded: Boolean,
    ): Int = if (expanded || total <= COLLAPSED_COUNT) total else COLLAPSED_COUNT

    /** Whether there is a control: only when some tags are hidden while collapsed. */
    fun canCollapse(total: Int): Boolean = total > COLLAPSED_COUNT

    /** How many tags the "+N more" pill counts. */
    fun hiddenCount(total: Int): Int = (total - COLLAPSED_COUNT).coerceAtLeast(0)
}

/** The numbers of the round buttons over the backdrop (`_ScrimIconButton`). */
internal object NavRecipes {
    /** The round button, its glyph, and the scrim behind the glyph in Normal. */
    const val BUTTON_DP = 44
    const val GLYPH_DP = 19
    const val SCRIM_ALPHA = 0.32

    /** The contrast the glyph must have against the black scrim. */
    const val GLYPH_CONTRAST = 7.0

    /** The room between two buttons and at the ends of the row, in dp, and the touch target of one button. */
    const val TARGET_DP = 48
    const val EDGE_DP = 8

    /** The accent's tint pulled toward white until it reads at 7:1 on black, whatever color the cover gave the accent. */
    fun glyphInk(tint: Int): Int = Argb.liftToContrast(tint, Argb.WHITE, Argb.BLACK, GLYPH_CONTRAST)

    /** The width of a row of [count] buttons, each in its touch target, with the edges. */
    fun rowWidthDp(count: Int): Int = count * TARGET_DP + 2 * EDGE_DP

    /** The scrim of the button in Normal. */
    fun scrim(): Int = Argb.withAlpha(Argb.BLACK, SCRIM_ALPHA)
}

/** What the backdrop paints over the cover, as plain colors. */
@Immutable
internal data class BackdropSpec(
    /** Laid over the whole picture. */
    val scrim: Int,
    /** The darkening that grows toward the bottom, or 0 for none. */
    val darkBottom: Int,
    /** Where that darkening starts, as a fraction of the height. */
    val darkFrom: Float,
    /** Where the picture starts to fade into the page, as a fraction of the height. */
    val fadeFrom: Float,
    /** The page color at the very top of the picture, eased out below the bar, so the status bar and the bar's buttons read over any cover. */
    val topScrim: Int,
)

/** The backdrop behind the hero: the cover scaled to the width, blurred, fading into the page. */
internal object BackdropRecipes {
    /** The backdrop is this tall below the top inset. */
    const val HEIGHT_DP = 340

    /** The cover is decoded at a quarter of the width and drawn stretched with a smooth filter, which stands in for a blur. */
    const val DECODE_DIVISOR = 4

    /** The page color over the picture in Normal. */
    const val FLAT_SCRIM_ALPHA = 0.55

    /** How much of a cover accent tints the Normal scrim. */
    const val ACCENT_MIX = 0.22

    /** Liquid Glass keeps its backdrop dark: black at 24 percent and the accent at 12, then black at 35 from the 40 percent line. */
    const val GLASS_BLACK_ALPHA = 0.24
    const val GLASS_ACCENT_ALPHA = 0.12
    const val GLASS_DARK_BOTTOM_ALPHA = 0.35
    const val GLASS_DARK_FROM = 0.4f

    /** The picture is whole down to this line and fades to nothing at the bottom. */
    const val FADE_FROM = 0.4f

    /** The page color over the top of the picture at its strongest, and how far below the bar it takes to ease out. */
    const val TOP_SCRIM_ALPHA = 0.7
    const val TOP_SCRIM_BELOW_BAR_DP = 48

    /** How much of the top scrim shows at [at] (0 to 1 down its height) when it holds full strength down to [hold]. */
    fun topScrimShare(
        at: Float,
        hold: Float,
    ): Float = 1f - FadingEdges.ease(if (hold >= 1f) 0f else ((at - hold) / (1f - hold)))

    /** The spec for a page: [glass] look, its [background], the accent [tint], and whether the accent is the cover's own. */
    fun spec(
        glass: Boolean,
        background: Int,
        tint: Int,
        coverAccent: Boolean,
    ): BackdropSpec =
        if (glass) {
            BackdropSpec(
                scrim = Argb.blend(Argb.withAlpha(tint, GLASS_ACCENT_ALPHA), Argb.withAlpha(Argb.BLACK, GLASS_BLACK_ALPHA)),
                darkBottom = Argb.withAlpha(Argb.BLACK, GLASS_DARK_BOTTOM_ALPHA),
                darkFrom = GLASS_DARK_FROM,
                fadeFrom = FADE_FROM,
                topScrim = Argb.withAlpha(background, TOP_SCRIM_ALPHA),
            )
        } else {
            val base = if (coverAccent) Argb.lerp(background, tint, ACCENT_MIX) else background
            BackdropSpec(
                scrim = Argb.withAlpha(base, FLAT_SCRIM_ALPHA),
                darkBottom = 0,
                darkFrom = 1f,
                fadeFrom = FADE_FROM,
                topScrim = Argb.withAlpha(background, TOP_SCRIM_ALPHA),
            )
        }

    /** The pixels the cover is decoded at for a backdrop [widthPx] wide. */
    fun decodePx(widthPx: Int): Int = (widthPx / DECODE_DIVISOR).coerceAtLeast(1)

    /** How far the backdrop has moved up for a list whose first visible item is [firstIndex] cut off by [firstOffset] pixels. */
    fun scrolledPx(
        firstIndex: Int,
        firstOffset: Int,
        heightPx: Float,
    ): Float = if (firstIndex == 0) min(firstOffset.toFloat(), heightPx) else heightPx

    /** Whether a cover is drawn as the backdrop: not when the content rules hide it, and not when there is none. */
    fun shown(
        hasCover: Boolean,
        coverHidden: Boolean,
    ): Boolean = hasCover && !coverHidden
}

/** The bar over the hero turns into the page color as the list scrolls under it. */
internal object NavBarRecipes {
    /** The scroll, in dp, over which the bar goes from clear to solid. */
    const val SOLID_RANGE_DP = 64

    /** How solid the bar is, 0 (clear) to 1, for a list cut off by [firstOffset] pixels at item [firstIndex]. */
    fun solid(
        firstIndex: Int,
        firstOffset: Int,
        rangePx: Float,
    ): Float =
        when {
            firstIndex > 0 -> 1f
            rangePx <= 0f -> 1f
            else -> (firstOffset / rangePx).coerceIn(0f, 1f)
        }
}

/** The facts the capitals line can state for [header] with [total] chapters listed. */
internal fun heroFacts(
    header: SeriesHeader,
    total: Int,
): HeroFacts = HeroFacts(status = header.status, score = header.communityRating, chapters = total)
