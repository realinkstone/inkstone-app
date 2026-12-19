package moe.boundless.data.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.translation.ChapterTranslation
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.TextUnits
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.core.model.translation.TranslationLanguages
import moe.boundless.core.preferences.TranslationPreferences
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What is known about a chapter's translation right now. */
public enum class ChapterStatus { Queued, Detecting, Working, Ready, SameLanguage, NeedsPacks, UnknownLanguage, Failed }

/** One chapter's progress. */
public data class ChapterTranslationState(
    val status: ChapterStatus,
    /** Translation units finished. */
    val done: Int = 0,
    /** Translation units in the chapter, 0 until it is planned. */
    val total: Int = 0,
    /** The detected or chosen source language code, empty until known. */
    val source: String = "",
    val target: String = "",
    /**
     * The translated paragraphs, one per input paragraph, only when [status] is [ChapterStatus.Ready].
     * A chapter with nothing to translate is ready too, with its own text.
     */
    val result: List<String>? = null,
    /** The language codes to download, only when [status] is [ChapterStatus.NeedsPacks]. */
    val missingPacks: List<String> = emptyList(),
    /** Why it failed, in plain English, only when [status] is [ChapterStatus.Failed]. */
    val message: String = "",
    /** The chapter so far while [status] is [ChapterStatus.Working]: translated paragraphs where done, the original text elsewhere. */
    val partial: List<String>? = null,
) {
    /** How far along, 0 to 1. */
    val fraction: Double get() = if (total <= 0) 0.0 else (done.toDouble() / total).coerceIn(0.0, 1.0)

    /** Whether nothing more will happen to this job. */
    val isFinished: Boolean
        get() =
            when (status) {
                ChapterStatus.Ready,
                ChapterStatus.SameLanguage,
                ChapterStatus.NeedsPacks,
                ChapterStatus.UnknownLanguage,
                ChapterStatus.Failed,
                -> true

                else -> false
            }
}

/** A few lines translated for a selection. */
public data class LinesTranslation(
    val source: String,
    val target: String,
    val lines: List<String>,
)

/** One chapter on its way through [TextTranslationService]. */
public class ChapterTranslationJob internal constructor(
    internal val paragraphs: List<String>,
    internal val seriesKey: String,
    private val onCancel: (ChapterTranslationJob) -> Unit,
) {
    private val mutable = MutableStateFlow(ChapterTranslationState(ChapterStatus.Queued))
    private val finished = CompletableDeferred<ChapterTranslationState>()
    private var cancelledFlag = false

    /** The state now and after each step. */
    public val state: StateFlow<ChapterTranslationState> = mutable.asStateFlow()

    /** Whether [cancel] was called. */
    public val cancelled: Boolean get() = cancelledFlag

    /** Completes with the final state; a cancelled job completes with the last state it published. */
    public suspend fun await(): ChapterTranslationState = finished.await()

    /** Takes the job off the queue, or stops it before its next batch. A job that has finished is left alone. */
    public fun cancel() {
        if (cancelledFlag || finished.isCompleted) return
        cancelledFlag = true
        onCancel(this)
    }

    internal fun publish(next: ChapterTranslationState) {
        mutable.value = next
    }

    internal fun complete() {
        finished.complete(mutable.value)
    }

    internal fun throwIfCancelled() {
        if (cancelledFlag) throw JobCancelled()
    }

    internal class JobCancelled : Exception()
}

/**
 * Translates novel chapters entirely on the device (the Flutter `TextTranslationService`): one chapter at a time, in the order asked with
 * an urgent one jumping the queue, a chapter's text cut into units, sent to the translator in batches and put back together as one string
 * per paragraph. Results are kept on disk through [TranslationCache] so a chapter opens translated the second time and an interrupted one
 * carries on.
 */
