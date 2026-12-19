package moe.boundless.integration.reader

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.integration.eventually
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * The reading settings over the one stored document: what the Reading screen and the quick sheet write is what an open reader
 * draws, the Incognito Mode row pauses the history of the reader in front, and the one time offer to select text switches Show
 * Actions On Long Tap on in the document.
 */
class ReaderSettingsFlowTest {
    private val series = SeriesRef(ReaderSource.ID, "comic")
    private val comic = SiteTitle("comic", "Comic One", chaptersOf(4, pages = 3))
    private val tale =
        SiteTitle(
            "tale",
            "A Tale",
            listOf(SiteChapter("c1", 1, pages = 0, text = List(8) { "Paragraph $it of the tale." }.joinToString("\n\n"))),
            medium = "novel",
        )

    private suspend fun ReaderGraph.rows(): List<HistoryRecord> = base.history.recordsFor(series)

    @Test
    fun `a setting written by the Reading screen reaches an open comic reader`() =
        readerTest { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c2")
            assertEquals(CacheAhead.Standard, reader.awaitComic().comicSettings.cacheAhead)
            val page = graph.settingsPage(ReadingSettingsKind.Comics)
            page.await("the rows") { it.isLoaded }

            page.send(ReadingSettingsEvent.SetChoice("cacheAhead", "minimal"))
            page.send(ReadingSettingsEvent.SetToggle("showPageNumber", false))

            val shown =
                reader.await(
                    "the settings",
                ) { it.comicSettings.cacheAhead == CacheAhead.Minimal && !it.comicSettings.showPageNumber }
            assertEquals(CacheAhead.Minimal, shown.comicSettings.cacheAhead)
            val stored =
                graph.preferences.settings
                    .first()
                    .comics
            assertEquals(CacheAhead.Minimal, stored.cacheAhead)
            assertFalse(stored.showPageNumber)
        }

    @Test
    fun `a reader that opens after the change draws it from the first state`() =
        readerTest { graph ->
            graph.install(comic)
            val page = graph.settingsPage(ReadingSettingsKind.Comics)
            page.await("the rows") { it.isLoaded }
            page.send(ReadingSettingsEvent.SetChoice("cacheAhead", "generous"))
            eventually("the document to hold it") {
                graph.preferences.settings
                    .first()
                    .comics.cacheAhead == CacheAhead.Generous
            }

            val shown = graph.reader("comic", "c1").awaitComic()

            assertEquals(CacheAhead.Generous, shown.comicSettings.cacheAhead)
        }

    @Test
    fun `the reading mode of the quick sheet is the mode of the source and the page keeps the global one`() =
        readerTest { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c1")
            assertEquals(ComicReadingMode.LongStrip, reader.awaitComic().comicSettings.readingMode)
            val sheet = graph.quickSheet(ReadingSettingsKind.Comics, series)
            sheet.await("the rows") { it.isLoaded }

            sheet.send(ReadingSettingsEvent.SetChoice("readingMode", "pagedRtl"))

            assertEquals(
                ComicReadingMode.PagedRtl,
                reader.await("the mode") { it.comicSettings.readingMode.isPaged }.comicSettings.readingMode,
            )
            assertEquals(
                ComicReadingMode.LongStrip,
                graph.preferences.settings
                    .first()
                    .comics.readingMode,
            )
            val other = graph.reader("comic", "c2").awaitComic()
            assertEquals(ComicReadingMode.PagedRtl, other.comicSettings.readingMode, "the source's mode holds for its other chapters")
        }

    @Test
    fun `a setting written by the Reading screen reaches an open novel reader`() =
        readerTest { graph ->
            graph.install(tale)
            val reader = graph.reader("tale", "c1")
            assertEquals(100.0, reader.awaitNovel().novelSettings.fontSize)
            val page = graph.settingsPage(ReadingSettingsKind.Novels)
            page.await("the rows") { it.isLoaded }

            page.send(ReadingSettingsEvent.SetNumber("fontSize", 130.0))

            assertEquals(130.0, reader.await("the size") { it.novelSettings.fontSize == 130.0 }.novelSettings.fontSize)
            assertEquals(
                130.0,
                graph.preferences.settings
                    .first()
                    .novels.fontSize,
            )
        }

