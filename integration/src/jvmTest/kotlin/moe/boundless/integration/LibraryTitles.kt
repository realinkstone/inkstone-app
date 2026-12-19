package moe.boundless.integration

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState

/** The three series the library flows save from the site: Berserk with six chapters, Vagabond with two, Monster with one. */
internal object Saved {
    val berserk = SeriesRef(FlowSource.ID, "berserk")
    val vagabond = SeriesRef(FlowSource.ID, "vagabond")
    val monster = SeriesRef(FlowSource.ID, "monster")
}

/** Waits for the chapter list of a series page to be on screen. */
internal suspend fun Screen<SeriesUiState, SeriesEvent>.awaitChapterList() =
    await("the chapters") {
        it.phase == SeriesPhase.Ready &&
            !it.chapters.isLoading &&
            it.chapters.total > 0
    }

/** Puts the site and its source on the graph, the way a reader's installed source stands. */
internal suspend fun RealGraph.installFlowSource(titles: List<FlowTitle> = FlowTitles.standard) {
    FlowSite(titles).serve(network)
    install(FlowSource.published)
}

/**
 * Saves [ref] the way a reader does: opens its page, waits for the chapters and taps the heart. The page then tells the
 * library the chapter total it saw, so the card starts from the same baseline the Library will show.
 */
internal suspend fun RealGraph.saveFromPage(ref: SeriesRef) {
    val page = series(ref)
    page.awaitChapterList()
    page.send(SeriesEvent.ToggleLibrary)
    page.await("the heart to fill") { it.library.inLibrary && !it.library.isBusy }
    page.leave()
}

/** Saves [count] titles of [sourceId] straight into the library, titled `Title 0001` and on, for flows that need many. */
internal suspend fun RealGraph.saveTitles(
    count: Int,
    sourceId: String = "ext",
    rating: ContentRating? = null,
    known: Int? = null,
): List<SeriesRef> =
    (1..count).map { number ->
        val id = "m%04d".format(number)
        val entry = testNewEntry(mangaId = id, sourceId = sourceId, title = "Title %04d".format(number), known = known, rating = rating)
        library.add(entry).ok()
        entry.series
    }