public class TextTranslationService(
    private val translator: OfflineTranslator,
    private val identifier: LanguageIdentifier,
    private val cache: TranslationCache,
    private val preferences: TranslationPreferences,
    private val catalog: TranslationCatalog,
    private val device: DeviceLanguage,
    private val errorLog: ErrorLog,
    dispatchers: DispatcherProvider,
    private val batchTimeout: Duration = BATCH_TIMEOUT,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val lock = Mutex()
    private val queue = ArrayDeque<ChapterTranslationJob>()
    private var draining = false

    /** Translated units by `source|target|text`, least recently used first, so a line that comes back is translated once. */
    private val memory = LinkedHashMap<String, String>()

    /**
     * Queues [paragraphs] to be translated. An urgent job (the chapter being read) goes ahead of the others, a prefetch goes to the back.
     * [seriesKey] is the source id and title id joined with a colon, or empty.
     */
    public fun translate(
        paragraphs: List<String>,
        seriesKey: String,
        urgent: Boolean = true,
    ): ChapterTranslationJob {
        val job = ChapterTranslationJob(paragraphs.toList(), seriesKey, ::cancelQueued)
        scope.launch {
            lock.withLock { if (urgent) queue.addFirst(job) else queue.addLast(job) }
            drain()
        }
        return job
    }

    private fun cancelQueued(job: ChapterTranslationJob) {
        scope.launch { lock.withLock { if (queue.remove(job)) job.complete() } }
    }

    /** Forgets every remembered line, after the saved translations are cleared. */
    public fun forgetAll() {
        memory.clear()
    }

    private suspend fun drain() {
        lock.withLock {
            if (draining) return
            draining = true
        }
        try {
            while (true) {
                val job = lock.withLock { queue.removeFirstOrNull() } ?: break
                try {
                    job.publish(process(job))
                } catch (_: ChapterTranslationJob.JobCancelled) {
                    // The job completes with the last state it published.
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    job.publish(failed(job.state.value, e))
                }
                job.complete()
            }
        } finally {
            lock.withLock { draining = false }
        }
    }

    private fun recall(
        source: String,
        target: String,
        text: String,
    ): String? {
        val key = "$source|$target|$text"
        val held = memory.remove(key)
        if (held != null) memory[key] = held
        return held
    }

    private fun remember(
        source: String,
        target: String,
        text: String,
        result: String,
    ) {
        val key = "$source|$target|$text"
        memory.remove(key)
        memory[key] = result
        while (memory.size > MEMORY_ENTRIES) memory.remove(memory.keys.first())
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private suspend fun process(job: ChapterTranslationJob): ChapterTranslationState {
        val paragraphs = job.paragraphs
        val settings = preferences.current()
        job.throwIfCancelled()
        val target = settings.resolvedTarget(catalog, device)
        val sourcePref = settings.novelSource
        val key = TranslationCache.textKey(paragraphs)
        val hashes = paragraphs.map(TranslationCache::paragraphHash)

        var saved = cache.readChapter(key, target, sourcePref)
        job.throwIfCancelled()
        if (saved != null && (saved.targetLanguage != target || saved.paragraphHashes != hashes)) saved = null

        val resolved: String
        if (sourcePref != AUTO) {
            resolved = sourcePref
        } else if (saved != null && saved.sourceLanguage.isNotEmpty()) {
            resolved = saved.sourceLanguage
        } else {
            val hint = if (job.seriesKey.isEmpty()) null else catalog.translatorCodeFor(cache.readLanguageHint(job.seriesKey))
            job.throwIfCancelled()
            if (hint != null) {
                resolved = hint
            } else {
                val samples = TextUnits.languageSamples(paragraphs)
                // No letters anywhere: nothing to translate, whatever it is written in.
                if (samples.isEmpty()) return ready(target, "", paragraphs, 0)
                job.publish(ChapterTranslationState(ChapterStatus.Detecting, target = target))
                val detected = detect(job, samples) ?: return ChapterTranslationState(ChapterStatus.UnknownLanguage, target = target)
                if (job.seriesKey.isNotEmpty()) cache.writeLanguageHint(job.seriesKey, detected)
                resolved = detected
            }
        }
        val source = resolved
        if (source == target) return ChapterTranslationState(ChapterStatus.SameLanguage, source = source, target = target)

        val plan = TextUnits.plan(paragraphs, source = source, target = target)
        val total = plan.units.size
        if (total == 0) return ready(target, source, paragraphs, 0)

        if (saved != null && (saved.sourceLanguage != source || saved.units.size != total)) saved = null
        val outputs: MutableList<String?> = saved?.units?.toMutableList() ?: MutableList(total) { null }
        if (saved != null && saved.isComplete) return ready(target, source, plan.assemble(paragraphs, outputs), total)

        for (i in 0 until total) {
            if (outputs[i] == null) outputs[i] = recall(source, target, plan.units[i])
        }
        val pending = (0 until total).filter { outputs[it] == null }

        if (pending.isNotEmpty()) {
            val missing = TranslationLanguages.packsFor(source, target) - translator.downloadedLanguages()
            job.throwIfCancelled()
            if (missing.isNotEmpty()) return needsPacks(source, target, missing, done = total - pending.size, total = total)
        }

        var done = total - pending.size

        fun working() =
            ChapterTranslationState(ChapterStatus.Working, done, total, source, target, partial = plan.assemble(paragraphs, outputs))
        job.publish(working())

        suspend fun persist() {
            cache.writeChapter(key, ChapterTranslation(source, target, hashes, outputs.toList()), sourcePref)
        }

        var dirty = total - pending.size > (saved?.doneCount ?: 0)
        var batches = 0
        var cursor = 0
        try {
            while (cursor < pending.size) {
                job.throwIfCancelled()
                val batch = ArrayList<Int>()
                var chars = 0
                while (cursor < pending.size && batch.size < BATCH_MAX_UNITS) {
                    val length = plan.units[pending[cursor]].length
                    if (batch.isNotEmpty() && chars + length > BATCH_MAX_CHARS) break
                    batch.add(pending[cursor++])
                    chars += length
                }
                val texts = batch.map { plan.units[it] }
                val out = translateBatch(job, source, target, texts)
                for (k in batch.indices) {
                    val text = TextUnits.collapseSpaces(out[k])
                    outputs[batch[k]] = text
                    if (text.isNotEmpty()) remember(source, target, texts[k], text)
                }
                done += batch.size
                dirty = true
                job.publish(working())
                if (++batches % PERSIST_EVERY_BATCHES == 0) {
                    persist()
                    dirty = false
                }
            }
            job.throwIfCancelled()
        } catch (e: ChapterTranslationJob.JobCancelled) {
            if (dirty) persist()
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (dirty) persist()
            return afterFailure(e, working())
        }

        val result = plan.assemble(paragraphs, outputs)
        persist()
        return ready(target, source, result, total)
    }

    private fun ready(
        target: String,
        source: String,
        result: List<String>,
        total: Int,
    ) = ChapterTranslationState(ChapterStatus.Ready, total, total, source, target, result = result)

    private fun needsPacks(
        source: String,
        target: String,
        packs: Collection<String>,
        done: Int = 0,
        total: Int = 0,
    ) = ChapterTranslationState(ChapterStatus.NeedsPacks, done, total, source, target, missingPacks = packs.toSet().sorted())

    // The language of the chapter by a vote of the samples, or null when no sample gave a language the translator knows.
    private suspend fun detect(
        job: ChapterTranslationJob,
        samples: List<String>,
    ): String? {
        val votes = LinkedHashMap<String, Int>()
        for (sample in samples) {
            val code = catalog.translatorCodeFor(identifier.identify(sample))
            job.throwIfCancelled()
            if (code != null) votes[code] = (votes[code] ?: 0) + 1
        }
        if (votes.isEmpty()) return null
        // On a tie the code heard first wins, which is the middle of the chapter.
        var best = votes.keys.first()
        for ((code, count) in votes) if (count > votes.getValue(best)) best = code
        return if (best == "zh" && TextUnits.hasKana(samples.joinToString(" "))) "ja" else best
    }

    // One call to the translator, tried twice. A pack that went missing is not retried: it is for the reader to download.
    private suspend fun translateBatch(
        job: ChapterTranslationJob,
        source: String,
        target: String,
        texts: List<String>,
    ): List<String> {
        var attempt = 0
        while (true) {
            try {
                val out = withTimeoutOrNull(batchTimeout) { translator.translate(source, target, texts) } ?: throw BatchTimeout()
                if (out.size != texts.size) error("The translator returned ${out.size} results for ${texts.size} texts.")
                return out
            } catch (e: TranslationException) {
                if (e.code == "model_missing" || attempt > 0) throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt > 0) throw e
            }
            attempt++
            job.throwIfCancelled()
        }
    }

    private class BatchTimeout : Exception()

    // What a batch that could not be translated means: packs to download if any are missing (a pack deleted mid run, or the translator
    // saying so), otherwise a failure.
    private suspend fun afterFailure(
        error: Exception,
        base: ChapterTranslationState,
    ): ChapterTranslationState {
        val missing =
            runCatching {
                TranslationLanguages.packsFor(
                    base.source,
                    base.target,
                ) - translator.downloadedLanguages()
            }.getOrDefault(emptySet())
        val fromError = if (error is TranslationException && error.code == "model_missing") error.languages else emptyList()
        val packs = missing + fromError
        if (packs.isNotEmpty()) return needsPacks(base.source, base.target, packs, done = base.done, total = base.total)
        return failed(base, error)
    }

    private fun failed(
        base: ChapterTranslationState,
        error: Exception,
    ): ChapterTranslationState {
        val message: String
        if (error is TranslationException) {
            message = error.message
            if (error.detail != null) errorLog.record("Chapter translation failed: ${error.message}\n${error.detail}", LogLevel.Warning)
        } else {
            errorLog.record("Chapter translation failed: ${error.message ?: error}", LogLevel.Warning)
            message = if (error is BatchTimeout) "Translating this chapter took too long." else "Could not translate this chapter."
        }
        return ChapterTranslationState(ChapterStatus.Failed, base.done, base.total, base.source, base.target, message = message)
    }

    /**
     * Translates a few lines of text, for a selection: no planning and no cache. [source] is the language the lines are in when known;
     * otherwise it is the Novel Language setting, and failing that it is worked out from the lines, or, for a few words too short to tell,
     * from the language already found for the series [seriesKey]. Throws a [TranslationException]: `model_missing` (with the packs to
     * download), `same_language`, or `failed`.
     */
    public suspend fun translateLines(
        lines: List<String>,
        source: String? = null,
        seriesKey: String? = null,
    ): LinesTranslation {
        if (lines.sumOf { it.length } > SELECTION_MAX_CHARS) {
            throw TranslationException("failed", "That is too much text to translate at once. Select less.")
        }
        val settings = preferences.current()
        val target = settings.resolvedTarget(catalog, device)
        val from = linesSource(lines, source, seriesKey, settings.novelSource)
        if (from == target) throw TranslationException("same_language", "This text is already in ${catalog.label(target)}.")
        val missing = TranslationLanguages.packsFor(from, target) - translator.downloadedLanguages()
        if (missing.isNotEmpty()) {
            throw TranslationException(
                "model_missing",
                "Language packs are needed: ${missing.joinToString(", ") { catalog.label(it) }}.",
                languages = missing.sorted(),
            )
        }
        val send = lines.filter { it.isNotBlank() }.map(TextUnits::collapseSpaces)
        if (send.isEmpty()) return LinesTranslation(from, target, lines)
        val out =
            try {
                withTimeoutOrNull(batchTimeout) { translator.translate(from, target, send) } ?: throw BatchTimeout()
            } catch (e: TranslationException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorLog.record("Text translation failed: ${e.message ?: e}", LogLevel.Warning)
                throw TranslationException(
                    "failed",
                    if (e is BatchTimeout) "Translating took too long." else "Could not translate this text.",
                )
            }
        if (out.size != send.size) throw TranslationException("failed", "Could not translate this text.")
        var next = 0
        val translated =
            lines.map { line ->
                if (line.isBlank()) {
                    ""
                } else {
                    val text = TextUnits.collapseSpaces(out[next++])
                    text.ifEmpty { TextUnits.collapseSpaces(line) }
                }
            }
        return LinesTranslation(from, target, translated)
    }

    private suspend fun linesSource(
        lines: List<String>,
        given: String?,
        seriesKey: String?,
        novelSource: String,
    ): String {
        if (!given.isNullOrEmpty()) {
            catalog.translatorCodeFor(given)?.let { return it }
        } else if (novelSource != AUTO) {
            return novelSource
        } else {
            val text = TextUnits.collapseSpaces(lines.joinToString(" "))
            var code: String? = null
            if (TextUnits.letterCount(text) >= MIN_IDENTIFY_LETTERS) {
                code =
                    catalog.translatorCodeFor(
                        identifier.identify(
                            if (text.length >
                                SAMPLE_CHARS
                            ) {
                                text.substring(0, SAMPLE_CHARS)
                            } else {
                                text
                            },
                        ),
                    )
                if (code == "zh" && TextUnits.hasKana(text)) code = "ja"
            }
            // A word or two says little; the book itself already said what it is.
            if (code == null && !seriesKey.isNullOrEmpty()) code = catalog.translatorCodeFor(cache.readLanguageHint(seriesKey))
            if (code != null) return code
        }
        throw TranslationException("failed", "Could not tell what language this is.")
    }

    private companion object {
        const val AUTO = "auto"

        /** The most characters of text one call to the on-device translator carries. */
        const val BATCH_MAX_CHARS = 2500

        /** The most units one call carries. */
        const val BATCH_MAX_UNITS = 24

        /** A chapter's partial result is written to disk after this many batches. */
        const val PERSIST_EVERY_BATCHES = 3

        /** How many translated units stay in memory across chapters. */
        const val MEMORY_ENTRIES = 2000

        /** The most characters a text selection may translate in one go. */
        const val SELECTION_MAX_CHARS = 4000

        const val MIN_IDENTIFY_LETTERS = 8
        const val SAMPLE_CHARS = 600
        val BATCH_TIMEOUT: Duration = 90.seconds
    }
}
