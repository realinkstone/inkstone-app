package moe.boundless.feature.series.library

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.series.DuplicateChoice
import moe.boundless.feature.series.DuplicatePrompt
import moe.boundless.feature.series.MANGA_ID
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SOURCE_ID
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesFixture
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The heart asks first when the same title is already saved from another source (the Flutter duplicate guard). */
class SeriesDuplicateGuardTest {
    private val details = testManga(mangaId = MANGA_ID, title = "Solo Leveling")
    private val sources = listOf(testInstalled(id = SOURCE_ID, name = "Source Name"))
    private val saved = SeriesRef("other", "x")

    private fun SeriesFixture.saveOther() {
        library.seed(testNewEntry(mangaId = "x", sourceId = "other", title = "  solo leveling "))
        settle()
    }

    @Test
    fun `a title saved from another source asks before it is saved again`() =
        runSeriesTest(details = details, sources = sources) {
            saveOther()

            send(SeriesEvent.ToggleLibrary)

            assertEquals(DuplicatePrompt("Solo Leveling", saved, "other"), state.duplicate)
            assertFalse(state.library.inLibrary)
            assertFalse(state.library.isBusy)
            assertTrue(libraryCalls.added.isEmpty())
        }

    @Test
    fun `adding it as a separate entry saves the title`() =
        runSeriesTest(details = details, sources = sources) {
            saveOther()
            send(SeriesEvent.ToggleLibrary)

            send(SeriesEvent.ResolveDuplicate(DuplicateChoice.AddSeparate))

            assertNull(state.duplicate)
            assertNotNull(library.get(SERIES))
            assertTrue(state.library.inLibrary)
            assertTrue(linkedSources.observe(saved).first().isEmpty())
        }

    @Test
    fun `linking instead binds this source to the saved title and saves nothing`() =
        runSeriesTest(details = details, sources = sources) {
            saveOther()
            send(SeriesEvent.ToggleLibrary)

            send(SeriesEvent.ResolveDuplicate(DuplicateChoice.LinkInstead))

            assertNull(state.duplicate)
            assertNull(library.get(SERIES))
            assertFalse(state.library.inLibrary)
            assertEquals(listOf(LinkedSource(SERIES, "Source Name")), linkedSources.observe(saved).first())
            assertEquals("Linked to other.", state.message?.text)
        }

    @Test
    fun `cancelling the question changes nothing`() =
        runSeriesTest(details = details, sources = sources) {
            saveOther()
            send(SeriesEvent.ToggleLibrary)

            send(SeriesEvent.ResolveDuplicate(DuplicateChoice.Cancel))

            assertNull(state.duplicate)
            assertNull(library.get(SERIES))
            assertTrue(linkedSources.observe(saved).first().isEmpty())
        }

    @Test
    fun `with the warning off the title is saved at once`() =
        runSeriesTest(details = details, sources = sources) {
            libraryPreferences.update { it.copy(warnOnDuplicateAdd = false) }
            saveOther()

            send(SeriesEvent.ToggleLibrary)

            assertNull(state.duplicate)
            assertNotNull(library.get(SERIES))
        }

    @Test
    fun `the same title from the same source is not a duplicate`() =
        runSeriesTest(details = details, sources = sources) {
            library.seed(testNewEntry(mangaId = "y", sourceId = SOURCE_ID, title = "Solo Leveling"))
            settle()

            send(SeriesEvent.ToggleLibrary)

            assertNull(state.duplicate)
            assertNotNull(library.get(SERIES))
        }

    @Test
    fun `an answer with no question open is ignored`() =
        runSeriesTest(details = details, sources = sources) {
            send(SeriesEvent.ResolveDuplicate(DuplicateChoice.AddSeparate))

            assertNull(library.get(SERIES))
            assertTrue(libraryCalls.added.isEmpty())
        }
}
