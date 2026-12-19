@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.testing.emptyUpdateReport
import moe.boundless.feature.library.update.UpdatesPage
import moe.boundless.feature.library.update.opened
import moe.boundless.feature.library.update.runUpdatesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Update All: a manual check and the message about it, in the words of the Flutter Library Updates page. */
class LibraryUpdatesViewModelUpdateNowTest {
    private fun report(
        checked: Int = 0,
        updated: Int = 0,
        failed: Int = 0,
        missing: Int = 0,
        disabled: Int = 0,
        unreachable: Int = 0,
        notRun: NotRunReason? = null,
    ): LibraryUpdateReport =
        emptyUpdateReport().copy(
            checked = checked,
            updated = updated,
            failed = failed,
            skippedMissing = missing,
            skippedDisabled = disabled,
            skippedUnreachable = unreachable,
            skipped = missing + disabled + unreachable,
            notRun = notRun,
        )

    private fun UpdatesPage.updateAll(report: LibraryUpdateReport): UpdatesPage {
        runner.report = report
        return this
    }

    @Test
    fun `Update All asks the runner for a manual check`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 1)))

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            val request = page.runner.requests.single()
            assertEquals(UpdateTrigger.Manual, request.trigger)
            assertNull(request.budget)
        }

    @Test
    fun `the message counts the titles checked`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 12, updated = 2, failed = 1)))

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals("12 titles checked, 2 updated, 1 failed.", page.state.message?.text)
            assertFalse(page.state.message?.isError == true)
        }

    @Test
    fun `one title is singular and zero updated and failed are left out`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 1)))

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals("1 title checked.", page.state.message?.text)
        }

    @Test
    fun `the message says why titles were left out`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 5, missing = 1, disabled = 2, unreachable = 3)))

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals(
                "5 titles checked. 1 title is on a source that is not installed. 2 titles are on sources you turned off. " +
                    "3 titles were skipped because their sources stopped answering.",
                page.state.message?.text,
            )
        }

    @Test
    fun `the singular notes read as sentences`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 2, missing = 1, disabled = 1, unreachable = 1)))

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals(
                "2 titles checked. 1 title is on a source that is not installed. 1 title is on a source you turned off. " +
                    "1 title was skipped because its source stopped answering.",
                page.state.message?.text,
            )
        }

    @Test
    fun `an empty library says there is nothing to check`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(notRun = NotRunReason.EmptyLibrary)))

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals("Your library is empty, so there is nothing to check.", page.state.message?.text)
            assertFalse(page.state.message?.isError == true)
        }

    @Test
    fun `a check that cannot run says what stopped it`() =
        runUpdatesTest {
            val sentences =
                NotRunReason.entries.associateWith { reason ->
                    val page = opened(UpdatesPage().updateAll(report(notRun = reason)))
                    page.send(LibraryUpdatesEvent.UpdateNow)
                    advanceUntilIdle()
                    page.state.message
                        ?.text
                        .orEmpty()
                }

            assertTrue(sentences.values.all { it.endsWith(".") })
            assertEquals(NotRunReason.entries.size, sentences.values.toSet().size)
        }

    @Test
    fun `a failure of the check is an error message`() =
        runUpdatesTest {
            val page = opened(UpdatesPage())
            page.runner.failWith = AppError.Storage("The library could not be read.")

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals("The library could not be read.", page.state.message?.text)
            assertTrue(page.state.message?.isError == true)
        }

    @Test
    fun `the view clears a message by its id`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 3)))
            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()
            val shown = requireNotNull(page.state.message)

            page.send(LibraryUpdatesEvent.MessageShown(shown.id + 1))
            advanceUntilIdle()
            assertEquals(shown, page.state.message)

            page.send(LibraryUpdatesEvent.MessageShown(shown.id))
            advanceUntilIdle()
            assertNull(page.state.message)
        }

    @Test
    fun `each message has its own id`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 3)))
            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()
            val first = requireNotNull(page.state.message)

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertNotEquals(first.id, page.state.message?.id)
            assertEquals(2, page.runner.requests.size)
        }

    @Test
    fun `Update All does nothing while a check runs and says its piece once`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 3)))
            page.runner.hold = true

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()
            assertTrue(page.state.progress.running)
            page.send(LibraryUpdatesEvent.UpdateNow)
            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()
            assertEquals(1, page.runner.requests.size)
            assertNull(page.state.message)

            page.runner.gate.complete(Unit)
            advanceUntilIdle()

            assertEquals("3 titles checked.", page.state.message?.text)
            assertEquals(1, page.runner.requests.size)
            assertEquals(LibraryUpdateProgress.Idle, page.state.progress)
        }

    @Test
    fun `Update All does nothing while a check that started elsewhere runs`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 3)))
            page.runner.setProgress(LibraryUpdateProgress(running = true, total = 5))
            advanceUntilIdle()

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals(emptyList(), page.runner.requests)
        }

    @Test
    fun `Update All works again once the check is over`() =
        runUpdatesTest {
            val page = opened(UpdatesPage().updateAll(report(checked = 3)))
            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            page.send(LibraryUpdatesEvent.UpdateNow)
            advanceUntilIdle()

            assertEquals(2, page.runner.requests.size)
        }
}
