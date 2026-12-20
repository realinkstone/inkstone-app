package moe.boundless.feature.series

import moe.boundless.core.common.AppError
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The title, rating and cover the reader gave this title, laid over what the source sends. */
class SeriesViewModelLookTest {
    private val withCover = testManga(mangaId = MANGA_ID, title = "A Series", image = "https://cdn.example.com/cover.jpg")

    @Test
    fun `without an override the page shows the source's title and the sheet starts empty`() =
        runSeriesTest {
            assertEquals("A Series", state.header?.title)
            val details = state.details
            assertEquals("A Series", details?.originalTitle)
            assertEquals("", details?.title)
            assertNull(details?.rating)
            assertFalse(state.customCover.isCustom)
        }

    @Test
    fun `a display title replaces the title of the header and the sheet still knows the original`() =
        runSeriesTest {
            titleOverrides.update { it.setDetails(SERIES, "My Name", null, now = 1) }
            settle()

            assertEquals("My Name", state.header?.title)
            assertEquals("A Series", state.details?.originalTitle)
            assertEquals("My Name", state.details?.title)
        }

    @Test
    fun `saving the sheet writes the override and a blank one removes it`() =
        runSeriesTest {
            send(SeriesEvent.SaveTitleDetails("  New Name ", ContentRating.Mature))

            assertEquals("New Name", titleOverrides.current.value.displayTitle(SERIES, "-"))
            assertEquals(ContentRating.Mature, titleOverrides.current.value.ratingOf(SERIES))
            assertEquals("New Name", state.header?.title)

            send(SeriesEvent.SaveTitleDetails("", null))

            assertTrue(
                titleOverrides.current.value.entries
                    .isEmpty(),
            )
            assertEquals("A Series", state.header?.title)
        }

    @Test
    fun `Unrestricted is offered once it is unlocked or already chosen`() {
        runSeriesTest(rules = ContentRules(settings = ContentSettings(unrestrictedUnlocked = false))) {
            assertEquals(listOf(ContentRating.Mature), state.details?.ratingChoices)
        }
        // Restricted content is open by default in Inkstone.
        runSeriesTest {
            assertEquals(listOf(ContentRating.Mature, ContentRating.Restricted), state.details?.ratingChoices)
        }
        runSeriesTest(rules = ContentRules(settings = ContentSettings(unrestrictedUnlocked = true))) {
            assertEquals(listOf(ContentRating.Mature, ContentRating.Restricted), state.details?.ratingChoices)
        }
        runSeriesTest(rules = ContentRules(settings = ContentSettings(unrestrictedUnlocked = false))) {
            titleOverrides.update { it.setDetails(SERIES, null, ContentRating.Restricted, now = 1) }
            settle()
            assertEquals(listOf(ContentRating.Mature, ContentRating.Restricted), state.details?.ratingChoices)
        }
    }

    @Test
    fun `a custom cover replaces the cover of the header`() =
        runSeriesTest(details = withCover) {
            assertEquals("https://cdn.example.com/cover.jpg", state.header?.cover?.url)

            customCovers.current.value = mapOf(libraryKey(SERIES) to "file:///covers/mine.jpg")
            settle()

            assertEquals("file:///covers/mine.jpg", state.header?.cover?.url)
            assertTrue(state.customCover.isCustom)
        }

    @Test
    fun `a cover can be picked for a saved title only`() =
        runSeriesTest(details = withCover) {
            assertFalse(state.customCover.canReplace)
            send(SeriesEvent.SetCustomCover("/tmp/pick.jpg"))
            assertTrue(customCovers.adopted.isEmpty())

            send(SeriesEvent.ToggleLibrary)
            assertTrue(state.customCover.canReplace)
            send(SeriesEvent.SetCustomCover("/tmp/pick.jpg"))

            assertEquals(listOf(SERIES to "/tmp/pick.jpg"), customCovers.adopted)
            assertEquals("file:///tmp/pick.jpg", state.header?.cover?.url)
        }

    @Test
    fun `resetting the cover brings back the source's`() =
        runSeriesTest(details = withCover) {
            customCovers.current.value = mapOf(libraryKey(SERIES) to "file:///covers/mine.jpg")
            settle()

            send(SeriesEvent.ResetCover)

            assertEquals("https://cdn.example.com/cover.jpg", state.header?.cover?.url)
            assertFalse(state.customCover.isCustom)
        }

    @Test
    fun `a picture that could not be saved shows a message and keeps the old cover`() =
        runSeriesTest(details = withCover) {
            send(SeriesEvent.ToggleLibrary)
            customCovers.failWith = AppError.Storage("That picture could not be saved as the cover.")

            send(SeriesEvent.SetCustomCover("/tmp/pick.jpg"))

            assertEquals("That picture could not be saved as the cover.", state.message?.text)
            assertEquals("https://cdn.example.com/cover.jpg", state.header?.cover?.url)
        }

    @Test
    fun `the override of another title is not shown`() =
        runSeriesTest {
            titleOverrides.update { it.setDetails(SeriesRef("other", "x"), "Not Mine", null, now = 1) }
            settle()

            assertEquals("A Series", state.header?.title)
        }
}
