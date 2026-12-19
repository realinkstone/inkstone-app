package moe.boundless.feature.library.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.data.sources.runtime.SourceClient

/** What asking a source about one title came to: what the library should learn from it, or that it did not answer. */
internal sealed interface TitleAnswer {
    class Fetched(
        val observation: ChapterObservation,
    ) : TitleAnswer

    data object Failed : TitleAnswer
}

/** An answer and how long the source took, the engine load included. */
internal class TitleFetch(
    val answer: TitleAnswer,
    val elapsedMs: Long,
)

/**
 * Asks a source for the chapters of one title inside the title's timeout and reduces the list to a [ChapterObservation], so
 * the chapter list is gone before the answer crosses back to the run. It never throws except for cancellation: a source that
 * fails, times out or throws is a [TitleAnswer.Failed].
 */
internal class TitleFetcher(
    private val services: UpdateServices,
) {
    /**
     * Asks for [series] through a fresh `clientFor` of [sourceId], for every title: a client kept from an earlier title may
     * belong to an engine the runtime closed since, and asking again is cheap for an engine that is still loaded. With
     * [announce] set, [onClientLoaded] hears of the client the moment it is ready, before the chapter call starts, so the
     * lane can fill up.
     */
    suspend fun fetch(
        sourceId: String,
        series: SeriesRef,
        announce: Boolean,
        onClientLoaded: suspend () -> Unit,
    ): TitleFetch {
        val began = services.clock.now()
        val answer = ask(sourceId, series, announce, onClientLoaded)
        return TitleFetch(answer, (services.clock.now() - began).inWholeMilliseconds)
    }

    private suspend fun ask(
        sourceId: String,
        series: SeriesRef,
        announce: Boolean,
        onClientLoaded: suspend () -> Unit,
    ): TitleAnswer =
        try {
            withTimeoutOrNull(services.limits.titleTimeout) {
                val client = load(sourceId, announce, onClientLoaded) ?: return@withTimeoutOrNull TitleAnswer.Failed
                when (val listed = client.chapters(series.mangaId)) {
                    is Outcome.Success -> TitleAnswer.Fetched(observationOf(series, listed.value))
                    is Outcome.Failure -> TitleAnswer.Failed
                }
            } ?: TitleAnswer.Failed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            services.errorLog.record(
                "A source stopped a library update check: ${failure.message.orEmpty()}".trim(),
                LogLevel.Warning,
                source = sourceId,
            )
            TitleAnswer.Failed
        }

    private suspend fun load(
        sourceId: String,
        announce: Boolean,
        onClientLoaded: suspend () -> Unit,
    ): SourceClient? =
        when (val loaded = services.runtime.clientFor(sourceId)) {
            is Outcome.Success -> loaded.value.also { if (announce) onClientLoaded() }
            is Outcome.Failure -> null
        }

    // The newest chapter time is taken as the source gave it; the estimate drops what is dated in the future.
    private fun observationOf(
        series: SeriesRef,
        chapters: List<SourceChapter>,
    ): ChapterObservation {
        var latest: Long? = null
        for (chapter in chapters) {
            val time = chapter.timeEpochMillis ?: continue
            if (latest == null || time > latest) latest = time
        }
        return ChapterObservation(
            series = series,
            count = chapters.size,
            latestChapterAtEpochMillis = latest,
            estimate = ReleaseCadence.estimate(chapters, services.clock.now().toEpochMilliseconds()),
        )
    }
}
