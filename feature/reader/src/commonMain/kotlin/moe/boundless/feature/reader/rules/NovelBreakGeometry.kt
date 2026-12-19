package moe.boundless.feature.reader.rules

import kotlin.math.max
import kotlin.math.round

/**
 * The room under the last line of a scrolling novel chapter, where the break card (End of chapter, Previous, Next) slides up as the
 * reader scrolls on. It is real scroll room: every renderer adds [bottomInset] to the chapter's own bottom margin, so the card never
 * covers a line of text and the last line can be scrolled clear above it, and a chapter shorter than the screen shows the card at once
 * in the room under its text. The renderer reports the extent with the room in it, so the end of the scroll is the end of the card.
 * Pure, so every platform has one answer.
 */
public object NovelBreakGeometry {
    /**
     * The scroll room added under the chapter's bottom margin. The card sits at its top, under the text, and at the end of the scroll
     * its bottom is still clear of the reader's controls and the page line, so it never covers a line or hides under the dock.
     */
    public const val ROOM: Double = 320.0

    /** The least margin under the last line before the room, so the card is clear of the text whatever Vertical Margins is. */
    public const val MIN_MARGIN: Double = 70.0

    /**
     * The bottom inset of a scrolling chapter whose own bottom margin is [margin]. A chapter with no card ([withCard] false, Pull mode,
     * where the pull hint opens the next chapter) keeps no room, so its end is not a blank stretch to scroll through.
     */
    public fun bottomInset(
        margin: Double,
        withCard: Boolean = true,
    ): Double = max(margin, MIN_MARGIN) + if (withCard) ROOM else 0.0

    /**
     * How far the card has come up, 0 to 1: 0 while the last line is still below the viewport's bottom margin, 1 once the room
     * under it has been scrolled in. [offset] and [extent] are in the renderer's unit; a chapter that does not scroll ([extent] 0)
     * shows the card in the room under its text.
     */
    public fun reveal(
        offset: Double,
        extent: Double,
    ): Double = if (extent <= 0.0) 1.0 else ((offset - (extent - ROOM)) / ROOM).coerceIn(0.0, 1.0)

    /**
     * Where the room starts on screen, in the renderer's unit from the top of the viewport, for content [total] tall scrolled to
     * [offset] in a viewport [viewport] tall, or null while it is below the screen. The card sits there, under the text. Rounded to
     * half units, so a scroll moves the card only when it would move by half a point.
     */
    public fun roomTop(
        total: Double,
        offset: Double,
        viewport: Double,
    ): Double? {
        val top = total - ROOM - offset
        return if (top >= viewport) null else round(top * 2) / 2
    }
}
