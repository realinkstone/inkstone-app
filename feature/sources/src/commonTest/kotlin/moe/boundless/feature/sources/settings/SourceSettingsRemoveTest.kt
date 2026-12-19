package moe.boundless.feature.sources.settings

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SettingsField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Removing the source, and the two one shot results of the screen: a message and a navigation request. */
class SourceSettingsRemoveTest {
    private fun runRemove(block: suspend SourceSettingsFixture.() -> Unit) =
        runSourceSettingsTest(
            source = settingsSource(listOf(SettingsField.Text("url", "Server"))),
            values = mapOf("url" to "https://my.example"),
            block = block,
        )

    @Test
    fun `removing uninstalls the source and closes the screen`() =
        runRemove {
            send(SourceSettingsEvent.Remove)

            assertEquals(listOf(SOURCE_ID), installer.removals)
            assertNull(installed.get(SOURCE_ID))
            assertEquals(SettingsPhase.Removed, state.phase)
            assertEquals(SourceSettingsDestination.Close, state.navRequest?.destination)
            assertFalse(state.isRemoving)
            assertNull(state.message)
        }

    @Test
    fun `removing clears the stored settings of the source`() =
        runRemove {
            send(SourceSettingsEvent.Remove)

            assertEquals(emptyMap(), settings.all(SOURCE_ID))
        }

    @Test
    fun `the screen is removing while the call is held open`() =
        runRemove {
            installer.removeGate = CompletableDeferred()

            send(SourceSettingsEvent.Remove)

            assertTrue(state.isRemoving)
            assertEquals(SettingsPhase.Ready, state.phase)
            assertNull(state.navRequest)

            installer.removeGate?.complete(Unit)
            settle()

            assertFalse(state.isRemoving)
            assertEquals(SettingsPhase.Removed, state.phase)
        }

    @Test
    fun `a second remove while one is running is ignored`() =
        runRemove {
            installer.removeGate = CompletableDeferred()
            send(SourceSettingsEvent.Remove)

            send(SourceSettingsEvent.Remove)

            assertEquals(1, installer.removals.size)
        }

    @Test
    fun `a remove that fails shows why and the source stays`() =
        runRemove {
            installer.removeFailure = AppError.Storage("Secure storage is locked. Unlock the device and try again.")

            send(SourceSettingsEvent.Remove)

            assertEquals("Secure storage is locked. Unlock the device and try again.", state.message?.text)
            assertTrue(state.message!!.isError)
            assertEquals(SettingsPhase.Ready, state.phase)
            assertNull(state.navRequest)
            assertFalse(state.isRemoving)
            assertNotNull(installed.get(SOURCE_ID))
            assertEquals("https://my.example", text("url").value)
        }

    @Test
    fun `a remove can be tried again after it failed`() =
        runRemove {
            installer.removeFailure = AppError.Storage("Secure storage is locked.")
            send(SourceSettingsEvent.Remove)
            installer.removeFailure = null

            send(SourceSettingsEvent.Remove)

            assertEquals(SettingsPhase.Removed, state.phase)
            assertEquals(2, installer.removals.size)
        }

    @Test
    fun `the remove finishes and shows nothing when the reader leaves while it runs`() =
        runRemove {
            installer.removeGate = CompletableDeferred()
            send(SourceSettingsEvent.Remove)

            leave()
            installer.removeGate?.complete(Unit)
            settle()

            assertNull(installed.get(SOURCE_ID))
            assertEquals(emptyMap(), settings.all(SOURCE_ID))
            assertNull(state.navRequest)
            assertNull(state.message)
        }

    @Test
    fun `a failed remove shows no message when the reader left while it ran`() =
        runRemove {
            installer.removeGate = CompletableDeferred()
            installer.removeFailure = AppError.Storage("Secure storage is locked.")
            send(SourceSettingsEvent.Remove)

            leave()
            installer.removeGate?.complete(Unit)
            settle()

            assertNull(state.message)
            assertNotNull(installed.get(SOURCE_ID))
        }

    @Test
    fun `a message clears only when its id is shown`() =
        runRemove {
            installer.removeFailure = AppError.Storage("Secure storage is locked.")
            send(SourceSettingsEvent.Remove)
            val id = state.message!!.id

            send(SourceSettingsEvent.MessageShown(id + 1))
            assertNotNull(state.message)

            send(SourceSettingsEvent.MessageShown(id))
            assertNull(state.message)
        }

    @Test
    fun `a navigation request clears only when its id is handled`() =
        runRemove {
            send(SourceSettingsEvent.Remove)
            val id = state.navRequest!!.id

            send(SourceSettingsEvent.NavHandled(id + 1))
            assertNotNull(state.navRequest)

            send(SourceSettingsEvent.NavHandled(id))
            assertNull(state.navRequest)
            assertEquals(SettingsPhase.Removed, state.phase)
        }

    @Test
    fun `each message gets a new id`() =
        runRemove {
            installer.settingFailure = AppError.Storage("Could not save the setting.")
            send(SourceSettingsEvent.SetText("url", "https://a.example"))
            val first = state.message!!.id

            send(SourceSettingsEvent.SetText("url", "https://b.example"))

            assertTrue(state.message!!.id > first)
        }

    @Test
    fun `remove on a source that is already gone does nothing`() =
        runSourceSettingsTest(source = null) {
            send(SourceSettingsEvent.Remove)

            assertEquals(emptyList(), installer.removals)
            assertNull(state.navRequest)
        }
}
