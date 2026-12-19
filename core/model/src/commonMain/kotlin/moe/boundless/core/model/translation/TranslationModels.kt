package moe.boundless.core.model.translation

/** The writing systems the on-device recognizer can read: Latin covers most of Europe and the Americas, the other three are the CJK scripts. */
public enum class OcrScript(
    /** The name the native side uses for this script. */
    public val wire: String,
) {
    Latin("latin"),
    Japanese("japanese"),
    Korean("korean"),
    Chinese("chinese"),
    ;

    /** Japanese and Chinese have no spaces between words, so their lines join with nothing. Korean and the Latin alphabet keep theirs. */
    public val noSpaces: Boolean get() = this == Japanese || this == Chinese

    /** Script names as the native side and the cache write them. */
    public companion object {
        /** The script named [wire], or null. */
        public fun fromWire(wire: String?): OcrScript? = entries.firstOrNull { it.wire == wire }
    }
}

/** A rectangle by its edges, in whatever unit its owner says: pixels for a recognized line, fractions of the page for a bubble. */
public data class TextRect(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    /** The horizontal extent. */
    public val width: Double get() = right - left

    /** The vertical extent. */
    public val height: Double get() = bottom - top

    /** The horizontal middle. */
    public val centerX: Double get() = (left + right) / 2

    /** The vertical middle. */
    public val centerY: Double get() = (top + bottom) / 2

    /** The shorter side. */
    public val shortestSide: Double get() = minOf(width, height)

    /** This rectangle grown by [delta] on every side (shrunk when negative). */
    public fun inflate(delta: Double): TextRect = TextRect(left - delta, top - delta, right + delta, bottom + delta)

    /** This rectangle moved by [dx] and [dy]. */
    public fun shift(
        dx: Double,
        dy: Double,
    ): TextRect = TextRect(left + dx, top + dy, right + dx, bottom + dy)

    /** The smallest rectangle holding this and [other]. */
    public fun union(other: TextRect): TextRect =
        TextRect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))
}

/** One line of text the recognizer found, in the page image's own pixels. */
public data class RecognizedLine(
    val text: String,
    val rect: TextRect,
    /** 0 to 1; 1 when the recognizer does not say. */
    val confidence: Double = 1.0,
) {
    /**
     * Taller than wide and long enough to be a column of vertical lettering. A column of CJK characters is about one glyph wide and one tall
     * per character, so even two characters stack at a ratio near 2.
     */
    public val vertical: Boolean
        get() =
            TextScripts.codePoints(text).size >= 2 &&
                rect.height > rect.width * (if (TextScripts.allCjk(text)) VERTICAL_CJK else VERTICAL_LATIN)

    /** The line's character size: its height, or its width for a column. */
    public val glyphSize: Double get() = if (vertical) rect.width else rect.height

    private companion object {
        const val VERTICAL_CJK = 1.5
        const val VERTICAL_LATIN = 2.2
    }
}

/** Lines the recognizer reported as one block, plus the page colors around it. */
public data class RecognizedBlock(
    val lines: List<RecognizedLine>,
    /** ARGB of the page around the block, when the recognizer sampled it. */
    val background: Int? = null,
    /** Whether that surrounding color is even, so a patch of it would not show. */
    val flat: Boolean = true,
    /** The empty room around the block inside its bubble, when the recognizer measured it: always at least the block itself. */
    val room: TextRect? = null,
) {
    /** The box that holds every line. */
    public val rect: TextRect get() = lines.map { it.rect }.reduce { a, b -> a.union(b) }
}

/** What reading one page image found. Every rect is in the page image's pixels. */
public data class RecognitionResult(
    val width: Int,
    val height: Int,
    val script: OcrScript,
    val blocks: List<RecognizedBlock>,
)

/** One speech bubble or caption: the text in reading order and where it sits. */
public data class Bubble(
    /** The source text, joined into one string for translation. */
    val text: String,
    /** Where the source text sits, as fractions of the page (0 to 1). */
    val rect: TextRect,
    /** Character size as a fraction of the page width. */
    val glyphSize: Double,
    val vertical: Boolean,
    val background: Int? = null,
    val flat: Boolean = true,
    /** The empty room inside the bubble around its text, as fractions of the page, when it was measured. It holds [rect]. */
    val room: TextRect? = null,
)

