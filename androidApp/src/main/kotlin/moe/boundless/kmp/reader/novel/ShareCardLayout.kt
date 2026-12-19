package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate

/** A rectangle in card units (dp at the card's own 360 wide size). */
internal data class CardBox(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
) {
    /** The right edge. */
    val right: Double get() = left + width

    /** The bottom edge. */
    val bottom: Double get() = top + height
}

/** Where each part of a card sits. Parts a template does not have are null. */
internal data class CardPlan(
    val width: Double,
    val height: Double,
    /** The short accent bar over the quote (Plain). */
    val accentBar: CardBox?,
    /** The rule with a diamond over the quote (Folio). */
    val topRule: CardBox?,
    /** The accent bar beside the quote (Margin). */
    val marginBar: CardBox?,
    val quote: CardBox,
    /** The hairline under the quote (Plain and Margin). */
    val divider: CardBox?,
    /** The rule with a diamond under the quote (Folio). */
    val bottomRule: CardBox?,
    /** The title and chapter line, or null when there is none. */
    val label: CardBox?,
    val footer: CardBox,
    /** Folio centres everything. */
    val centered: Boolean,
)

/**
 * The geometry of the share card (ported from `NovelExcerptCard`). The card is 360 wide with its own paddings and colours, so the
 * image never depends on the app's theme. Heights of text come from the platform's measuring and go in; where everything sits comes
 * out. Pure.
 */
internal object ShareCardLayout {
    private const val PAD_LEFT = 30.0
    private const val PAD_TOP = 34.0
    private const val PAD_RIGHT = 30.0
    private const val PAD_BOTTOM = 26.0
    private const val ACCENT_BAR_WIDTH = 38.0
    private const val ACCENT_BAR_HEIGHT = 4.0
    private const val ACCENT_BAR_GAP = 22.0
    private const val RULE_WIDTH = 120.0
    private const val RULE_HEIGHT = 14.0
    private const val RULE_GAP = 22.0
    private const val MARGIN_BAR_WIDTH = 4.0
    private const val MARGIN_BAR_GAP = 16.0
    private const val BODY_GAP = 26.0
    private const val BODY_GAP_CENTERED = 22.0
    private const val DIVIDER_HEIGHT = 1.0
    private const val FOOTER_GAP = 14.0
    private const val NAME_GAP = 4.0

    /** The size of the footer's words. */
    const val FOOTER_SIZE: Double = 12.5

    /** The line height of the footer's words, times their size. */
    const val FOOTER_LINE_HEIGHT: Double = 1.35

    /** The gap between the name and the brand when the footer is centred. */
    const val CENTERED_BRAND_GAP: Double = 10.0

    /** The most lines the title and chapter take. */
    const val LABEL_MAX_LINES: Int = 2

    /** The height of a footer row and of one line of the label. */
    val footerHeight: Double get() = FOOTER_SIZE * FOOTER_LINE_HEIGHT

    /** The width the content gets between the paddings. */
    val contentWidth: Double get() = ExcerptCard.WIDTH - PAD_LEFT - PAD_RIGHT

    /** The width the quote is set in: Margin gives some to its bar. */
    fun quoteWidth(template: ExcerptTemplate): Double =
        if (template ==
            ExcerptTemplate.Margin
        ) {
            contentWidth - MARGIN_BAR_WIDTH - MARGIN_BAR_GAP
        } else {
            contentWidth
        }

    /** The widest the printed name may be before it is cut, given the brand's width. */
    fun nameWidth(
        brandWidth: Double,
        centered: Boolean,
    ): Double = (contentWidth - brandWidth - if (centered) CENTERED_BRAND_GAP else 0.0).coerceAtLeast(0.0)

    /** The card for [template] around a quote [quoteHeight] tall and a label [labelHeight] tall (0 for none). */
    fun plan(
        template: ExcerptTemplate,
        quoteHeight: Double,
        labelHeight: Double,
    ): CardPlan {
        val centered = template == ExcerptTemplate.Folio
        var y = PAD_TOP
        var accent: CardBox? = null
        var top: CardBox? = null
        when (template) {
            ExcerptTemplate.Plain -> {
                accent = CardBox(PAD_LEFT, y, ACCENT_BAR_WIDTH, ACCENT_BAR_HEIGHT)
                y += ACCENT_BAR_HEIGHT + ACCENT_BAR_GAP
            }

            ExcerptTemplate.Folio -> {
                top = CardBox((ExcerptCard.WIDTH - RULE_WIDTH) / 2, y, RULE_WIDTH, RULE_HEIGHT)
                y += RULE_HEIGHT + RULE_GAP
            }

            ExcerptTemplate.Margin -> {
                // Margin has no bar over the quote: its bar stands beside it.
            }
        }
        val margin = template == ExcerptTemplate.Margin
        val quoteLeft = if (margin) PAD_LEFT + MARGIN_BAR_WIDTH + MARGIN_BAR_GAP else PAD_LEFT
        val quote = CardBox(quoteLeft, y, quoteWidth(template), quoteHeight)
        val bar = if (margin) CardBox(PAD_LEFT, y, MARGIN_BAR_WIDTH, quoteHeight) else null
        y += quoteHeight + if (centered) BODY_GAP_CENTERED else BODY_GAP
        var divider: CardBox? = null
        var bottom: CardBox? = null
        if (centered) {
            bottom = CardBox((ExcerptCard.WIDTH - RULE_WIDTH) / 2, y, RULE_WIDTH, RULE_HEIGHT)
            y += RULE_HEIGHT
        } else {
            divider = CardBox(PAD_LEFT, y, contentWidth, DIVIDER_HEIGHT)
            y += DIVIDER_HEIGHT
        }
        y += FOOTER_GAP
        var label: CardBox? = null
        if (labelHeight > 0) {
            label = CardBox(PAD_LEFT, y, contentWidth, labelHeight)
            y += labelHeight
        }
        y += NAME_GAP
        val footer = CardBox(PAD_LEFT, y, contentWidth, footerHeight)
        y += footerHeight + PAD_BOTTOM
        return CardPlan(ExcerptCard.WIDTH, y, accent, top, bar, quote, divider, bottom, label, footer, centered)
    }
}
