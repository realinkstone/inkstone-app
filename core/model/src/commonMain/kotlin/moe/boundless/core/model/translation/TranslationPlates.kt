package moe.boundless.core.model.translation

import kotlin.math.max
import kotlin.math.min

/** One translated bubble ready to draw: where it goes, what behind it, and where the text sits (the Flutter `TranslationPlate`). */
public data class Plate(
    /** The rounded plate that covers the lettering, in the same units as the page image rectangle it was laid out for. */
    val rect: TextRect,
    /** The plate's fill, opaque ARGB: the bubble's own color when it is even, else a dark wash. */
    val fill: Int,
    /** The text color, opaque ARGB. */
    val ink: Int,
    val text: String,
    val fontSize: Double,
    /** The box the text is centered in. */
    val textBox: TextRect,
    /** The text reads right to left. */
    val rtl: Boolean,
    /** Even the smallest size did not fit, so the last line ends in an ellipsis. */
    val truncated: Boolean,
) {
    /** The radius of the plate's corners. */
    val cornerRadius: Double get() = min(rect.shortestSide * CORNER_SHARE, CORNER_MAX)

    private companion object {
        const val CORNER_SHARE = 0.22
        const val CORNER_MAX = 14.0
    }
}

/**
 * Lays the translated bubbles of a page out over the picture the page is drawn as (the Flutter `layoutTranslationPlates`). The platform
 * says where the picture really paints and measures text; this decides the plates.
 */
public object TranslationPlates {
    /** The line height as a multiple of the font size, which the platform draws and measures with. */
    public const val LINE_HEIGHT: Double = 1.08

    /** The dark wash behind a bubble whose own color is not even. */
    public const val WASH: Int = 0xF2101014.toInt()

    private const val INK_DARK = 0xFF16161A.toInt()
    private const val INK_LIGHT = 0xFFFFFFFF.toInt()
    private const val MIN_GLYPH = 6.0
    private const val PAD_SHARE = 0.45
    private const val MEASURED_GROWTH = 1.05
    private const val MEASURED_INSET = 0.07
    private const val BARE_INSET_PAD = 0.35
    private const val BARE_INSET_SIDE = 0.12
    private const val PAGE_WIDTH_SHARE = 0.92
    private const val PAGE_HEIGHT_SHARE = 0.9
    private const val MEASURED_WIDTH_GROWTH = 1.35
    private const val MEASURED_HEIGHT_GROWTH = 1.2
    private const val BARE_WIDTH_GROWTH = 2.2
    private const val BARE_WIDTH_GLYPHS = 7.0
    private const val BARE_HEIGHT_GROWTH = 1.8
    private const val BARE_HEIGHT_GLYPHS = 3.0
    private const val MAX_SIZE_GLYPH = 1.15
    private const val COMFORT_GLYPH = 0.7
    private const val MIN_COMFORT = 10.0

