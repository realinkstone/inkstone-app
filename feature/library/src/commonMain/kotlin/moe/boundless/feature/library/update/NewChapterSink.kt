package moe.boundless.feature.library.update

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.sources.runtime.SourceRuntime

/** Told, once a check has saved its results, which titles gained chapters. */
internal fun interface NewChapterSink {
    suspend fun arrived(arrivals: List<NewChapterArrival>)
}

internal object NoNewChapterSink : NewChapterSink {
    override suspend fun arrived(arrivals: List<NewChapterArrival>) = Unit
}

/**
 * Auto-Download New Chapters (the Flutter update checker's block): for each title that gained chapters, the newest ones, as
 * many as it gained, are queued as background downloads. The chapter list is read again because the check reduces it to counts. A
 * title whose source does not answer is left for the next check.
 */
internal class DownloadNewChapters(
    private val queue: DownloadQueue,
    private val runtime: SourceRuntime,
    private val preferences: DownloadPreferences,
    private val errorLog: ErrorLog,
) : NewChapterSink {
    override suspend fun arrived(arrivals: List<NewChapterArrival>) {
        if (arrivals.isEmpty() || !preferences.settings.first().autoDownloadNewChapters) return
        for (arrival in arrivals) {
            val client = (runtime.clientFor(arrival.series.sourceId) as? Outcome.Success)?.value ?: continue
            val chapters =
                when (val listed = client.chapters(arrival.series.mangaId)) {
                    is Outcome.Success -> {
                        listed.value
                    }

                    is Outcome.Failure -> {
                        errorLog.record(
                            "Auto-download could not list ${arrival.title}: ${listed.error.message}",
                            LogLevel.Warning,
                            source = arrival.series.sourceId,
                        )
                        continue
                    }
                }
            val requests =
                newestOf(chapters, arrival.delta).map { (index, chapter) ->
                    DownloadRequest(ChapterRef(arrival.series, chapter.id), arrival.title, chapter.labelAt(index))
                }
            if (requests.isNotEmpty()) queue.autoDownload(requests, fromLibraryUpdate = true)
        }
    }
}

/**
 * The [count] newest of [chapters] with their place in the source's list: by release time when every chapter has one, else by number
 * when the numbers tell chapters apart, else from the end of the source's own order that holds the newest (the head, unless its
 * numbers rise).
 */
internal fun newestOf(
    chapters: List<SourceChapter>,
    count: Int,
): List<Pair<Int, SourceChapter>> {
    val placed = chapters.withIndex().map { it.index to it.value }
    val n = count.coerceIn(0, placed.size)
    return when {
        placed.all { it.second.timeEpochMillis != null } -> {
            placed.sortedByDescending { it.second.timeEpochMillis }.take(n).reversed()
        }

        placed.map { it.second.number }.distinct().size == placed.size -> {
            placed.sortedBy { it.second.number }.takeLast(n)
        }

        placed.isNotEmpty() && placed.first().second.number < placed.last().second.number -> {
            placed.takeLast(n)
        }

        else -> {
            placed.take(n).reversed()
        }
    }
}
