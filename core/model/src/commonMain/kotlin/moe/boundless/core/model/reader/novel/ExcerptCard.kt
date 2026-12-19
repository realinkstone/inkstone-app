package moe.boundless.core.model.reader.novel

import kotlin.experimental.ExperimentalObjCName
import kotlin.native.ObjCName

/** The templates of the Share as Card editor. New values go at the end. */
public enum class ExcerptTemplate {
    Plain,
    Margin,
    Folio,
}

/**
 * The text and size rules of a shared quote card (ported from `novel_excerpt_card.dart`). The platforms draw the card; what
 * they print and how big the quote reads is decided here, so both cut the same text.
 */
public object ExcerptCard {
    /** The card's width in dp or points. It is rendered at [SHARE_SCALE] times that for sharing. */
    public const val WIDTH: Double = 360.0

    /** The scale a card is rendered at for sharing. */
    public const val SHARE_SCALE: Int = 3

    /** The most characters of a quote a card carries; a longer one ends in an ellipsis. */
    public const val MAX_CHARS: Int = 1200

    /**
     * The longest name a reader can put on a card. Swift sees it as `NAME_MAX_CHARS`, because `NAME_MAX` is a C macro of
     * `<sys/syslimits.h>` and the exported header would not compile with a property of that name.
     */
    @OptIn(ExperimentalObjCName::class)
    @ObjCName("NAME_MAX_CHARS")
    public const val NAME_MAX: Int = 40

    /** The line height of the quote, times its font size. */
    public const val QUOTE_LINE_HEIGHT: Double = 1.55

    /**
     * What the footer says when the reader leaves the name blank. It is printed in the image, so it is the same on every
     * platform and lives here with the other texts the shared code authors.
     */
    public const val DEFAULT_READER_NAME: String = "An Inkstone reader"

    private const val CUT_KEEPS_WORDS_AFTER = 0.8

    /**
     * The text of a card from [lines]: indent removed, whitespace collapsed, empty lines dropped, one paragraph per line, cut at
     * [MAX_CHARS]. A cut goes back to the last space or line break when that keeps more than four fifths of the limit, and ends
     * in an ellipsis. Unlike the Dart code it never ends on half a surrogate pair.
     */
    public fun quote(lines: Iterable<String>): String {
        val text = lines.map { ProseText.normalizeQuote(it) }.filter { it.isNotEmpty() }.joinToString("\n")
        if (text.length <= MAX_CHARS) return text
        val cut = text.substring(0, MAX_CHARS)
        val space = maxOf(cut.lastIndexOf(' '), cut.lastIndexOf('\n'))
        var kept = if (space > MAX_CHARS * CUT_KEEPS_WORDS_AFTER) cut.substring(0, space) else cut
        if (kept.isNotEmpty() && kept.last().isHighSurrogate()) kept = kept.dropLast(1)
        return kept.trimEnd(ProseText::isSpace) + "…"
    }

    /** The name for the footer, or [DEFAULT_READER_NAME] when the reader left it blank. */
    public fun readerName(input: String): String {
        val name = ProseText.normalizeQuote(input)
        return name.ifEmpty { DEFAULT_READER_NAME }
    }

    /** The font size of a quote of [length] characters: bigger for a short line, smaller as it grows. */
    public fun quoteSize(length: Int): Double =
        when {
            length <= SHORT_QUOTE -> 21.0
            length <= MEDIUM_QUOTE -> 18.0
            length <= LONG_QUOTE -> 16.0
            else -> 14.5
        }

    private const val SHORT_QUOTE = 120
    private const val MEDIUM_QUOTE = 400
    private const val LONG_QUOTE = 800
}
