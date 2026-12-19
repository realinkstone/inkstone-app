package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate
import moe.boundless.feature.reader.ShareCardRequest

/** What the Share as Card editor has chosen: the template, the font, the page colours and the name (design 11.5). */
internal data class ShareCardState(
    val template: ExcerptTemplate,
    val font: NovelFont,
    val page: TextBackground,
    /** What was typed, at most [ExcerptCard.NAME_MAX] characters. A blank name prints the default. */
    val name: String,
) {
    /** The words the footer prints: the name, or the default when it is blank. */
    val readerName: String get() = ExcerptCard.readerName(name)
}

/** Everything the card is drawn from: the words, the choices and the accent. Pure, so the layout math is tested without a canvas. */
internal data class ShareCardContent(
    val quote: String,
    val title: String,
    val chapterLabel: String,
    val state: ShareCardState,
    val accentArgb: Int,
) {
    /** The size the quote is set at, which grows for a short line and shrinks as it gets long. */
    val quoteSize: Double get() = ExcerptCard.quoteSize(quote.length)

    /** The line under the quote: the title and the chapter, the parts that are not blank joined by a spaced dot. */
    val label: String get() = ShareCardTexts.label(title, chapterLabel)

    /** How a request becomes the content of a card. */
    companion object {
        /** The content of [request] drawn as [state]. The quote is cleaned again, which changes nothing in a cleaned one. */
        fun of(
            request: ShareCardRequest,
            state: ShareCardState,
        ): ShareCardContent =
            ShareCardContent(
                quote = ExcerptCard.quote(listOf(request.quote)),
                title = request.title,
                chapterLabel = request.chapterLabel,
                state = state,
                accentArgb = request.accent.argb,
            )
    }
}

/** The small text rules of the card. */
internal object ShareCardTexts {
    private const val SEPARATOR = "  ·  "

    /** The footer line of the card. */
    fun label(
        title: String,
        chapterLabel: String,
    ): String = listOf(title.trim(), chapterLabel.trim()).filter { it.isNotEmpty() }.joinToString(SEPARATOR)

    /** Whether the Share button can act: there is a quote to print. */
    fun canShare(content: ShareCardContent): Boolean = content.quote.isNotBlank()
}
