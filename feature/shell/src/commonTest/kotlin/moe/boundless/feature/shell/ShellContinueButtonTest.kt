package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The holder rules of the Flutter `continue_reading_button_test`: when the button shows and which title it offers. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellContinueButtonTest {
    private fun ShellFixture.button(): ContinueButton? = state.continueButton

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = LibraryContentSettings(matureAction = ContentAction.Hide)

    @Test
    fun `the button offers the newest title and its chapter`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000), record("b", at = 2_000))
            onPhone(shell)

            assertEquals(ContinueButton(SeriesRef(SRC, "b"), "Title b", "Chapter 2"), shell.button())
        }

    @Test
    fun `the button shows on the Library only`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000))
            onPhone(shell)

            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()
            assertNull(shell.button())

            shell.send(ShellEvent.SelectTab(AppTab.Library))
            advanceUntilIdle()
            assertEquals("Title a", shell.button()?.title)
        }

    @Test
    fun `the button is hidden while the switch is off and follows the switch`() =
        runShellTest {
            val shell = ShellFixture()
            shell.read(record("a", at = 1_000))
            onPhone(shell)
            assertNull(shell.button())

            shell.layout.update { it.copy(continueButton = true) }
            advanceUntilIdle()
            assertEquals("Title a", shell.button()?.title)

            shell.layout.update { it.copy(continueButton = false) }
            advanceUntilIdle()
            assertNull(shell.button())
        }

    @Test
    fun `an empty History has no button and the first chapter read brings it`() =
        runShellTest {
            val shell = onPhone(ShellFixture(withButton))
            assertNull(shell.button())

            shell.read(record("a", at = 1_000))
            advanceUntilIdle()

            assertEquals("Title a", shell.button()?.title)
        }

    @Test
    fun `incognito hides the button and it is back when incognito is off`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000))
            shell.incognito.set(true)
            onPhone(shell)
            assertNull(shell.button())

            shell.incognito.set(false)
            advanceUntilIdle()

            assertEquals("Title a", shell.button()?.title)
        }

    @Test
    fun `a hidden title is skipped and the next one is shown`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(
                record("hidden", at = 3_000, rating = ContentRating.Restricted),
                record("shown", at = 2_000),
                record("older", at = 1_000),
            )
            onPhone(shell)

            assertEquals("Title shown", shell.button()?.title)
        }

    @Test
    fun `no button when every title is hidden`() =
        runShellTest {
            val shell = ShellFixture(withButton, libraryActions = hideMature)
            shell.read(record("a", at = 2_000, rating = ContentRating.Restricted), record("b", at = 1_000, rating = ContentRating.Mature))
            onPhone(shell)

            assertNull(shell.button())
        }

    @Test
    fun `a title the Library actions hide is skipped and returns when the action changes`() =
        runShellTest {
            val shell = ShellFixture(withButton, libraryActions = LibraryContentSettings(unknownAction = ContentAction.Hide))
            shell.read(record("odd", at = 2_000, rating = ContentRating.Unknown), record("plain", at = 1_000))
            onPhone(shell)
            assertEquals("Title plain", shell.button()?.title)

            shell.libraryContent.setAction(ContentRating.Unknown, ContentAction.Show)
            advanceUntilIdle()

            assertEquals("Title odd", shell.button()?.title)
        }

    @Test
    fun `a mature title that is only blurred is offered signed in or not`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("mature", at = 2_000, rating = ContentRating.Mature), record("plain", at = 1_000))
            onPhone(shell)
            // Blur is a cover treatment and the button has no cover: the title still shows, as in the Flutter pill.
            assertEquals("Title mature", shell.button()?.title)

            shell.content.set(ContentRules(signedIn = true))
            advanceUntilIdle()

            assertEquals("Title mature", shell.button()?.title)

            shell.libraryContent.setAction(ContentRating.Mature, ContentAction.Hide)
            advanceUntilIdle()

            assertEquals("Title plain", shell.button()?.title)
        }

    @Test
    fun `a source the reader raised to mature hides the titles it has no rating for`() =
        runShellTest {
            val raised = testInstalled(SRC, rating = SourceContentRating.Safe, ratingOverride = SourceContentRating.Mature)
            val shell = ShellFixture(withButton, libraryActions = hideMature, sources = listOf(raised))
            shell.read(record("a", at = 2_000), record("b", at = 1_000, source = "gone"))
            onPhone(shell)

            // The first title is judged by the source's floor, the second has no installed source and no rating, so it shows.
            assertEquals("Title b", shell.button()?.title)
        }

    @Test
    fun `a title of a source that is gone is judged by its own rating`() =
        runShellTest {
            val shell = ShellFixture(withButton, libraryActions = hideMature, sources = emptyList())
            shell.read(
                record("mature", at = 2_000, source = "gone", rating = ContentRating.Mature),
                record("plain", at = 1_000, source = "gone"),
            )
            onPhone(shell)

            assertEquals("Title plain", shell.button()?.title)
        }

    @Test
    fun `the button follows a new record`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000))
            onPhone(shell)
            assertEquals("Title a", shell.button()?.title)

            shell.read(record("b", at = 2_000, number = 7.0))
            advanceUntilIdle()

            assertEquals(ContinueButton(SeriesRef(SRC, "b"), "Title b", "Chapter 7"), shell.button())
        }

    @Test
    fun `a second chapter of the same title changes the label and not the title`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000, number = 2.0))
            onPhone(shell)

            shell.read(record("a", at = 2_000, number = 3.0))
            advanceUntilIdle()

            assertEquals(ContinueButton(SeriesRef(SRC, "a"), "Title a", "Chapter 3"), shell.button())
        }

    @Test
    fun `no button beside a docked sidebar`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000))
            onPhone(shell)
            assertEquals("Title a", shell.button()?.title)

            shell.resize(1194.0, 834.0)
            advanceUntilIdle()

            assertNull(shell.button())
            assertEquals(0, shell.history.recordCollectors)
        }

    @Test
    fun `the History is collected only while the button can show`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000))
            started(shell)
            assertEquals(0, shell.history.recordCollectors)

            shell.resize(PHONE_WIDTH, PHONE_HEIGHT)
            advanceUntilIdle()
            assertEquals(1, shell.history.recordCollectors)

            shell.send(ShellEvent.SelectTab(AppTab.Search))
            advanceUntilIdle()
            assertEquals(0, shell.history.recordCollectors)
            assertNull(shell.button())

            shell.send(ShellEvent.SelectTab(AppTab.Library))
            advanceUntilIdle()
            assertEquals(1, shell.history.recordCollectors)
        }

    @Test
    fun `nothing is collected and nothing changes while the switch is off`() =
        runShellTest {
            val shell = onPhone(ShellFixture())
            val before = shell.state

            shell.read(record("a", at = 1_000))
            shell.incognito.set(true)
            shell.incognito.set(false)
            shell.read(record("b", at = 2_000))
            advanceUntilIdle()

            assertEquals(0, shell.history.recordCollectors)
            assertEquals(before, shell.state)
        }

    @Test
    fun `on a Mac the button never shows and only the sidebar reads History`() =
        runShellTest {
            val shell = ShellFixture(withButton, isMac = true)
            shell.read(record("a", at = 1_000))
            started(shell)
            shell.resize(1440.0, 900.0)
            advanceUntilIdle()

            assertNull(shell.button())
            // The sidebar sections read History on a Mac, the button does not: one collector, not two.
            assertEquals(1, shell.history.recordCollectors)
        }

    @Test
    fun `leaving the screen ends the collection`() =
        runShellTest {
            val shell = ShellFixture(withButton)
            shell.read(record("a", at = 1_000))
            onPhone(shell)
            assertEquals(1, shell.history.recordCollectors)

            shell.leave()
            advanceUntilIdle()

            assertEquals(0, shell.history.recordCollectors)
        }
}
