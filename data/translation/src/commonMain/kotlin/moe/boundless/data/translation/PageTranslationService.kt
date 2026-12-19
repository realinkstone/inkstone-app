package moe.boundless.data.translation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.Bubble
import moe.boundless.core.model.translation.BubbleGrouper
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.PageTranslation
import moe.boundless.core.model.translation.RecognitionResult
import moe.boundless.core.model.translation.TextCase
import moe.boundless.core.model.translation.TextUnits
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.core.model.translation.TranslationLanguages
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.core.preferences.TranslationPreferences

/** Where a page stands in the queue. */
public enum class PageStatus { Idle, Queued, Working, Done, Failed }

/** What the service knows about one page. */
public data class PageEntry(
    val status: PageStatus = PageStatus.Idle,
    val result: PageTranslation? = null,
    val error: TranslationException? = null,
)

/**
 * Reads a page's speech bubbles and translates them, entirely on the device (the Flutter `PageTranslationService`). One page at a time
 * (the recognizer is heavy), in the order asked, with an urgent request jumping the queue. Results are kept in memory for the pages on
 * screen and on disk through [TranslationCache].
 *
 * A request carries an owner, the view showing the page: when the last owner lets go, a page still waiting in the queue is dropped.
 */
public class PageTranslationService(
    private val recognizer: PageTextRecognizer,
    private val translator: OfflineTranslator,
    private val cache: TranslationCache,
    private val preferences: TranslationPreferences,
    private val catalog: TranslationCatalog,
    private val device: DeviceLanguage,
    private val errorLog: ErrorLog,
    dispatchers: DispatcherProvider,
) {
    private class Job(
        val ref: ImageRef,
        val seriesKey: String?,
        val rtl: Boolean,
    )

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val lock = Mutex()
    private val state = MutableStateFlow<Map<String, PageEntry>>(emptyMap())
    private val owners = HashMap<String, MutableSet<String>>()
    private val jobs = HashMap<String, Job>()
    private val queue = ArrayDeque<Job>()
    private val waiting = HashMap<String, CompletableDeferred<PageTranslation?>>()
    private val flavors = HashMap<String, String>()
    private var draining = false

    /** Every page the service has been asked about, now and after each change. */
    public val entries: StateFlow<Map<String, PageEntry>> = state.asStateFlow()

    /**
     * Asks for the page at [ref] to be translated and completes with the result, or null when the request was dropped, there was no text,
     * or it failed (see the page's entry for the error). [owner] is the view showing the page.
     */
    public suspend fun request(
        ref: ImageRef,
        owner: String,
        seriesKey: String? = null,
        rtl: Boolean = false,
        urgent: Boolean = false,
    ): PageTranslation? {
        val flavor = flavorOf(preferences.current())
        val pending: CompletableDeferred<PageTranslation?>
        lock.withLock {
            val url = ref.url
            owners.getOrPut(url) { HashSet() }.add(owner)
            val held = state.value[url]?.result
            if (held != null && flavors[url] == flavor) return held
            val existing = waiting[url]
            if (existing != null) {
                val job = jobs[url]
                if (urgent && job != null && queue.remove(job)) queue.addFirst(job)
                pending = existing
            } else {
                val job = Job(ref, seriesKey, rtl)
                pending = CompletableDeferred()
                waiting[url] = pending
                jobs[url] = job
                set(url, PageEntry(PageStatus.Queued))
                if (urgent) queue.addFirst(job) else queue.addLast(job)
                scope.launch { drain() }
            }
        }
        return pending.await()
    }

    /** [owner] no longer shows [url]; a page nobody shows is dropped from the queue. */
    public suspend fun release(
        url: String,
        owner: String,
    ) {
        lock.withLock {
            val set = owners[url] ?: return
            set.remove(owner)
            if (set.isNotEmpty()) return
            owners.remove(url)
            val job = jobs[url]
            if (job != null && queue.remove(job)) {
                jobs.remove(url)
                state.value = state.value - url
                waiting.remove(url)?.complete(null)
            }
        }
    }

    /** The result for [url] when it was made for the settings that hold now. */
    public suspend fun resultFor(url: String): PageTranslation? {
        val flavor = flavorOf(preferences.current())
        return lock.withLock { state.value[url]?.result?.takeIf { flavors[url] == flavor } }
    }

    /** Forgets what the service holds in memory for [url], so the next request reads it again, in the current target language. */
    public suspend fun forget(url: String) {
        lock.withLock {
            flavors.remove(url)
            val entry = state.value[url] ?: return
            state.value =
                if (entry.status == PageStatus.Done ||
                    entry.status == PageStatus.Failed
                ) {
                    state.value - url
                } else {
                    state.value + (url to entry.copy(result = null, error = null))
                }
        }
    }

    /** Forgets every page, after the target language changes. */
    public suspend fun forgetAll() {
        lock.withLock {
            flavors.clear()
            state.value = state.value.filterValues { it.status != PageStatus.Done && it.status != PageStatus.Failed }
        }
    }

    private fun flavorOf(settings: TranslationSettings): String = "${settings.resolvedTarget(catalog, device)}|${settings.source}"

    // Replaces one entry; callers hold the lock.
    private fun set(
        url: String,
        entry: PageEntry,
    ) {
        state.value = state.value + (url to entry)
    }

    private suspend fun drain() {
        lock.withLock {
            if (draining) return
            draining = true
        }
        try {
            while (true) {
                val job =
                    lock.withLock {
                        // Empty and done in one step, so a page queued a moment later finds draining false and starts its own run.
                        val next = queue.removeFirstOrNull()
                        if (next == null) {
                            draining = false
                            return@withLock null
                        }
                        set(next.ref.url, PageEntry(PageStatus.Working))
                        next
                    } ?: return
                finish(job)
            }
        } catch (e: Throwable) {
            lock.withLock { draining = false }
            throw e
        }
    }

    private suspend fun finish(job: Job) {
        val url = job.ref.url
        var result: PageTranslation? = null
        var error: TranslationException? = null
        try {
            val settings = preferences.current()
            result = run(job, settings)
        } catch (e: TranslationException) {
            error = e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            errorLog.record("Page translation failed: ${e.message ?: e}", LogLevel.Warning)
            error = TranslationException("failed", "Could not translate this page.")
        }
        val flavor = flavorOf(preferences.current())
        lock.withLock {
            if (result != null) {
                flavors[url] = flavor
                set(url, PageEntry(PageStatus.Done, result))
                trimResults()
            } else {
                set(url, if (error != null) PageEntry(PageStatus.Failed, error = error) else PageEntry(PageStatus.Done))
            }
            jobs.remove(url)
            waiting.remove(url)?.complete(result)
        }
    }

    // A long strip would otherwise keep every page it has ever shown.
    private fun trimResults() {
        val withResults = state.value.filterValues { it.result != null }
        var excess = withResults.size - KEPT_RESULTS
        if (excess <= 0) return
        var next = state.value
        for (url in withResults.keys) {
            if (excess <= 0) break
            if (owners[url]?.isNotEmpty() == true) continue
            next = next - url
            flavors.remove(url)
            excess--
        }
        state.value = next
    }

    private suspend fun run(
        job: Job,
        settings: TranslationSettings,
    ): PageTranslation? {
        val target = settings.resolvedTarget(catalog, device)
        val key = TranslationCache.pageKey(job.ref)
        val sourcePref = settings.source
        cache.readTranslation(key, target, sourcePref)?.let { return it }

        val read = recognize(job, key, settings)
        val bubbles = BubbleGrouper.group(read, rtl = job.rtl)
        val aspect = read.width.toDouble() / read.height
        if (bubbles.isEmpty()) {
            val empty = PageTranslation("", target, aspect, emptyList(), emptyList(), read.width, read.height)
            cache.writeTranslation(key, empty, sourcePref)
            return empty
        }

        val source = sourceLanguage(read.script, bubbles, job, settings)
        if (source == target) {
            throw TranslationException("same_language", "This page is already in ${catalog.label(target)}.")
        }
        val missing = TranslationLanguages.packsFor(source, target) - translator.downloadedLanguages()
        if (missing.isNotEmpty()) {
            throw TranslationException(
                "model_missing",
                "Language packs are needed: ${missing.joinToString(", ") { catalog.label(it) }}.",
                languages = missing.sorted(),
            )
        }

        val unique = ArrayList<String>()
        val index = HashMap<String, Int>()
        for (b in bubbles) {
            index.getOrPut(b.text) {
                unique.add(b.text)
                unique.size - 1
            }
        }
        val out = translator.translate(source, target, unique.map { TextCase.calmShouting(it, source) })
        val translated =
            bubbles.map { b ->
                val i = index.getValue(b.text)
                if (i < out.size) out[i].trim() else ""
            }
        val result = PageTranslation(source, target, aspect, bubbles, translated, read.width, read.height)
        cache.writeTranslation(key, result, sourcePref)
        return result
    }

    private suspend fun recognize(
        job: Job,
        key: String,
        settings: TranslationSettings,
    ): RecognitionResult {
        val preferred = if (settings.source == TranslationSettings.AUTO) null else TranslationLanguages.ocrScriptFor(settings.source)
        val hint = if (preferred == null && job.seriesKey != null) cache.readHint(job.seriesKey)?.script else null
        val first = preferred ?: hint
        val reads = HashMap<OcrScript, RecognitionResult>()

        suspend fun read(script: OcrScript): RecognitionResult {
            reads[script]?.let { return it }
            val cached = cache.readRecognition(key, script)
            val result = cached ?: recognizer.recognize(job.ref, script)
            if (cached == null) cache.writeRecognition(key, result)
            reads[script] = result
            return result
        }

        if (preferred != null) return read(preferred)
        if (first != null) {
            // The series says what it is written in; trust that unless the page has hardly any of that script.
            val result = read(first)
            // Han characters count as Japanese, so a Japanese hint also wants some kana before it rules out Chinese.
            val sure = first != OcrScript.Japanese || TextUnits.pageHasKana(result)
            if (sure && TextUnits.scriptScore(result, first) >= HINT_TRUST) return result
        }

        // Nothing says what the page is written in: read it every way, the likely ones first, and keep the reading that found the most of
        // its own script. A reading that clearly found its own script ends the search.
        val order = OcrScript.entries.filter { it != first && it != OcrScript.Chinese } + OcrScript.Chinese
        var best: RecognitionResult? = first?.let { reads[it] }
        var bestScore = if (first == null) -1 else TextUnits.scriptScore(best!!, first)
        for (candidate in order) {
            val result = read(candidate)
            val score = TextUnits.scriptScore(result, candidate)
            if (score > bestScore) {
                best = result
                bestScore = score
            }
            if (candidate != OcrScript.Chinese && score >= CLEAR_EVIDENCE &&
                (candidate != OcrScript.Japanese || TextUnits.pageHasKana(result))
            ) {
                break
            }
        }
        var winner = best!!
        // Han characters read as Japanese or Chinese; without kana it is Chinese.
        if (winner.script == OcrScript.Japanese && !TextUnits.pageHasKana(winner)) winner = read(OcrScript.Chinese)
        if (job.seriesKey != null && bestScore >= HINT_WRITE_SCORE) cache.writeHint(job.seriesKey, winner.script)
        return winner
    }

    private suspend fun sourceLanguage(
        script: OcrScript,
        bubbles: List<Bubble>,
        job: Job,
        settings: TranslationSettings,
    ): String {
        if (settings.source != TranslationSettings.AUTO) return settings.source
        return when (script) {
            OcrScript.Japanese -> {
                "ja"
            }

            OcrScript.Korean -> {
                "ko"
            }

            OcrScript.Chinese -> {
                "zh"
            }

            OcrScript.Latin -> {
                val sample = bubbles.joinToString(" ") { it.text }
                val code = recognizer.identify(if (sample.length > SAMPLE_CHARS) sample.substring(0, SAMPLE_CHARS) else sample)
                if (code != null && TranslationLanguages.ocrScriptFor(code) == OcrScript.Latin) {
                    if (job.seriesKey != null) cache.writeHint(job.seriesKey, OcrScript.Latin, language = code)
                    code
                } else {
                    // A page too short to tell leans on what the series was read as.
                    val lean = job.seriesKey?.let { cache.readHint(it) }?.language
                    if (lean != null && TranslationLanguages.ocrScriptFor(lean) == OcrScript.Latin) lean else "en"
                }
            }
        }
    }

    private companion object {
        /** How many finished pages stay in memory. */
        const val KEPT_RESULTS = 80

        /** Characters of its own script a reading needs before a series hint is trusted without checking the other scripts. */
        const val HINT_TRUST = 3

        /** Characters of its own script that settle a reading without trying the scripts after it. */
        const val CLEAR_EVIDENCE = 12

        const val HINT_WRITE_SCORE = 6
        const val SAMPLE_CHARS = 600
    }
}
