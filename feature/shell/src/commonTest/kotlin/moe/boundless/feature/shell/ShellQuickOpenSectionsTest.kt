package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.common.AppError
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.navigation.AppTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The `continueReadingEntries`, `updatedLibraryItems` and `QuickOpenSections` cases of the Flutter `mac_sidebar_quick_open_test`. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellQuickOpenSectionsTest {
    private fun ShellFixture.reading(): List<String> = state.quickOpen.continueReading.map { it.title }

    private fun ShellFixture.updates(): List<String> = state.quickOpen.updates.map { it.title }

    private fun mac() = ShellFixture(isMac = true)

    @Test
    fun `both sections show what was read and what has new chapters`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 3)
            shell.read(record("a", at = 1_000, number = 4.0))

            started(shell)

            val reading =
                shell.state.quickOpen.continueReading
                    .single()
            assertEquals("Title a", reading.title)
            assertEquals("Chapter 4", reading.chapterLabel)
            assertEquals(SeriesRef(SRC, "a"), reading.series)
            val update =
                shell.state.quickOpen.updates
                    .single()
            assertEquals("Saved a", update.title)
            assertEquals(3, update.newChapterCount)
            assertNull(update.chapterLabel)
        }

    @Test
    fun `a Mac with nothing read and nothing new has empty sections`() =
        runShellTest {
            val shell = started(mac())

            assertEquals(QuickOpenSections(), shell.state.quickOpen)
        }

    @Test
    fun `Continue Reading lists the newest record of each title`() =
        runShellTest {
            val shell = mac()
            shell.read(
                record("b", at = 3_000, number = 2.0),
                record("a", at = 2_000),
                record("b", at = 1_000, number = 1.0),
            )

            started(shell)

            assertEquals(listOf("Title b", "Title a"), shell.reading())
            assertEquals(
                "Chapter 2",
                shell.state.quickOpen.continueReading
                    .first()
                    .chapterLabel,
            )
        }

    @Test
    fun `two titles of one name from two sources stay two rows`() =
        runShellTest {
            val shell = mac()
            shell.read(record("a", at = 2_000, source = "one"), record("a", at = 1_000, source = "two"))

            started(shell)

            assertEquals(2, shell.state.quickOpen.continueReading.size)
        }

    @Test
    fun `a title in both sections has a row key in each and they differ`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 2)
            shell.read(record("a", at = 1_000))

            started(shell)

            val keys =
                listOf(
                    shell.state.quickOpen.continueReading
                        .single()
                        .key,
                    shell.state.quickOpen.updates
                        .single()
                        .key,
                )
            assertEquals(2, keys.toSet().size)
        }

    @Test
    fun `incognito empties Continue Reading and it comes back`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 1)
            shell.read(record("a", at = 1_000))
            shell.incognito.set(true)
            started(shell)

            assertEquals(emptyList(), shell.reading())
            assertEquals(listOf("Saved a"), shell.updates())

            shell.incognito.set(false)
            advanceUntilIdle()

            assertEquals(listOf("Title a"), shell.reading())
        }

    @Test
    fun `hidden titles leave both sections and the next one fills the slot`() =
        runShellTest {
            val shell = mac()
            shell.save("gory", newCount = 4, rating = ContentRating.Restricted)
            shell.save("mild", newCount = 1)
            shell.read(
                record("gory", at = 2_000, rating = ContentRating.Restricted),
                record("mild", at = 1_000),
            )

            started(shell)

            assertEquals(listOf("Title mild"), shell.reading())
            assertEquals(listOf("Saved mild"), shell.updates())
        }

    @Test
    fun `a title leaves both sections at once when a rule hides it and returns when the rule lifts`() =
        runShellTest {
            val shell = ShellFixture(isMac = true, libraryActions = LibraryContentSettings(unknownAction = ContentAction.Show))
            shell.save("odd", newCount = 4, rating = ContentRating.Unknown)
            shell.read(record("odd", at = 1_000, rating = ContentRating.Unknown))
            started(shell)
            assertEquals(listOf("Title odd"), shell.reading())
            assertEquals(listOf("Saved odd"), shell.updates())

            shell.libraryContent.setAction(ContentRating.Unknown, ContentAction.Hide)
            advanceUntilIdle()
            assertEquals(emptyList(), shell.reading())
            assertEquals(emptyList(), shell.updates())

            shell.libraryContent.setAction(ContentRating.Unknown, ContentAction.Show)
            advanceUntilIdle()
            assertEquals(listOf("Title odd"), shell.reading())
            assertEquals(listOf("Saved odd"), shell.updates())
        }

    @Test
    fun `a new record moves a row up`() =
        runShellTest {
            val shell = mac()
            shell.read(record("a", at = 1_000), record("b", at = 2_000))
            started(shell)
            assertEquals(listOf("Title b", "Title a"), shell.reading())

            shell.read(record("a", at = 3_000, number = 3.0))
            advanceUntilIdle()

            assertEquals(listOf("Title a", "Title b"), shell.reading())
            assertEquals(
                1,
                shell.state.quickOpen.continueReading
                    .count { it.title == "Title a" },
            )
        }

    @Test
    fun `each section stops at five rows`() =
        runShellTest {
            val shell = mac()
            for (i in 1..7) {
                shell.save("t$i", newCount = i)
                shell.read(record("t$i", at = i * 1_000L))
            }

            started(shell)

            assertEquals(listOf("Title t7", "Title t6", "Title t5", "Title t4", "Title t3"), shell.reading())
            assertEquals(listOf("Saved t7", "Saved t6", "Saved t5", "Saved t4", "Saved t3"), shell.updates())
        }

    @Test
    fun `Updates keeps titles with new chapters and puts the most first`() =
        runShellTest {
            val shell = mac()
            shell.save("none")
            shell.save("two", newCount = 2)
            shell.save("nine", newCount = 9)

            started(shell)

            assertEquals(listOf("Saved nine", "Saved two"), shell.updates())
        }

    @Test
    fun `a pinned title is listed when it has new chapters and left out when it has none`() =
        runShellTest {
            val shell = mac()
            shell.save("pinnedNone", pinned = true)
            shell.save("pinnedNew", newCount = 1, pinned = true)
            shell.save("big", newCount = 6)

            started(shell)

            assertEquals(listOf("Saved big", "Saved pinnedNew"), shell.updates())
        }

    @Test
    fun `a title the rules blur is listed without its cover`() =
        runShellTest {
            val shell = ShellFixture(isMac = true, rules = ContentRules(signedIn = true))
            shell.save("soft", newCount = 2, rating = ContentRating.Mature)
            shell.save("plain", newCount = 1)
            shell.read(
                record("soft", at = 2_000, rating = ContentRating.Mature, cover = "https://cdn.example.com/soft.jpg"),
                record("plain", at = 1_000, cover = "https://cdn.example.com/plain.jpg"),
            )

            started(shell)

            val reading =
                shell.state.quickOpen.continueReading
                    .associateBy { it.title }
            assertNull(reading.getValue("Title soft").cover)
            assertEquals(ImageRef("https://cdn.example.com/plain.jpg", SRC, null), reading.getValue("Title plain").cover)
            val updates =
                shell.state.quickOpen.updates
                    .associateBy { it.title }
            assertNull(updates.getValue("Saved soft").cover)
            assertEquals(ImageRef("https://cdn.example.com/plain.jpg", SRC, null), updates.getValue("Saved plain").cover)
        }

    @Test
    fun `a cover carries its source and the headers the source declared`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 1, headers = mapOf("Referer" to "https://site.example"))

            started(shell)

            assertEquals(
                ImageRef("https://cdn.example.com/a.jpg", SRC, mapOf("Referer" to "https://site.example")),
                shell.state.quickOpen.updates
                    .single()
                    .cover,
            )
        }

    @Test
    fun `a title with no cover address has no cover`() =
        runShellTest {
            val shell = mac()
            shell.read(record("a", at = 1_000, cover = null))

            started(shell)

            assertNull(
                shell.state.quickOpen.continueReading
                    .single()
                    .cover,
            )
        }

    @Test
    fun `new chapters found later appear in Updates`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 1)
            started(shell)
            assertEquals(listOf("Saved a"), shell.updates())

            shell.save("b", newCount = 5)
            advanceUntilIdle()

            assertEquals(listOf("Saved b", "Saved a"), shell.updates())
        }

    @Test
    fun `a burst of library changes reads Updates once per half second`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 1)
            started(shell)
            val initial = shell.library.pageCalls
            assertEquals(1, initial)

            // The first change after a quiet spell is read at once.
            shell.save("b", newCount = 2)
            runCurrent()
            assertEquals(initial + 1, shell.library.pageCalls)
            assertEquals(listOf("Saved b", "Saved a"), shell.updates())

            // The rest wait for the end of the half second and are read together.
            shell.save("c", newCount = 3)
            runCurrent()
            shell.save("d", newCount = 4)
            runCurrent()
            advanceTimeBy(499)
            runCurrent()
            assertEquals(initial + 1, shell.library.pageCalls)
            assertEquals(listOf("Saved b", "Saved a"), shell.updates())

            advanceTimeBy(1)
            runCurrent()
            assertEquals(initial + 2, shell.library.pageCalls)
            assertEquals(listOf("Saved d", "Saved c", "Saved b", "Saved a"), shell.updates())

            advanceUntilIdle()
            assertEquals(initial + 2, shell.library.pageCalls)
        }

    @Test
    fun `a library read that fails leaves Continue Reading and an empty Updates and recovers`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 1)
            shell.read(record("a", at = 1_000))
            shell.fakeLibrary.failWith = AppError.Storage("The library could not be read.")

            started(shell)
            assertEquals(listOf("Title a"), shell.reading())
            assertEquals(emptyList(), shell.updates())

            shell.fakeLibrary.failWith = null
            shell.save("b", newCount = 2)
            advanceUntilIdle()

            assertEquals(listOf("Saved b", "Saved a"), shell.updates())
        }

    @Test
    fun `a read that fails later keeps the rows held`() =
        runShellTest {
            val shell = mac()
            shell.save("a", newCount = 1)
            started(shell)
            assertEquals(listOf("Saved a"), shell.updates())

            shell.fakeLibrary.failWith = AppError.Storage("The library could not be read.")
            shell.save("b", newCount = 2)
            advanceUntilIdle()

            assertEquals(listOf("Saved a"), shell.updates())
        }

    @Test
    fun `a short page is asked again past hidden titles`() =
        runShellTest {
            val shell = ShellFixture(isMac = true, scanLimit = 2)
            for (i in 1..5) shell.save("hidden$i", newCount = 20 - i, rating = ContentRating.Restricted)
            shell.save("shown1", newCount = 3)
            shell.save("shown2", newCount = 2)

            started(shell)

            assertEquals(listOf("Saved shown1", "Saved shown2"), shell.updates())
        }

    @Test
    fun `asking again is bounded so a library whose top is hidden costs a few reads`() =
        runShellTest {
            val shell = ShellFixture(isMac = true, scanLimit = 2)
            for (i in 1..30) shell.save("hidden$i", newCount = 100 - i, rating = ContentRating.Restricted)
            shell.save("shown", newCount = 1)

            started(shell)

            assertEquals(emptyList(), shell.updates())
            assertEquals(5, shell.library.pageCalls)
        }

    @Test
    fun `off a Mac the sections stay empty and nothing is read`() =
        runShellTest {
            val shell = onPhone(ShellFixture())
            val before = shell.state

            shell.save("a", newCount = 2)
            shell.read(record("a", at = 1_000))
            shell.incognito.set(true)
            advanceUntilIdle()

            assertEquals(before, shell.state)
            assertEquals(QuickOpenSections(), shell.state.quickOpen)
            assertEquals(0, shell.history.recordCollectors)
            assertEquals(0, shell.library.tickCollectors)
            assertEquals(0, shell.library.pageCalls)
        }

    @Test
    fun `on a Mac the sidebar reads History and the library whatever tab is in front`() =
        runShellTest {
            val shell = started(mac())
            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()

            assertEquals(1, shell.history.recordCollectors)
            assertEquals(1, shell.library.tickCollectors)
        }

    @Test
    fun `leaving the screen ends the sidebar reads`() =
        runShellTest {
            val shell = started(mac())
            assertEquals(1, shell.history.recordCollectors)

            shell.leave()
            advanceUntilIdle()

            assertEquals(0, shell.history.recordCollectors)
            assertEquals(0, shell.library.tickCollectors)
        }
}
