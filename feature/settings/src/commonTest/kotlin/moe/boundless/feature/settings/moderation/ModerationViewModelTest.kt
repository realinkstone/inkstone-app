package moe.boundless.feature.settings.moderation

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.account.AccountState
import moe.boundless.data.moderation.MuteLength
import moe.boundless.data.moderation.ReportStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModerationViewModelTest {
    @Test
    fun `the creator opens the panel and the front page is read at once`() =
        runModerationTest {
            assertEquals(ModerationAccess.Creator, state.access)
            assertEquals(ModerationSection.Overview, state.section)
            assertEquals(SectionPhase.Ready, state.overview.phase)
            assertEquals(listOf("overview"), moderation.calls)
        }

    @Test
    fun `a signed in member is told no and nothing is asked of the server`() =
        runModerationTest(profile = MEMBER_PROFILE) {
            assertEquals(ModerationAccess.NotCreator, state.access)

            send(ModerationEvent.Select(ModerationSection.Reports))

            assertTrue(moderation.calls.isEmpty())
        }

    @Test
    fun `signed out is its own answer`() =
        runModerationTest(stored = AccountState.SignedOut) {
            assertEquals(ModerationAccess.SignedOut, state.access)
            assertTrue(moderation.calls.isEmpty())
        }

    @Test
    fun `a part reads when first shown and not again when shown again`() =
        runModerationTest {
            send(ModerationEvent.Select(ModerationSection.Standing))
            send(ModerationEvent.Select(ModerationSection.Overview))
            send(ModerationEvent.Select(ModerationSection.Standing))

            assertEquals(listOf("overview", "standing"), moderation.calls)
        }

    @Test
    fun `more reads the next page and adds it without repeating a comment`() =
        runModerationTest(
            moderation = FakeModeration().apply { reportPages = listOf(listOf(group("a"), group("b")), listOf(group("b"), group("c"))) },
        ) {
            send(ModerationEvent.Select(ModerationSection.Reports))
            assertEquals(listOf("a", "b"), state.reports.groups.map { it.comment?.id })
            assertTrue(state.reports.hasMore)

            send(ModerationEvent.LoadMore)

            assertEquals(listOf("a", "b", "c"), state.reports.groups.map { it.comment?.id })
            assertFalse(state.reports.hasMore)
            assertEquals("reports open recent 2", moderation.calls.last())
        }

    @Test
    fun `a filter change drops the old rows and reads the first page again`() =
        runModerationTest(moderation = FakeModeration().apply { reportPages = listOf(listOf(group("a"))) }) {
            send(ModerationEvent.Select(ModerationSection.Reports))

            send(ModerationEvent.SetReportStatus(ReportStatus.Resolved))

            assertEquals(ReportStatus.Resolved, state.reports.status)
            assertEquals("reports resolved recent 1", moderation.calls.last())
        }

    @Test
    fun `an action holds its control says what the server said and makes the queue read again`() =
        runModerationTest(moderation = FakeModeration().apply { reportPages = listOf(listOf(group("a"))) }) {
            send(ModerationEvent.Select(ModerationSection.Reports))
            moderation.actionAnswer = Outcome.Success("Comment removed.")

            send(ModerationEvent.RemoveComment("a", "spam", clearReports = true))

            assertTrue(moderation.calls.contains("remove a 'spam' true"))
            assertEquals("Comment removed.", state.message?.text)
            assertFalse(state.message?.isError ?: true)
            assertTrue(state.busy.isEmpty())
            // The queue and the counts read again after the change.
            assertEquals(2, moderation.calls.count { it.startsWith("reports") })
            assertEquals(2, moderation.calls.count { it == "overview" })
        }

    @Test
    fun `a refusal is shown as an error and changes nothing else`() =
        runModerationTest {
            moderation.actionAnswer = Outcome.Failure(AppError.Http(400, "You cannot mute or ban your own account."))

            send(ModerationEvent.Mute("me", MuteLength.OneDay, ""))

            assertEquals("You cannot mute or ban your own account.", state.message?.text)
            assertTrue(state.message?.isError == true)
            assertEquals(1, moderation.calls.count { it == "overview" })
        }

    @Test
    fun `a failed read shows its words and reads again when shown again`() =
        runModerationTest {
            moderation.failWith = AppError.Network("Could not reach boundless.moe.")
            send(ModerationEvent.Select(ModerationSection.Reports))
            assertEquals(SectionPhase.Failed, state.reports.phase)
            assertEquals("Could not reach boundless.moe.", state.reports.error)

            moderation.failWith = null
            send(ModerationEvent.Select(ModerationSection.Overview))
            send(ModerationEvent.Select(ModerationSection.Reports))

            assertEquals(SectionPhase.Ready, state.reports.phase)
        }

    @Test
    fun `an account page opens over the panel and closes again`() =
        runModerationTest {
            send(ModerationEvent.OpenAccount("ann"))

            assertEquals("ann", state.account?.username)
            assertEquals(SectionPhase.Failed, state.account?.phase)
            assertEquals("That account does not exist.", state.account?.error)

            send(ModerationEvent.CloseAccount)

            assertNull(state.account)
        }

    @Test
    fun `a message is cleared by the id it was shown with`() =
        runModerationTest {
            send(ModerationEvent.Unmute("u1"))
            val id = assertNotNull(state.message).id

            send(ModerationEvent.MessageShown(id + 1))
            assertNotNull(state.message)
            send(ModerationEvent.MessageShown(id))

            assertNull(state.message)
        }
}
