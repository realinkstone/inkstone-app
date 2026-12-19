package moe.boundless.feature.reader.novel.viewport

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.novel.ProseText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The open text after a change of how it is laid out. The settings are watched, not the buttons that write them, so the quick
 * sheet, the Reading settings page and the top bar all count. When something that moves the lines changes (the type, its size,
 * the spacing, the margins, justify, the spread, full screen, Scroll or Paged) the viewport is put back at the place the renderer
 * last reported, as a landing of the share of characters before it, which does not move with the layout; the renderer repaginates
 * on its own and lands there too, and both mean the same place. A landing the renderer has not placed yet is left alone. First
 * Line Indent changes the text, so it is switched on the paragraphs here, as the Flutter reader recomputed them on every build.
 * Auto scroll follows its speed, and a switch to Paged ends it. Used on the lane only.
 */
internal class NovelReflow(
    private val host: ReaderHost,
    private val position: NovelPosition,
    private val autoScroll: NovelAutoScroll,
) {
    private var watch: Job? = null

    /** The settings the layout was last judged against, with the part that decides it. */
    private data class Layout(
        val paged: Boolean,
        val font: NovelFont,
        val fontSize: Double,
        val lineSpacing: Double,
        val paragraphSpacing: Double,
        val margins: Double,
        val marginsVertical: Double,
        val justify: Boolean,
        val dualPage: Boolean,
        val fullScreen: Boolean,
        val indent: Boolean,
    ) {
        constructor(settings: NovelReaderSettings) : this(
            paged = settings.readingMode.isPaged,
            font = settings.font,
            fontSize = settings.fontSize,
            lineSpacing = settings.lineSpacing,
            paragraphSpacing = settings.paragraphSpacing,
            margins = settings.margins,
            marginsVertical = settings.marginsVertical,
            justify = settings.justify,
            dualPage = settings.dualPage,
            fullScreen = settings.fullScreen,
            indent = settings.firstLineIndent,
        )
    }

    /** Starts watching the settings of the chapter that just opened. */
    fun start() {
        stop()
        var layout = Layout(host.settings.novels)
        watch =
            host.scope.launch(host.lane) {
                host.services.preferences.settings.collect { all ->
                    autoScroll.follow(all.novels)
                    val next = Layout(all.novels)
                    if (next != layout) {
                        reflow(layout, next)
                        layout = next
                    }
                }
            }
    }

    fun stop() {
        watch?.cancel()
        watch = null
    }

    private fun reflow(
        old: Layout,
        next: Layout,
    ) {
        val report = position.report()
        val fraction = report?.fraction?.coerceIn(0.0, 1.0)
        // A report of the old layout says nothing of the new one when Scroll and Paged swap, so the next one starts afresh.
        if (old.paged != next.paged) position.forget()
        host.update { state ->
            val body = state.body as? ReaderBody.Novel ?: return@update state
            var text = body.text
            if (old.indent != next.indent) text = text.copy(paragraphs = switchIndent(text.paragraphs, text.title, next.indent))
            if (fraction != null && text.landing == null) {
                text = text.copy(landing = ReaderLanding(host.ids.next(), text.chapterId, page = null, fraction = fraction))
            }
            if (text === body.text) state else state.copy(body = ReaderBody.Novel(text))
        }
    }

    // The indent ProseText adds is two characters of one kind at the start, and a paragraph the source gave never starts with a
    // space (the splitter trims), so taking the two off undoes it exactly.
    private fun switchIndent(
        paragraphs: List<String>,
        title: String,
        on: Boolean,
    ): List<String> =
        if (on) {
            ProseText.indentParagraphs(paragraphs, title)
        } else {
            paragraphs.map { p ->
                when {
                    p.startsWith(EM_INDENT) -> p.removePrefix(EM_INDENT)
                    p.startsWith(IDEOGRAPHIC_INDENT) -> p.removePrefix(IDEOGRAPHIC_INDENT)
                    else -> p
                }
            }
        }

    private companion object {
        const val EM_INDENT = "  "
        const val IDEOGRAPHIC_INDENT = "　　"
    }
}
