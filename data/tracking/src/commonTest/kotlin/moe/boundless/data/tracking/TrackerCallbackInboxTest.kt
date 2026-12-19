package moe.boundless.data.tracking

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.tracking.TrackerId
import kotlin.test.Test
import kotlin.test.assertEquals

class TrackerCallbackInboxTest {
    private val tracker = TrackerId.entries.first()

    @Test
    fun `an outcome told before anyone listens is heard by the first page`() =
        runTest {
            val inbox = TrackerCallbackInbox()
            val outcome = TrackerSignInOutcome(tracker, "Sign in failed.")
            inbox.report(outcome)
            assertEquals(outcome, inbox.outcomes.first())
        }

    @Test
    fun `a consumed outcome is not heard again`() =
        runTest {
            val inbox = TrackerCallbackInbox()
            val outcome = TrackerSignInOutcome(tracker, null)
            inbox.report(outcome)
            inbox.consumed(outcome)
            assertEquals(emptyList(), inbox.outcomes.replayCache)
        }

    @Test
    fun `a newer outcome survives the consumption of an older one`() =
        runTest {
            val inbox = TrackerCallbackInbox()
            val older = TrackerSignInOutcome(tracker, "Sign in failed.")
            val newer = TrackerSignInOutcome(tracker, null)
            inbox.report(older)
            inbox.report(newer)
            inbox.consumed(older)
            assertEquals(listOf(newer), inbox.outcomes.replayCache)
        }
}
