package moe.boundless.feature.sources.home

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.install.UpdateCheckOutcome
import moe.boundless.data.sources.install.UpdateSweepResult
import moe.boundless.data.sources.install.WidenedHosts
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourcesHomeUpdatesTest {
    private fun some() = listOf(testInstalled(id = "ext", name = "Some Source"), testInstalled(id = "other", name = "Other"))

    private fun sweep(
        updated: Int = 0,
        failed: Int = 0,
        widened: Map<String, WidenedHosts> = emptyMap(),
    ) = UpdateSweepResult(checked = 2, updated = updated, failed = failed, widenedHostsBySource = widened)

    @Test
    fun `checking one source that updated says so`() =
        runHomeTest(installed = some()) {
            installer.checkForUpdateResult = Outcome.Success(UpdateCheckOutcome.Updated)

            send(SourcesHomeEvent.CheckForUpdate("ext"))

            assertEquals(listOf("ext"), installer.updateChecks)
            assertEquals("Updated Some Source to the latest version.", state.message?.text)
            assertFalse(state.message!!.isError)
        }

    @Test
    fun `checking one source that is current says so`() =
        runHomeTest(installed = some()) {
            send(SourcesHomeEvent.CheckForUpdate("ext"))

            assertEquals("Some Source is already up to date.", state.message?.text)
            assertFalse(state.message!!.isError)
        }

    @Test
    fun `a failed check shows the failure as an error message`() =
        runHomeTest(installed = some()) {
            installer.checkForUpdateResult =
                Outcome.Failure(AppError.Network("Could not reach that repo. Check the URL and your connection."))

            send(SourcesHomeEvent.CheckForUpdate("ext"))

            assertEquals("Could not reach that repo. Check the URL and your connection.", state.message?.text)
            assertTrue(state.message!!.isError)
        }

    @Test
    fun `checking a source that is not installed does nothing`() =
        runHomeTest(installed = some()) {
            send(SourcesHomeEvent.CheckForUpdate("missing"))

            assertTrue(installer.updateChecks.isEmpty())
            assertNull(state.message)
            assertTrue(state.installed.none { it.checkingUpdate })
        }

    @Test
    fun `the source being checked is marked until the answer arrives`() =
        runHomeTest(installed = some()) {
            installer.checkForUpdateGate = CompletableDeferred()

            send(SourcesHomeEvent.CheckForUpdate("ext"))

            assertTrue(state.installed.first { it.id == "ext" }.checkingUpdate)
            assertFalse(state.installed.first { it.id == "other" }.checkingUpdate)

            installer.checkForUpdateGate?.complete(Unit)
            settle()

            assertTrue(state.installed.none { it.checkingUpdate })
        }

    @Test
    fun `a second check while one is running is ignored`() =
        runHomeTest(installed = some()) {
            installer.checkForUpdateGate = CompletableDeferred()

            send(SourcesHomeEvent.CheckForUpdate("ext"))
            send(SourcesHomeEvent.CheckForUpdate("other"))
            installer.checkForUpdateGate?.complete(Unit)
            settle()

            assertEquals(listOf("ext"), installer.updateChecks)
        }

    @Test
    fun `a check can run again once the last one ended`() =
        runHomeTest(installed = some()) {
            send(SourcesHomeEvent.CheckForUpdate("ext"))
            send(SourcesHomeEvent.CheckForUpdate("other"))

            assertEquals(listOf("ext", "other"), installer.updateChecks)
            assertEquals("Other is already up to date.", state.message?.text)
        }

    @Test
    fun `the sweep reports the status while it runs and one message at the end`() =
        runHomeTest(installed = some()) {
            installer.sweepGate = CompletableDeferred()

            send(SourcesHomeEvent.CheckForUpdates)

            assertEquals(UpdateCheckStatus.Checking, state.updateCheck)
            assertNull(state.message)

            installer.sweepGate?.complete(Unit)
            settle()

            assertEquals(UpdateCheckStatus.Idle, state.updateCheck)
            assertEquals("Everything is up to date.", state.message?.text)
        }

    @Test
    fun `only one sweep runs at a time`() =
        runHomeTest(installed = some()) {
            installer.sweepGate = CompletableDeferred()

            send(SourcesHomeEvent.CheckForUpdates)
            send(SourcesHomeEvent.CheckForUpdates)
            installer.sweepGate?.complete(Unit)
            settle()

            assertEquals(1, installer.sweeps)
        }

    @Test
    fun `the sweep message counts what was updated`() =
        runHomeTest(installed = some()) {
            installer.sweepResult = sweep(updated = 1)
            send(SourcesHomeEvent.CheckForUpdates)
            assertEquals("1 source updated.", state.message?.text)

            installer.sweepResult = sweep(updated = 3)
            send(SourcesHomeEvent.CheckForUpdates)
            assertEquals("3 sources updated.", state.message?.text)
        }

    @Test
    fun `the sweep message counts what could not be checked`() =
        runHomeTest(installed = some()) {
            installer.sweepResult = sweep(failed = 1)
            send(SourcesHomeEvent.CheckForUpdates)
            assertEquals("1 source couldn't be checked.", state.message?.text)

            installer.sweepResult = sweep(failed = 2)
            send(SourcesHomeEvent.CheckForUpdates)
            assertEquals("2 sources couldn't be checked.", state.message?.text)
        }

    @Test
    fun `the sweep message joins what was updated and what failed`() =
        runHomeTest(installed = some()) {
            installer.sweepResult = sweep(updated = 2, failed = 1)

            send(SourcesHomeEvent.CheckForUpdates)

            assertEquals("2 sources updated. 1 source couldn't be checked.", state.message?.text)
        }

    @Test
    fun `the sweep message names the sources whose update widened their hosts`() =
        runHomeTest(installed = some()) {
            installer.sweepResult =
                sweep(
                    updated = 2,
                    widened =
                        mapOf(
                            "b-id" to WidenedHosts("Beta", listOf("cdn.beta.example", "*.img.example")),
                            "a-id" to WidenedHosts("Alpha", listOf("any host")),
                        ),
                )

            send(SourcesHomeEvent.CheckForUpdates)

            assertEquals(
                "2 sources updated. New host access granted: Alpha (any host), Beta (cdn.beta.example, *.img.example).",
                state.message?.text,
            )
        }

    @Test
    fun `two sources that share a name are two entries of the sweep message`() =
        runHomeTest(installed = some()) {
            installer.sweepResult =
                sweep(
                    updated = 2,
                    widened =
                        mapOf(
                            "id-2" to WidenedHosts("Same", listOf("two.example")),
                            "id-1" to WidenedHosts("Same", listOf("one.example")),
                        ),
                )

            send(SourcesHomeEvent.CheckForUpdates)

            assertEquals(
                "2 sources updated. New host access granted: Same (one.example), Same (two.example).",
                state.message?.text,
            )
        }

    @Test
    fun `a sweep that widened hosts and changed nothing else still names them`() =
        runHomeTest(installed = some()) {
            installer.sweepResult = sweep(widened = mapOf("a" to WidenedHosts("Alpha", listOf("x.example"))))

            send(SourcesHomeEvent.CheckForUpdates)

            assertEquals("Everything is up to date. New host access granted: Alpha (x.example).", state.message?.text)
        }

    @Test
    fun `removing a source uninstalls it without a message`() =
        runHomeTest(installed = some()) {
            send(SourcesHomeEvent.RemoveSource("ext"))

            assertEquals(listOf("ext"), installer.removals)
            assertEquals(listOf("other"), listedIds)
            assertNull(state.message)
        }

    @Test
    fun `a refused removal is an error message and the source stays`() =
        runHomeTest(installed = some()) {
            installer.removeFailure = AppError.Storage("Secure storage is locked. Unlock your device and try again.")

            send(SourcesHomeEvent.RemoveSource("ext"))

            assertEquals(listOf("ext", "other"), listedIds)
            assertEquals("Secure storage is locked. Unlock your device and try again.", state.message?.text)
            assertTrue(state.message!!.isError)
        }

    @Test
    fun `a message clears only for its own id`() =
        runHomeTest(installed = some()) {
            send(SourcesHomeEvent.CheckForUpdate("ext"))
            val id = state.message!!.id

            send(SourcesHomeEvent.MessageShown(id + 1))
            assertEquals(id, state.message?.id)

            send(SourcesHomeEvent.MessageShown(id))
            assertNull(state.message)
        }

    @Test
    fun `a newer message replaces the one on screen and the old id no longer clears`() =
        runHomeTest(installed = some()) {
            send(SourcesHomeEvent.CheckForUpdate("ext"))
            val first = state.message!!.id
            send(SourcesHomeEvent.CheckForUpdate("other"))
            val second = state.message!!.id

            assertNotEquals(first, second)

            send(SourcesHomeEvent.MessageShown(first))

            assertNotNull(state.message)
        }

    @Test
    fun `leaving while a removal is suspended lets it finish and shows no message`() =
        runHomeTest(installed = some()) {
            installer.removeGate = CompletableDeferred()
            send(SourcesHomeEvent.RemoveSource("ext"))
            assertEquals(listOf("ext"), installer.removals)

            leave()
            installer.removeFailure = AppError.Storage("Secure storage is locked.")
            installer.removeGate?.complete(Unit)
            settle()

            assertNull(state.message)
        }

    @Test
    fun `leaving while a removal is suspended still removes the source`() =
        runHomeTest(installed = some()) {
            installer.removeGate = CompletableDeferred()
            send(SourcesHomeEvent.RemoveSource("ext"))

            leave()
            installer.removeGate?.complete(Unit)
            settle()

            assertEquals(listOf("other"), storedIds())
            assertEquals(listOf("remove ext"), finishLog.finished)
            assertNull(state.message)
        }

    @Test
    fun `leaving while an update check is suspended lets it finish and shows no message`() =
        runHomeTest(installed = some()) {
            installer.checkForUpdateGate = CompletableDeferred()
            installer.checkForUpdateResult = Outcome.Success(UpdateCheckOutcome.Updated)
            send(SourcesHomeEvent.CheckForUpdate("ext"))
            assertEquals(listOf("ext"), installer.updateChecks)

            leave()
            installer.checkForUpdateGate?.complete(Unit)
            settle()

            assertNull(state.message)
            assertEquals(listOf("check ext"), finishLog.finished)
        }

    @Test
    fun `leaving while the sweep is suspended lets it finish and shows no message`() =
        runHomeTest(installed = some()) {
            installer.sweepGate = CompletableDeferred()
            installer.sweepResult = sweep(updated = 1)
            send(SourcesHomeEvent.CheckForUpdates)

            leave()
            installer.sweepGate?.complete(Unit)
            settle()

            assertNull(state.message)
            assertEquals(listOf("sweep"), finishLog.finished)
        }
}
