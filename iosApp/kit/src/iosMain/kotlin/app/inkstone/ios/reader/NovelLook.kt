package app.inkstone.ios.reader

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseMatch
import moe.boundless.feature.reader.ReaderEvent
import kotlin.math.max

/** Everything the layout and the drawing of a novel page depend on, worked out once per settings change. */
@Immutable
internal data class NovelLook(
    val page: Color,
    val ink: Color,
    val family: FontFamily,
    val sizeSp: Float,
    val lineSpacing: Float,
    val justify: Boolean,
    val firstLineIndent: Boolean,
    val paragraphSpacingDp: Float,
    val measureDp: Float,
    val sideDp: Float,
    val topDp: Float,
    val bottomDp: Float,
    val dualPage: Boolean,
) {
    val style: TextStyle =
        TextStyle(
            color = ink,
            fontFamily = family,
            fontSize = sizeSp.sp,
            lineHeight = (sizeSp * LINE_HEIGHT_RATIO * lineSpacing).sp,
            textAlign = if (justify) TextAlign.Justify else TextAlign.Start,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )

    /** The same with the indent of a paragraph that starts here. */
    val indentedStyle: TextStyle = if (firstLineIndent) style.copy(textIndent = TextIndent(firstLine = (sizeSp * INDENT_EM).sp)) else style

    val titleStyle: TextStyle =
        style.copy(fontSize = (sizeSp * TITLE_SCALE).sp, lineHeight = (sizeSp * TITLE_SCALE * TITLE_LINE).sp, textAlign = TextAlign.Start)

    val muted: Color get() = ink.copy(alpha = MUTED_ALPHA)

    companion object {
        private const val LINE_HEIGHT_RATIO = 1.55f
        private const val INDENT_EM = 1.6f
        private const val TITLE_SCALE = 1.4f
        private const val TITLE_LINE = 1.3f
        private const val MUTED_ALPHA = 0.6f
        private const val BASE_SIZE = 18.0
        private const val MEASURE = 700.0
        private const val SIDE = 24.0
        private const val TOP = 64.0
        private const val BOTTOM = 88.0
        private const val PERCENT = 100.0

        fun of(
            settings: NovelReaderSettings,
            appIsDark: Boolean,
        ): NovelLook {
            val page = settings.effectiveBackground(appIsDark)
            val vertical = settings.marginsVertical / PERCENT
            return NovelLook(
                page = Color(page.background),
                ink = Color(page.foreground),
                family = familyOf(settings.font),
                sizeSp = (BASE_SIZE * settings.fontSize / PERCENT * settings.font.sizeScale).toFloat(),
                lineSpacing = settings.lineSpacing.toFloat(),
                justify = settings.justify,
                firstLineIndent = settings.firstLineIndent,
                paragraphSpacingDp = settings.paragraphSpacing.toFloat(),
                measureDp = (MEASURE * PERCENT / max(settings.margins, 1.0)).toFloat(),
                sideDp = (SIDE * settings.margins / PERCENT).toFloat(),
                topDp = (TOP * vertical).toFloat(),
                bottomDp = (BOTTOM * vertical).toFloat(),
                dualPage = settings.dualPage,
            )
        }

        // The bundled faces are not in the iPhone app, so each falls back to the nearest face iOS has.
        private fun familyOf(font: NovelFont): FontFamily =
            when (font) {
                NovelFont.Serif, NovelFont.LiterarySerif, NovelFont.CrimsonText, NovelFont.LibreBaskerville -> FontFamily.Serif
                NovelFont.Monospaced -> FontFamily.Monospace
                NovelFont.ComingSoon, NovelFont.PatrickHand, NovelFont.Kalam -> FontFamily.Cursive
                else -> FontFamily.SansSerif
            }
    }
}

/** One decorated range of a paragraph: a mark, a find hit or the selection. */
internal sealed interface Deco {
    val start: Int
    val end: Int

    data class Mark(
        override val start: Int,
        override val end: Int,
        val mark: NovelMark,
    ) : Deco

