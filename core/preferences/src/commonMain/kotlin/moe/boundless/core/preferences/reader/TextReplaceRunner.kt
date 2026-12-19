package moe.boundless.core.preferences.reader

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.reader.replace.TextReplaceEngine
import moe.boundless.core.model.reader.replace.TextReplaceResult
import moe.boundless.core.model.reader.replace.TextReplaceRule
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * Runs the text replacement rules on a worker with a wall clock limit. The engine stops a pattern that runs long wherever the
 * regular expression reads through the text it is given, but the Android engine reads a copy in native code and cannot be
 * stopped, so a pass with a regular expression in it is also abandoned from here once its budget is spent: the reader gets the
 * original text, the rule that was running is flagged to be skipped from then on, and the worker is left to finish alone.
 */
public class TextReplaceRunner(
    private val rules: TextReplaceRules,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
) {
    private val abandoned = CoroutineScope(SupervisorJob() + dispatchers.io)

    private class Progress {
        @Volatile
        var step: Int = 0
    }

    /** The text of a chapter of [mangaId] from [sourceId] as the reader shows it. */
    public suspend fun content(
        text: String,
        sourceId: String,
        mangaId: String,
    ): String = shown(text, sourceId, mangaId, isTitle = false)

    /** The chapter name as the reader shows it; the name itself when no rule changes it or the result would be blank. */
    public suspend fun title(
        name: String,
        sourceId: String,
        mangaId: String,
    ): String = shown(name, sourceId, mangaId, isTitle = true).trim().ifEmpty { name }

    /** What [rule] alone does to [sample], for the editor, within the preview budget. The result is not stored. */
    public suspend fun preview(
        sample: String,
        rule: TextReplaceRule,
    ): TextReplaceResult = run(sample, listOf(rule), TextReplaceEngine.PREVIEW_BUDGET)

    private suspend fun shown(
        text: String,
        sourceId: String,
        mangaId: String,
        isTitle: Boolean,
    ): String {
        if (text.isEmpty()) return text
        val document = rules.document.first()
        val selected = TextReplaceEngine.select(document.rules, sourceId, mangaId, isTitle, document.titles)
        if (selected.isEmpty()) return text
        val result = run(text, selected, TextReplaceEngine.BUDGET)
        if (result.timedOutRuleIds.isNotEmpty()) {
            val at = clock.now().toEpochMilliseconds()
            rules.update { it.markFailing(result.timedOutRuleIds, at) }
        }
        return result.text
    }

    private suspend fun run(
        text: String,
        selected: List<TextReplaceRule>,
        budget: Duration,
    ): TextReplaceResult {
        // Plain text rules cannot backtrack, so the pass always ends and may run in the caller's own coroutine.
        if (selected.none { it.isRegex }) return withContext(dispatchers.default) { TextReplaceEngine.apply(text, selected, budget) }
        val progress = Progress()
        val done = CompletableDeferred<TextReplaceResult>()
        abandoned.launch {
            @Suppress("TooGenericExceptionCaught")
            val result =
                try {
                    TextReplaceEngine.apply(text, selected, budget) { progress.step = it }
                } catch (failure: Throwable) {
                    TextReplaceResult(text)
                }
            done.complete(result)
        }
        return withTimeoutOrNull(budget + GRACE) { done.await() }
            ?: TextReplaceResult(text, timedOutRuleIds = listOf(selected[progress.step.coerceIn(selected.indices)].id))
    }

    private companion object {
        val GRACE: Duration = Duration.parse("PT0.5S")
    }
}
