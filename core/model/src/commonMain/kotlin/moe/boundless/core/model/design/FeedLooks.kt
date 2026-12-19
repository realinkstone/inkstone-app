package moe.boundless.core.model.design

import kotlin.math.abs

/**
 * The lead module of a feed on Browse, the Spotlight, in the numbers of the Flutter v4 card the owner approved
 * (`featured_feed_v4.dart`): the whole cover beside its words on a soft field of the cover's own colour, so a book is never cropped
 * and the words never sit on the art. Shared, so the iPhone and Android cards stay one design.
 */
public object SpotlightLook {
    /** The height of a card on a phone and in a wide window. */
    public const val HEIGHT: Double = 250.0
    public const val HEIGHT_WIDE: Double = 290.0

    /** The share of a phone's width a page takes; the next card shows in the rest. */
    public const val PAGE_FRACTION: Double = 0.88

    /** The width of a card in a wide window. */
    public const val WIDE_CARD: Double = 480.0

    /** The space between two cards. */
    public const val PAGE_GAP: Double = 12.0

    /** A card a page away from the current one is this much smaller and this much fainter. */
    public const val AWAY_SCALE: Double = 0.06
    public const val AWAY_FADE: Double = 0.35

    public const val RADIUS: Double = 28.0

    /** The card's shadow: black at this alpha, this blur and this drop. */
    public const val SHADOW_ALPHA: Double = 0.40
    public const val SHADOW_BLUR: Double = 24.0
    public const val SHADOW_Y: Double = 12.0

    /** The hairline around the card: white at this alpha. */
    public const val RIM_ALPHA: Double = 0.14

    /** A cover the content settings blur leaves the field the accent at this alpha over the dark surface. */
    public const val GATED_TINT_ALPHA: Double = 0.22

    /** The shade across the field, start to end: black at the first alpha, then the accent at [SHADE_TINT_ALPHA] over black at the second. */
    public const val SHADE_START_ALPHA: Double = 0.18
    public const val SHADE_END_ALPHA: Double = 0.62
    public const val SHADE_TINT_ALPHA: Double = 0.14

    /** The padding inside the card, and the gap between the poster and the words. */
    public const val INSET: Double = 16.0
    public const val POSTER_GAP: Double = 16.0

    /** The poster: 2 to 3 and rounded 16, over a shadow of black at this alpha, this blur and this drop. */
    public const val POSTER_ASPECT: Double = 2.0 / 3.0
    public const val POSTER_RADIUS: Double = 16.0
    public const val POSTER_SHADOW_ALPHA: Double = 0.50
    public const val POSTER_SHADOW_BLUR: Double = 18.0
    public const val POSTER_SHADOW_Y: Double = 8.0

    /** "NO. 1": 12, heaviest, tracked 1.4, in the accent lifted to read at [RANK_CONTRAST] on the card. */
    public const val RANK_SIZE: Double = 12.0
    public const val RANK_TRACKING: Double = 1.4
    public const val RANK_CONTRAST: Double = 4.5

    /** The feed's name after it: 10.5, bold, tracked 1.2, white at this alpha, 8 along. */
    public const val FEED_SIZE: Double = 10.5
    public const val FEED_TRACKING: Double = 1.2
    public const val FEED_ALPHA: Double = 0.6
    public const val FEED_GAP: Double = 8.0

    /** The title: 19, heaviest, on a 1.15 line, tracked -0.4, three lines at most. */
    public const val TITLE_SIZE: Double = 19.0
    public const val TITLE_LINE: Double = 1.15
    public const val TITLE_TRACKING: Double = -0.4
    public const val TITLE_LINES: Int = 3

    /** The soft shadow under the white words: black at this alpha and this blur. */
    public const val TEXT_SHADOW_ALPHA: Double = 0.55
    public const val TEXT_SHADOW_BLUR: Double = 12.0

    /** The status and chapter line: a 6 dot in the status tone, then 10.5, bold, tracked 0.8, white at this alpha. */
    public const val META_SIZE: Double = 10.5
    public const val META_TRACKING: Double = 0.8
    public const val META_ALPHA: Double = 0.72
    public const val STATUS_DOT: Double = 6.0
    public const val STATUS_DOT_GAP: Double = 6.0

    /** The facts wrap whole: this far apart on a line, and this far between lines. */
    public const val FACT_GAP: Double = 10.0
    public const val FACT_LINE_GAP: Double = 4.0

    /** The gap between the title and the lines above and below it. */
    public const val LINE_GAP: Double = 8.0

    /** The source's own score on the card: a star and the number, 11.5, bold. */
    public const val SCORE_SIZE: Double = 11.5

    /** The genre chips, at most [GENRES_SHOWN]: 10.5, bold, white at [GENRE_ALPHA] on white at [GENRE_FILL_ALPHA], 8 across and 3 down, 6 apart. */
    public const val GENRES_SHOWN: Int = 3
    public const val GENRE_SIZE: Double = 10.5
    public const val GENRE_ALPHA: Double = 0.88
    public const val GENRE_FILL_ALPHA: Double = 0.14
    public const val GENRE_PAD_X: Double = 8.0
    public const val GENRE_PAD_Y: Double = 3.0
    public const val GENRE_GAP: Double = 6.0

