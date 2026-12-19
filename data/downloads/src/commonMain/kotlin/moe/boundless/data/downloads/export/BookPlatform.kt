package moe.boundless.data.downloads.export

/** The kinds of type a book page is set in. The platform picks the typeface of each, so every script it can show is shown. */
public enum class BookFont {
    /** The text of the book. */
    Body,

    /** The text of the book in its italic. */
    BodyItalic,

    /** Titles. */
    Heading,

    /** Small lines: running heads, folios, the line above a chapter title. */
    Label,
}

public enum class BookAlign {
    /** Both edges flush; the last line of a paragraph is not stretched. */
    Justify,

    /** Flush to the start of the line: the left in a book read from the left, the right in one read from the right. */
    Start,
    Center,

    /** Flush to the end of the line. */
    End,
}

/** How a run of text is set. Sizes and distances are in points, a seventy second of an inch. */
public class BookTextStyle(
    public val font: BookFont,
    public val size: Double,
    /** The distance from one line to the next. */
    public val leading: Double,
    public val align: BookAlign,
    /** The gap before the first line. */
    public val firstLineIndent: Double = 0.0,
    /** Extra space between letters, in ems. */
    public val tracking: Double = 0.0,
    /** 0 is black and 1 is white. */
    public val gray: Double = 0.0,
    public val rightToLeft: Boolean = false,
)

/** Text laid out at a width: how many lines it came to and where each ends. Nothing is drawn until it is given to a page. */
public interface BookTextBlock {
    public val lineCount: Int

    /** The bottom of line [index], in points from the top of the block. */
    public fun lineBottom(index: Int): Double

    /** The width the text of line [index] takes. */
    public fun lineWidth(index: Int): Double
}

/** The size of a picture in pixels. */
public class BookImageSize(
    public val width: Int,
    public val height: Int,
)

/** Sets text the way the platform does best: it breaks the lines, joins the letters of scripts that join, hyphenates and justifies. */
public interface BookTypesetter {
    public fun layout(
        text: String,
        style: BookTextStyle,
        width: Double,
    ): BookTextBlock

    /** The size of the picture at [path], or null when it cannot be read. */
    public fun imageSize(path: String): BookImageSize?
}

/** What a finished PDF says about itself. */
public class BookDocumentInfo(
    public val title: String,
    public val author: String?,
    public val subject: String?,
    public val language: String,
)

/**
 * A PDF being written, a page at a time and in order. The origin is the top left of the page and y grows downward. [finish] closes the
 * file; [cancel] closes it and deletes it.
 */
public interface BookPageSink {
    public fun beginPage(
        width: Double,
        height: Double,
    )

    /** Lines [firstLine] up to [endLine] of [block] with the top of the first at [top] and the left of the block at [x]. */
    public fun drawText(
        block: BookTextBlock,
        firstLine: Int,
        endLine: Int,
        x: Double,
        top: Double,
    )

    /** A line; with [dotted] a row of small dots, as a contents page leads the eye to a page number. */
    public fun drawLine(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        thickness: Double,
        gray: Double,
        dotted: Boolean,
    )

    /** The picture at [path] drawn into the box; false when it cannot be read. */
    public fun drawImage(
        path: String,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
    ): Boolean

    public fun endPage()

    public fun finish()

    public fun cancel()
}

/** What each platform supplies so a novel can be set as a PDF book: its type, and a file to draw pages into. */
public interface BookPlatform {
    public fun typesetter(language: String): BookTypesetter

    public fun openDocument(
        target: String,
        info: BookDocumentInfo,
    ): BookPageSink
}

/** The platform of a build that has none: a novel cannot be made into a PDF there. */
public object NoBookPlatform : BookPlatform {
    override fun typesetter(language: String): BookTypesetter = throw UnsupportedOperationException()

    override fun openDocument(
        target: String,
        info: BookDocumentInfo,
    ): BookPageSink = throw UnsupportedOperationException()
}