    @Test
    fun `the Incognito Mode row of the quick sheet pauses the history row of the open reader and resuming writes it again`() =
        readerTest { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c2")
            reader.awaitComic()
            reader.started()
            eventually("the history row") { graph.rows().singleOrNull()?.chapterId == "c2" }
            val sheet = graph.quickSheet(ReadingSettingsKind.Comics, series)
            sheet.await("the rows") { it.isLoaded }

            sheet.send(ReadingSettingsEvent.SetToggle("incognito", true))
            reader.await("the banner") { it.title?.incognito == true }
            reader.strip(offset = 2000.0, extent = 4000.0)
            reader.await("the report") { it.progress.fraction == 0.5 }
            reader.send(ReaderEvent.ScreenStopped)
            delay(500.milliseconds)

            assertEquals(0.0, graph.rows().single().progressFraction, "the paused history kept its row as it was")

            sheet.send(ReadingSettingsEvent.SetToggle("incognito", false))
            reader.await("the banner to go") { it.title?.incognito == false }
            reader.started()
            eventually("the row to be written again") { graph.rows().singleOrNull()?.progressFraction == 0.5 }
        }

    @Test
    fun `the selection offer's Turn On switches Show Actions On Long Tap on in the stored document`() =
        readerTest { graph ->
            // Show Actions On Long Tap is on from the start, so the offer to turn it on is for a reader who turned it off.
            graph.preferences.updateNovels { it.copy(showActionsOnLongTap = false) }
            graph.install(tale)
            val reader = graph.reader("tale", "c1")
            reader.awaitNovel()
            assertFalse(
                graph.preferences.settings
                    .first()
                    .novels.showActionsOnLongTap,
            )

            reader.send(ReaderEvent.Tap(0.5, 0.5, longTap = true))

            reader.await("the offer") { it.sheet == ReaderSheet.SelectionOffer }
            eventually("the offer to be remembered") {
                graph.preferences.settings
                    .first()
                    .novels.markSelectionOffered
            }
            assertFalse(
                graph.preferences.settings
                    .first()
                    .novels.showActionsOnLongTap,
                "showing the offer changes nothing else",
            )

            reader.send(ReaderEvent.AcceptSelectionOffer)

            assertNull(reader.await("the offer to close") { it.sheet == null }.sheet)
            eventually("the setting to be on") {
                graph.preferences.settings
                    .first()
                    .novels.showActionsOnLongTap
            }
            assertTrue(reader.await("the reader to follow") { it.novelSettings.showActionsOnLongTap }.novelSettings.showActionsOnLongTap)

            reader.send(ReaderEvent.Tap(0.5, 0.5, longTap = true))
            delay(300.milliseconds)
            assertNull(reader.state.sheet, "the text is selectable now, so the long press is the platform's")
        }

    @Test
    fun `Not Now closes the offer for good and leaves the setting off`() =
        readerTest { graph ->
            graph.preferences.updateNovels { it.copy(showActionsOnLongTap = false) }
            graph.install(tale)
            val reader = graph.reader("tale", "c1")
            reader.awaitNovel()
            reader.send(ReaderEvent.Tap(0.5, 0.5, longTap = true))
            reader.await("the offer") { it.sheet == ReaderSheet.SelectionOffer }
            eventually("the offer to be remembered") {
                graph.preferences.settings
                    .first()
                    .novels.markSelectionOffered
            }

            reader.send(ReaderEvent.DeclineSelectionOffer)
            reader.await("the offer to close") { it.sheet == null }
            reader.send(ReaderEvent.Tap(0.5, 0.5, longTap = true))
            delay(300.milliseconds)

            assertNull(reader.state.sheet)
            assertFalse(
                graph.preferences.settings
                    .first()
                    .novels.showActionsOnLongTap,
            )
        }
}
