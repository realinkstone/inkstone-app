package moe.boundless.feature.reader.novel.viewport

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.open.ChapterBodies
import moe.boundless.feature.reader.open.OpenedState
import moe.boundless.feature.reader.replace.ReaderReplace
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The text replacement rules while a novel is open (the Flutter reader's `_onReplaceRulesChanged`). The text of a chapter is
 * processed as it loads, so this only keeps the open chapter in step with the rules afterwards: a rule edited, a switch of the
 * sheet, a rule skipped for running too long. The chapter is laid out again from its source text at the place the reader was at,
 * and the name in the top bar follows the rules for names. It also feeds the sheet its list of rules. A chapter with a
 * translation on screen is left alone, since its paragraphs are the translator's. Used on the lane only.
 */
internal class NovelReplace(
    private val host: ReaderHost,
    private val position: NovelPosition,
) {
    private var watch: Job? = null
    private var work: Job? = null

    // The chapter whose name was last looked at, and the rules that were in force then.
    private var labelled: String? = null
    private var labelKey: String? = null

    /** Starts following the rules for the title that just opened. */
    fun start() {
        stop()
        val replace = host.services.replace ?: return
        labelled = null
        labelKey = null
        watch =
            host.scope.launch(host.lane) {
                replace.documents.collect { document -> refresh(replace, document) }
            }
    }

    fun stop() {
        watch?.cancel()
        watch = null
        work?.cancel()
        work = null
    }

    /** The chapter on screen may have changed since the rules were last looked at: its name is checked again. */
    fun sync() {
        val replace = host.services.replace ?: return
        if (watch == null || host.current.chapter?.id == labelled) return
        work?.cancel()
        work =
            host.scope.launch(host.lane) {
                refresh(replace, replace.documents.first())
            }
    }

    /** Answers the sheet's two kinds of switch; false for any other event. */
    suspend fun handle(event: ReaderEvent): Boolean {
        val replace = host.services.replace ?: return false
        val series = host.chapter.series
        return when (event) {
            is ReaderEvent.SetReplaceAll -> {
                replace.setAllOff(series, off = !event.on)
                true
            }

            is ReaderEvent.SetReplaceRule -> {
                replace.setRuleOff(series, event.id, off = !event.on)
                true
            }

            else -> {
                false
            }
        }
    }

    private suspend fun refresh(
        replace: ReaderReplace,
        document: TextReplaceDocument,
    ) {
        val series = host.chapter.series
        val ui = replace.ui(document, series)
        host.update { if (it.replace == ui) it else it.copy(replace = ui) }
        relabel(replace, document)
        relayout(replace, document)
    }

    // The name of the chapter on screen under the rules for names. The name the source gave comes from the chapter list, so the
    // shown one is never fed back into the rules.
    private suspend fun relabel(
        replace: ReaderReplace,
        document: TextReplaceDocument,
    ) {
        val session = host.session ?: return
        val series = host.chapter.series
        val original = OpenedState.chapter(session.ready.copy(index = session.index))
        val key = replace.titleKey(document, series)
        val shown = if (key.isEmpty()) original.label else replace.title(series, original.label)
        labelled = original.id
        labelKey = key
        host.update { state ->
            val chapter = state.chapter
            if (chapter == null || chapter.id != original.id ||
                chapter.label == shown
            ) {
                state
            } else {
                state.copy(chapter = chapter.copy(label = shown))
            }
        }
    }

    private suspend fun relayout(
        replace: ReaderReplace,
        document: TextReplaceDocument,
    ) {
        val body = host.current.body as? ReaderBody.Novel ?: return
        if (host.current.translation.novel.on) return
        val chapterId = body.text.chapterId
        val kept = replace.keptFor(chapterId) ?: return
        val series = host.chapter.series
        if (kept.key == replace.bodyKey(document, series)) return
        val fraction = position.report()?.fraction?.coerceIn(0.0, 1.0)
        val shown = replace.content(ChapterRef(series, chapterId), kept.raw)
        val indent = host.settings.novels.firstLineIndent
        host.update { state ->
            val now = state.body as? ReaderBody.Novel
            if (now == null || now.text.chapterId != chapterId) return@update state
            val paragraphs = ChapterBodies.novelParagraphs(shown, now.text.title, indent)
            if (paragraphs.isEmpty()) return@update state.copy(body = ReaderBody.Empty)
            if (paragraphs == now.text.paragraphs) return@update state
            val landing =
                now.text.landing ?: fraction?.let { ReaderLanding(host.ids.next(), chapterId, page = null, fraction = it) }
            state.copy(body = ReaderBody.Novel(now.text.copy(paragraphs = paragraphs, landing = landing)))
        }
    }
}