    /**
     * The plates of [translation] for a picture drawn into [image]. A bubble with no translation gets none. [metrics] measures text in
     * the bold font the plates are drawn in, at [LINE_HEIGHT].
     */
    @Suppress("LongMethod")
    public fun layout(
        translation: PageTranslation,
        image: TextRect,
        metrics: TextMetrics,
    ): List<Plate> {
        val plates = ArrayList<Plate>()
        val imageWidth = image.width
        val imageHeight = image.height
        for ((i, bubble) in translation.bubbles.withIndex()) {
            val text = translation.translated.getOrNull(i).orEmpty()
            if (text.isBlank()) continue
            val source =
                TextRect(
                    image.left + bubble.rect.left * imageWidth,
                    image.top + bubble.rect.top * imageHeight,
                    image.left + bubble.rect.right * imageWidth,
                    image.top + bubble.rect.bottom * imageHeight,
                )
            val glyph = max(MIN_GLYPH, bubble.glyphSize * imageWidth)
            // Cover the original lettering with a little margin all round.
            val pad = glyph * PAD_SHARE
            val flatColor = if (bubble.flat) bubble.background else null
            val flat = flatColor != null
            // A bubble whose empty room was measured is filled edge to edge: the translation gets all the room the lettering had and more,
            // and any mark the recognizer missed inside the bubble is covered too.
            val room = if (flat) bubble.room else null
            val measured =
                room != null &&
                    (room.width > bubble.rect.width * MEASURED_GROWTH || room.height > bubble.rect.height * MEASURED_GROWTH)
            var plate =
                if (measured) {
                    TextRect(
                        image.left + room.left * imageWidth,
                        image.top + room.top * imageHeight,
                        image.left + room.right * imageWidth,
                        image.top + room.bottom * imageHeight,
                    )
                } else {
                    source.inflate(pad)
                }
            plate =
                TextRect(
                    max(image.left, plate.left),
                    max(image.top, plate.top),
                    min(image.right, plate.right),
                    min(image.bottom, plate.bottom),
                )
            val fill = flatColor ?: WASH
            val ink = if (TextScripts.isLight(fill)) INK_DARK else INK_LIGHT
            // The corners of a measured room touch the bubble's outline, so the text keeps further in from the edge than on a bare plate.
            val inner =
                plate.inflate(
                    -(
                        if (measured) {
                            plate.shortestSide * MEASURED_INSET + 1
                        } else {
                            min(
                                pad * BARE_INSET_PAD,
                                plate.shortestSide * BARE_INSET_SIDE,
                            )
                        }
                    ),
                )
            val rtl = TextScripts.isRightToLeft(text)
            // The most the text may spread to when the translation is longer than the lettering was or a column was narrow. A bare plate may
            // grow a lot, since it already sits over the page; a measured room is nearly the whole bubble already.
            val maxWidth =
                min(
                    imageWidth * PAGE_WIDTH_SHARE,
                    if (measured) {
                        inner.width * MEASURED_WIDTH_GROWTH
                    } else {
                        max(inner.width * BARE_WIDTH_GROWTH, glyph * BARE_WIDTH_GLYPHS)
                    },
                )
            val maxHeight =
                min(
                    imageHeight * PAGE_HEIGHT_SHARE,
                    if (measured) {
                        inner.height * MEASURED_HEIGHT_GROWTH
                    } else {
                        max(inner.height * BARE_HEIGHT_GROWTH, glyph * BARE_HEIGHT_GLYPHS)
                    },
                )
            val fitted =
                TextFit.solve(
                    text = text,
                    boxWidth = inner.width,
                    boxHeight = inner.height,
                    maxBoxWidth = maxWidth,
                    maxBoxHeight = maxHeight,
                    metrics = metrics,
                    maxSize = glyph * MAX_SIZE_GLYPH,
                    comfortSize = max(MIN_COMFORT, glyph * COMFORT_GLYPH),
                )
            // The text box keeps the lettering's centre and stays on the page.
            var textBox =
                TextRect(
                    inner.centerX - fitted.boxWidth / 2,
                    inner.centerY - fitted.boxHeight / 2,
                    inner.centerX + fitted.boxWidth / 2,
                    inner.centerY + fitted.boxHeight / 2,
                )
            val margin = (plate.width - inner.width) / 2
            textBox =
                textBox.shift(
                    max(0.0, image.left + margin - textBox.left) + min(0.0, image.right - margin - textBox.right),
                    max(0.0, image.top + margin - textBox.top) + min(0.0, image.bottom - margin - textBox.bottom),
                )
            plates.add(
                Plate(
                    rect = plate.union(textBox.inflate(margin)),
                    fill = fill,
                    ink = ink,
                    text = text,
                    fontSize = fitted.size,
                    textBox = textBox,
                    rtl = rtl,
                    truncated = fitted.truncated,
                ),
            )
        }
        return plates
    }
}
