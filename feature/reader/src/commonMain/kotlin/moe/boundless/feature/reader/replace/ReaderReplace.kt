package moe.boundless.feature.reader.replace

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceEngine
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.feature.reader.ReplaceRuleUi
import moe.boundless.feature.reader.ReplaceUi
import kotlin.concurrent.Volatile
import kotlin.time.Clock

/**
 * What one reader asks of the text replacement rules: the text of a chapter and its name as they are shown, the rules this
 * title's sheet offers, and the switches of the sheet. It remembers the source text of the last chapters it processed, with the
 * rules it ran, so a change of rules lays the open chapter out again without asking the source.
 */
internal class ReaderReplace(
    private val rules: TextReplaceRules,
    private val runner: TextReplaceRunner,
    private val clock: Clock,
) {
    /** A chapter's text as the source gave it and the rules (their [bodyKey]) it was processed under. */
    class Kept(
        val chapterId: String,
        val raw: String,
        val key: String,
    )

    @Volatile
    private var kept: List<Kept> = emptyList()

    /** The document now and after every change. */
    val documents: Flow<TextReplaceDocument> get() = rules.document

    /** The text to lay out for [raw], the text of [chapter] as the source gave it. */
    suspend fun content(
        chapter: ChapterRef,
        raw: String,
    ): String {
        val key = bodyKey(rules.document.first(), chapter.series)
        kept = (kept.filter { it.chapterId != chapter.chapterId } + Kept(chapter.chapterId, raw, key)).takeLast(KEEP)
        return if (key.isEmpty()) raw else runner.content(raw, chapter.series.sourceId, chapter.series.mangaId)
    }

    /** The remembered source text of [chapterId], or null. */
    fun keptFor(chapterId: String): Kept? = kept.firstOrNull { it.chapterId == chapterId }

    /** The chapter name to show for [name]. */
    suspend fun title(
        series: SeriesRef,
        name: String,
    ): String = runner.title(name, series.sourceId, series.mangaId)

    /** The rules that run on the text of [series] under [document], in the form that says whether they changed. */
    fun bodyKey(
        document: TextReplaceDocument,
        series: SeriesRef,
    ): String =
        TextReplaceEngine
            .select(document.rules, series.sourceId, series.mangaId, isTitle = false, titleOverrides = document.titles)
            .joinToString(SEPARATOR) { it.processingKey }

    /** The rules that run on the chapter names of [series] under [document]. */
    fun titleKey(
        document: TextReplaceDocument,
        series: SeriesRef,
    ): String =
        TextReplaceEngine
            .select(document.rules, series.sourceId, series.mangaId, isTitle = true, titleOverrides = document.titles)
            .joinToString(SEPARATOR) { it.processingKey }

    /** The sheet for [series]: every rule that applies to its source, with whether this title switched it off. */
    fun ui(
        document: TextReplaceDocument,
        series: SeriesRef,
    ): ReplaceUi {
        val override = document.titleOverride(series.sourceId, series.mangaId)
        val inScope =
            listOf(false, true)
                .flatMap { title -> TextReplaceEngine.select(document.rules, series.sourceId, series.mangaId, title) }
                .map { it.id }
                .toSet()
        return ReplaceUi(
            available = true,
            allOff = override.all,
            rules =
                document.ordered
                    .filter { it.id in inScope }
                    .map { ReplaceRuleUi(it.id, it.title, it.group.trim(), on = it.id !in override.disabledRuleIds) },
        )
    }

    /** Runs this title's rules again ([off] false) or reads it as the source wrote it. */
    suspend fun setAllOff(
        series: SeriesRef,
        off: Boolean,
    ) {
        val now = clock.now().toEpochMilliseconds()
        rules.update { it.setTitleAll(series.sourceId, series.mangaId, off, now) }
    }

    /** Switches one rule off ([off] true) or on for this title. */
    suspend fun setRuleOff(
        series: SeriesRef,
        ruleId: String,
        off: Boolean,
    ) {
        val now = clock.now().toEpochMilliseconds()
        rules.update { it.setTitleRuleDisabled(series.sourceId, series.mangaId, ruleId, off, now) }
    }

    private companion object {
        const val KEEP = 4
        const val SEPARATOR = "\u0002"
    }
}
