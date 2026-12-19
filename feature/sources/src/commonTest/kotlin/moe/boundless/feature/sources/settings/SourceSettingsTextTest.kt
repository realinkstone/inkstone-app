package moe.boundless.feature.sources.settings

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SettingsField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val SCHEMA =
    listOf(
        SettingsField.Text("url", "Server"),
        SettingsField.Text("token", "Token", secure = true),
        SettingsField.Toggle("flag", "Flag"),
    )

/** Committing a text field: plain and secure, the unchanged blur, the Remove saved value action and a refused write. */
class SourceSettingsTextTest {
    private fun runText(
        values: Map<String, String> = emptyMap(),
        block: suspend SourceSettingsFixture.() -> Unit,
    ) = runSourceSettingsTest(source = settingsSource(SCHEMA), values = values, block = block)

    @Test
    fun `a changed plain text is written once through the installer`() =
        runText {
            send(SourceSettingsEvent.SetText("url", "https://my.example"))

            assertEquals(listOf(Triple(SOURCE_ID, "url", "https://my.example")), installer.settingWrites)
            assertEquals("https://my.example", text("url").value)
            assertTrue(text("url").isSet)
            assertNull(state.message)
        }

    @Test
    fun `a plain text equal to the stored text writes nothing`() =
        runText(values = mapOf("url" to "https://my.example")) {
            send(SourceSettingsEvent.SetText("url", "https://my.example"))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `an unchanged blur on a field with no stored row writes nothing`() =
        runText {
            send(SourceSettingsEvent.SetText("url", ""))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `a plain text can be emptied`() =
        runText(values = mapOf("url" to "https://my.example")) {
            send(SourceSettingsEvent.SetText("url", ""))

            assertEquals(listOf(Triple(SOURCE_ID, "url", "")), installer.settingWrites)
            assertEquals("", text("url").value)
            assertFalse(text("url").isSet)
        }

    @Test
    fun `sending the same changed text twice writes it once`() =
        runText {
            send(SourceSettingsEvent.SetText("url", "https://my.example"))
            send(SourceSettingsEvent.SetText("url", "https://my.example"))

            assertEquals(1, installer.settingWrites.size)
        }

    @Test
    fun `a typed secret is written and the field then says one is saved`() =
        runText {
            send(SourceSettingsEvent.SetText("token", "hunter2"))

            assertEquals(listOf(Triple(SOURCE_ID, "token", "hunter2")), installer.settingWrites)
            assertEquals("", text("token").value)
            assertTrue(text("token").isSet)
        }

    @Test
    fun `a new secret replaces the saved one`() =
        runText(values = mapOf("token" to "hunter2")) {
            send(SourceSettingsEvent.SetText("token", "other"))

            assertEquals("other", stored("token"))
            assertTrue(text("token").isSet)
        }

    @Test
    fun `a secure text equal to the stored secret writes nothing`() =
        runText(values = mapOf("token" to "hunter2")) {
            send(SourceSettingsEvent.SetText("token", "hunter2"))

            assertEquals(emptyList(), installer.settingWrites)
            assertTrue(text("token").isSet)
        }

    @Test
    fun `an empty text on a set secure field removes the saved value`() =
        runText(values = mapOf("token" to "hunter2")) {
            send(SourceSettingsEvent.SetText("token", ""))

            assertEquals(listOf(Triple(SOURCE_ID, "token", "")), installer.settingWrites)
            assertFalse(text("token").isSet)
            assertEquals("", text("token").value)
        }

    @Test
    fun `removing a saved value keeps its row as an empty value`() =
        runText(values = mapOf("token" to "hunter2")) {
            send(SourceSettingsEvent.SetText("token", ""))

            assertEquals("", stored("token"))
            assertEquals(mapOf("token" to ""), settings.all(SOURCE_ID))
        }

    @Test
    fun `an empty text on a secure field that is not set writes nothing`() =
        runText {
            send(SourceSettingsEvent.SetText("token", ""))

            assertEquals(emptyList(), installer.settingWrites)
            assertNull(stored("token"))
        }

    @Test
    fun `a field removed of its secret can be given a new one`() =
        runText(values = mapOf("token" to "hunter2")) {
            send(SourceSettingsEvent.SetText("token", ""))
            send(SourceSettingsEvent.SetText("token", "again"))

            assertEquals("again", stored("token"))
            assertTrue(text("token").isSet)
        }

    @Test
    fun `a text for a key the source does not declare writes nothing`() =
        runText {
            send(SourceSettingsEvent.SetText("nope", "x"))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `a text for a field that is not a text field writes nothing`() =
        runText {
            send(SourceSettingsEvent.SetText("flag", "true"))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `a refused write is an error message and the field keeps its old value`() =
        runText(values = mapOf("url" to "https://old.example")) {
            installer.settingFailure = AppError.Storage("Could not save the setting. The device storage may be full.")

            send(SourceSettingsEvent.SetText("url", "https://new.example"))

            assertEquals("Could not save the setting. The device storage may be full.", state.message?.text)
            assertTrue(state.message!!.isError)
            assertEquals("https://old.example", text("url").value)
            assertEquals("https://old.example", stored("url"))
        }

    @Test
    fun `a refused secret write keeps the field set and shows the failure`() =
        runText(values = mapOf("token" to "hunter2")) {
            installer.settingFailure = AppError.Storage("Secure storage is locked.")

            send(SourceSettingsEvent.SetText("token", "other"))

            assertEquals("Secure storage is locked.", state.message?.text)
            assertTrue(text("token").isSet)
            assertEquals("hunter2", stored("token"))
        }

    @Test
    fun `a refused removal of a saved value leaves it set`() =
        runText(values = mapOf("token" to "hunter2")) {
            installer.settingFailure = AppError.Storage("Secure storage is locked.")

            send(SourceSettingsEvent.SetText("token", ""))

            assertTrue(text("token").isSet)
            assertEquals("hunter2", stored("token"))
        }

    @Test
    fun `a store that refuses the write fails it the same way`() =
        runText(values = mapOf("url" to "https://old.example")) {
            settings.failure = AppError.Storage("Could not save the setting.")

            send(SourceSettingsEvent.SetText("url", "https://new.example"))

            assertEquals("Could not save the setting.", state.message?.text)
            assertEquals("https://old.example", text("url").value)
        }

    @Test
    fun `a write that succeeds after a failure shows no stale message`() =
        runText {
            installer.settingFailure = AppError.Storage("Secure storage is locked.")
            send(SourceSettingsEvent.SetText("url", "https://a.example"))
            send(SourceSettingsEvent.MessageShown(state.message!!.id))
            installer.settingFailure = null

            send(SourceSettingsEvent.SetText("url", "https://a.example"))

            assertNull(state.message)
            assertEquals("https://a.example", text("url").value)
        }

    @Test
    fun `the write finishes and shows nothing when the reader leaves while it runs`() =
        runText {
            installer.settingGate = CompletableDeferred()
            viewModel.onEvent(SourceSettingsEvent.SetText("url", "https://my.example"))
            settle()
            assertEquals(1, installer.settingWrites.size)

            leave()
            installer.settingGate?.complete(Unit)
            settle()

            assertEquals("https://my.example", stored("url"))
            assertNull(state.message)
        }

    @Test
    fun `a refused write shows no message when the reader left while it ran`() =
        runText {
            installer.settingGate = CompletableDeferred()
            installer.settingFailure = AppError.Storage("Secure storage is locked.")
            viewModel.onEvent(SourceSettingsEvent.SetText("url", "https://my.example"))
            settle()

            leave()
            installer.settingGate?.complete(Unit)
            settle()

            assertNull(state.message)
        }
}
