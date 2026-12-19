package moe.boundless.desktop.ui.tabs

import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult
import moe.boundless.desktop.ui.browse.BrowseWorld
import kotlin.test.assertTrue

/** Saves title [id] of the first source with [known] chapters and then sees [seen] of them, so it gains the difference as new ones. */
internal fun BrowseWorld.saveWithNew(
    id: String,
    known: Int,
    seen: Int,
) {
    val series = SeriesRef("alpha", id)
    runBlocking {
        val library = koin.get<LibraryRepository>()
        library.add(NewLibraryEntry(series, "Alpha Scans", "Series ${id.removePrefix("m")}", knownChapterCount = known))
        val now = System.currentTimeMillis()
        library.applyObservations(listOf(ChapterObservation(series, seen, now, estimate = null)), now)
    }
}

/** Writes down that chapter [chapter] of title [id] was read, the way the reader does. */
internal fun BrowseWorld.read(
    id: String,
    chapter: Int,
) {
    val result =
        runBlocking {
            koin.get<ReadingRecorder>().record(
                ReadingSession(
                    series = SeriesRef("alpha", id),
                    chapterId = "c$chapter",
                    sourceLabel = "Alpha Scans",
                    title = "Series ${id.removePrefix("m")}",
                    chapterLabel = "Chapter $chapter",
                    chapterIndex = chapter - 1,
                    chapterNumber = chapter.toDouble(),
                    progressFraction = 0.5,
                    isNovel = false,
                    coverUrl = null,
                    sourceAlwaysIncognito = false,
                ),
            )
        }
    assertTrue(result is Outcome.Success<*> && result.value == RecordResult.Recorded, "the read is written down: $result")
}