    data class Match(
        override val start: Int,
        override val end: Int,
        val current: Boolean,
    ) : Deco

    data class Selected(
        override val start: Int,
        override val end: Int,
    ) : Deco
}

/** A selection inside one paragraph. */
@Immutable
internal data class SelectionRange(
    val paragraph: Int,
    val start: Int,
    val end: Int,
)

/** The ranges to decorate, by paragraph. */
@Immutable
internal class NovelDecor(
    private val byParagraph: Map<Int, List<Deco>>,
) {
    fun of(paragraph: Int): List<Deco> = byParagraph[paragraph].orEmpty()

    companion object {
        /** Where each mark sits in [paragraphs], found by its quoted text. */
        fun marksOf(
            paragraphs: List<String>,
            marks: List<NovelMark>,
        ): Map<Int, List<Deco>> {
            if (marks.none { it.kind != MarkKind.Bookmark }) return emptyMap()
            val out = HashMap<Int, MutableList<Deco>>()
            for (placement in MarkAnchors.place(paragraphs, marks)) {
                val span = placement.span ?: continue
                out.getOrPut(span.paragraph) { ArrayList() }.add(Deco.Mark(span.start, span.end, placement.mark))
            }
            return out
        }

        fun build(
            marks: Map<Int, List<Deco>>,
            matches: List<ProseMatch>,
            currentMatch: Int,
            selection: SelectionRange?,
        ): NovelDecor {
            val out = HashMap<Int, MutableList<Deco>>()
            marks.forEach { (paragraph, list) -> out.getOrPut(paragraph) { ArrayList() }.addAll(list) }
            matches.forEachIndexed { index, hit ->
                out.getOrPut(hit.paragraph) { ArrayList() }.add(Deco.Match(hit.start, hit.end, index == currentMatch))
            }
            if (selection != null && selection.end > selection.start) {
                out.getOrPut(selection.paragraph) { ArrayList() }.add(Deco.Selected(selection.start, selection.end))
            }
            return NovelDecor(out)
        }
    }
}

/** [text] with the decorations of its paragraph laid over it. */
internal fun decorated(
    text: String,
    decorations: List<Deco>,
): AnnotatedString {
    if (decorations.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (deco in decorations) {
            val start = deco.start.coerceIn(0, text.length)
            val end = deco.end.coerceIn(start, text.length)
            if (end > start) addStyle(styleOf(deco), start, end)
        }
    }
}

private fun styleOf(deco: Deco): SpanStyle =
    when (deco) {
        is Deco.Match -> {
            SpanStyle(background = MatchColor.copy(alpha = if (deco.current) CURRENT_MATCH_ALPHA else MATCH_ALPHA))
        }

        is Deco.Selected -> {
            SpanStyle(background = SelectionColor.copy(alpha = SELECTION_ALPHA))
        }

        is Deco.Mark -> {
            val color = Color(deco.mark.color.argb)
            when (deco.mark.style) {
                MarkStyle.Highlighter -> SpanStyle(background = color.copy(alpha = HIGHLIGHT_ALPHA))
                MarkStyle.Underline, MarkStyle.WavyUnderline -> SpanStyle(textDecoration = TextDecoration.Underline, color = color)
            }
        }
    }

private const val HIGHLIGHT_ALPHA = 0.42f
private const val MATCH_ALPHA = 0.4f
private const val CURRENT_MATCH_ALPHA = 0.85f
private const val SELECTION_ALPHA = 0.35f
private val MatchColor = Color(0xFFFF9500)
private val SelectionColor = Color(0xFF0A84FF)

/** The selection of the text, inside one paragraph. Every change goes to the holder, which is what Highlight and Add Note act on. */
@Stable
internal class NovelSelectionState(
    private val send: (ReaderEvent) -> Unit,
) {
    var range: SelectionRange? by mutableStateOf(null)
        private set

    fun select(next: SelectionRange?) {
        if (next == range) return
        range = next
        send(if (next == null) ReaderEvent.Selection(-1, 0, 0) else ReaderEvent.Selection(next.paragraph, next.start, next.end))
    }

    fun clear() = select(null)
}
