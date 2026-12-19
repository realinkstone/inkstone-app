package moe.boundless.core.model

/** What a chapter holds: image URLs for a comic, or [text] for a novel. */
public data class ChapterContent(
    val pages: List<String>,
    /** Headers every page image needs. A `referer` the source returned is already folded in as `Referer`. */
    val headers: Map<String, String>?,
    /** The chapter body of a novel source. Null for comics, whose [pages] are real URLs. */
    val text: String?,
    /**
     * True when the source obfuscates its page pictures, so the platform loader fetches each page and hands it to the image
     * descrambler before decoding (ADR 0011). False for every ordinary source.
     */
    val scrambled: Boolean = false,
    /** A page's own recipe for putting it back in order, by the page's address, as the text of a recipe. Empty for a source with none. */
    val pageRecipes: Map<String, String> = emptyMap(),
    /** A page's own headers, by the page's address, laid over the chapter's [headers] for that one picture. Empty for a source with none. */
    val pageHeaders: Map<String, Map<String, String>> = emptyMap(),
    /**
     * A file the source hands over instead of pages or text: an EPUB, a MOBI or a PDF. The source runtime turns it into pages or text
     * before the reader sees the chapter (see `BookResolver`), so a chapter that reaches a screen has none. When the file cannot be
     * opened the chapter keeps its [text], which is the notice the source wrote for readers that cannot open books.
     */
    val book: BookFile? = null,
)

/** A book file a source's chapter is: where to download it, and the headers the download needs (a `Cookie`, a `Referer`). */
public data class BookFile(
    val url: String,
    val headers: Map<String, String>?,
)