/** The bubbles on one page with their text in one target language. */
public data class PageTranslation(
    val sourceLanguage: String,
    val targetLanguage: String,
    /** The page image's width over its height. */
    val pageAspect: Double,
    val bubbles: List<Bubble>,
    /** One string per bubble, same order; empty where a bubble was skipped. */
    val translated: List<String>,
    /** The page image's size in pixels, 0 when unknown (older saved results). */
    val pageWidth: Int = 0,
    val pageHeight: Int = 0,
) {
    /** Whether the page has no bubbles. */
    public val isEmpty: Boolean get() = bubbles.isEmpty()
}

/**
 * A chapter's translation, kept so it opens translated the second time and an interrupted run carries on where it stopped. It holds the
 * translated text per unit of the chapter's plan and never the source text: the plan is rebuilt from the chapter itself, and
 * [paragraphHashes] say it is still the chapter this was made from.
 */
public data class ChapterTranslation(
    val sourceLanguage: String,
    val targetLanguage: String,
    /** A short hash per source paragraph, in order. */
    val paragraphHashes: List<String>,
    /** The translation of each unit of the plan, null where it is not done yet. */
    val units: List<String?>,
) {
    /** Units finished. */
    public val doneCount: Int get() = units.count { it != null }

    /** Whether every unit is done. */
    public val isComplete: Boolean get() = units.all { it != null }
}

/** Why translating did not work, in terms the reader can act on. */
public class TranslationException(
    /**
     * `model_missing` (a language pack must download first), `needs_wifi` (a pack is needed and mobile data is not allowed), `unsupported`
     * (this device cannot do it), `same_language` or `failed`.
     */
    public val code: String,
    override val message: String,
    /** The language packs involved, for `model_missing` and `needs_wifi`. */
    public val languages: List<String> = emptyList(),
    /** The raw text the native side attached to an unexpected failure, kept for the error log and never shown to the reader. */
    public val detail: String? = null,
) : Exception(message)

/** Character classes the translation rules share. */
public object TextScripts {
    /** The code points of [text], surrogate pairs joined. */
    public fun codePoints(text: String): List<Int> {
        val out = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val high = text[i]
            if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                out.add(SUPPLEMENTARY + ((high.code - HIGH_BASE) shl SURROGATE_SHIFT) + (text[i + 1].code - LOW_BASE))
                i += 2
            } else {
                out.add(high.code)
                i++
            }
        }
        return out
    }

    /** Whether every character of [text] is kana, a CJK ideograph, Hangul or one of the CJK stops. */
    public fun allCjk(text: String): Boolean =
        codePoints(text).all { c ->
            (c in KANA) || (c in HAN) || (c in HANGUL) || c == IDEOGRAPHIC_STOP || c == IDEOGRAPHIC_COMMA || c == FULLWIDTH_QUESTION ||
                c == FULLWIDTH_BANG
        }

    /** Whether [text] reads right to left: the first letter of a script decides. */
    public fun isRightToLeft(text: String): Boolean {
        for (c in codePoints(text)) {
            if ((c in HEBREW_TO_ARABIC_EXT) || (c in PRESENTATION_FORMS)) return true
            if ((c in 0x41..0x5A) || (c in 0x61..0x7A)) return false
        }
        return false
    }

    /** Whether [argb] is light enough to want dark text on it. */
    public fun isLight(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (LUMA_R * r + LUMA_G * g + LUMA_B * b) / 255 > LIGHT_THRESHOLD
    }

    internal val KANA: IntRange = 0x3040..0x30FF
    internal val HAN: IntRange = 0x3400..0x9FFF
    internal val HANGUL: IntRange = 0xAC00..0xD7AF
    private val HEBREW_TO_ARABIC_EXT: IntRange = 0x0590..0x08FF
    private val PRESENTATION_FORMS: IntRange = 0xFB1D..0xFEFF
    private const val IDEOGRAPHIC_STOP = 0x3002
    private const val IDEOGRAPHIC_COMMA = 0x3001
    private const val FULLWIDTH_QUESTION = 0xFF1F
    private const val FULLWIDTH_BANG = 0xFF01
    private const val SUPPLEMENTARY = 0x10000
    private const val HIGH_BASE = 0xD800
    private const val LOW_BASE = 0xDC00
    private const val SURROGATE_SHIFT = 10
    private const val LUMA_R = 0.299
    private const val LUMA_G = 0.587
    private const val LUMA_B = 0.114
    private const val LIGHT_THRESHOLD = 0.55
}