    /** The start of the synopsis: 12.5 on a 1.32 line, three lines at most, white at this alpha. It gives way when the card is short. */
    public const val BLURB_SIZE: Double = 12.5
    public const val BLURB_LINE: Double = 1.32
    public const val BLURB_LINES: Int = 3
    public const val BLURB_ALPHA: Double = 0.74

    /** The darkest the card's field is likely to be, for the contrast of the accent words. */
    public const val CARD_INK: Int = 0xFF1A1A1F.toInt()

    /** The page dots: a 20 tall glass capsule of 6 dots 6 apart; the current one stretches 8 wider and takes the accent. */
    public const val DOTS_HEIGHT: Double = 20.0
    public const val DOTS_PAD: Double = 8.0
    public const val DOT_SIZE: Double = 6.0
    public const val DOT_GAP: Double = 6.0
    public const val DOT_STRETCH: Double = 8.0
    public const val DOT_IDLE_ALPHA: Double = 0.35
    public const val DOT_CONTRAST: Double = 3.0

    /** The gap between the cards and the dots. */
    public const val DOTS_GAP: Double = 12.0

    /** The height of a card in a window that is [wide] or not. */
    public fun height(wide: Boolean): Double = if (wide) HEIGHT_WIDE else HEIGHT

    /** The width of a card on a phone [screenWidth] wide whose first card starts [gutter] in. */
    public fun cardWidth(
        screenWidth: Double,
        gutter: Double,
    ): Double = (screenWidth * PAGE_FRACTION - gutter - PAGE_GAP / 2).coerceAtLeast(0.0)

    /** The scale of a card [pages] away from the current one (fractional while it slides). */
    public fun scale(pages: Double): Double = 1.0 - abs(pages).coerceAtMost(1.0) * AWAY_SCALE

    /** The opacity of a card [pages] away from the current one. */
    public fun alpha(pages: Double): Double = 1.0 - abs(pages).coerceAtMost(1.0) * AWAY_FADE

    /** How far a dot [pages] from the current page is stretched, 0 to 1. */
    public fun dotStretch(pages: Double): Double = 1.0 - abs(pages).coerceAtMost(1.0)
}

/** The ranked row under the Spotlight: posters with a huge rank in the accent behind their left edge (the Flutter v4 `_RankedRow`). */
public object RankedRowLook {
    public const val POSTER_WIDTH: Double = 104.0
    public const val POSTER_HEIGHT: Double = 156.0
    public const val POSTER_RADIUS: Double = 14.0

    /** The poster's shadow: black at this alpha, this blur and this drop. */
    public const val POSTER_SHADOW_ALPHA: Double = 0.45
    public const val POSTER_SHADOW_BLUR: Double = 12.0
    public const val POSTER_SHADOW_Y: Double = 6.0

    /** The space between two items, and between a poster and its title. */
    public const val GAP: Double = 6.0
    public const val TITLE_GAP: Double = 8.0

    /** The title under a poster: 12, bold, on a 1.2 line, two lines at most. */
    public const val TITLE_SIZE: Double = 12.0
    public const val TITLE_LINE: Double = 1.2
    public const val TITLE_LINES: Int = 2

    /** The numeral: 104, heaviest, tracked -8, on a 1.0 line, its foot [NUMERAL_DROP] below the poster's. */
    public const val NUMERAL_SIZE: Double = 104.0
    public const val NUMERAL_TRACKING: Double = -8.0
    public const val NUMERAL_DROP: Double = 14.0

    /** The room the numeral takes beside the poster for one digit and for two; the poster overlaps it by [NUMERAL_OVERLAP]. */
    public const val NUMERAL_ONE_DIGIT: Double = 44.0
    public const val NUMERAL_TWO_DIGITS: Double = 70.0
    public const val NUMERAL_OVERLAP: Double = 14.0

    /** The numeral's fill: the accent's last stop at the top to its first at this alpha at the foot, each lifted to [NUMERAL_CONTRAST] on the page. */
    public const val NUMERAL_FOOT_ALPHA: Double = 0.35
    public const val NUMERAL_CONTRAST: Double = 3.0

    /** The room the numeral of [rank] takes. */
    public fun numeralWidth(rank: Int): Double = if (rank >= 10) NUMERAL_TWO_DIGITS else NUMERAL_ONE_DIGIT

    /** The width of the item of [rank]: its numeral and its poster, overlapping. */
    public fun itemWidth(rank: Int): Double = numeralWidth(rank) + POSTER_WIDTH - NUMERAL_OVERLAP

    /** The height of the row: a poster and two lines of title under it. */
    public const val ROW_HEIGHT: Double = POSTER_HEIGHT + 38.0
}
