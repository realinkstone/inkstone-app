package moe.boundless.feature.sources.settings

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val OPTIONS = listOf(SettingsOption("a", "A"), SettingsOption("b", "B"), SettingsOption("c", "C"))

private val SCHEMA =
    listOf(
        SettingsField.Toggle("flag", "Flag", default = true),
        SettingsField.Select("mode", "Mode", OPTIONS, default = "a"),
        SettingsField.MultiSelect("tags", "Tags", OPTIONS, default = listOf("a")),
        SettingsField.Text("url", "Server"),
    )

/** The switches, the single choice and the multiple choice of a source's form: written at once, as the text a script reads. */
class SourceSettingsChoiceTest {
    private fun runChoice(
        values: Map<String, String> = emptyMap(),
        block: suspend SourceSettingsFixture.() -> Unit,
    ) = runSourceSettingsTest(source = settingsSource(SCHEMA), values = values, block = block)

    private fun SourceSettingsFixture.checked() = (field("flag") as SettingsFieldUi.Toggle).checked

    private fun SourceSettingsFixture.selected() = (field("mode") as SettingsFieldUi.Select).selected

    private fun SourceSettingsFixture.chosen() = (field("tags") as SettingsFieldUi.MultiSelect).selected

    @Test
    fun `turning a switch off writes the text false`() =
        runChoice {
            send(SourceSettingsEvent.SetToggle("flag", false))

            assertEquals(listOf(Triple(SOURCE_ID, "flag", "false")), installer.settingWrites)
            assertEquals(false, checked())
        }

    @Test
    fun `turning a switch on writes the text true`() =
        runChoice(values = mapOf("flag" to "false")) {
            send(SourceSettingsEvent.SetToggle("flag", true))

            assertEquals(listOf(Triple(SOURCE_ID, "flag", "true")), installer.settingWrites)
            assertEquals(true, checked())
        }

    @Test
    fun `a switch event for a field that is not a switch writes nothing`() =
        runChoice {
            send(SourceSettingsEvent.SetToggle("mode", true))
            send(SourceSettingsEvent.SetToggle("nope", true))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `choosing an option writes its value`() =
        runChoice {
            send(SourceSettingsEvent.SetSelect("mode", "c"))

            assertEquals(listOf(Triple(SOURCE_ID, "mode", "c")), installer.settingWrites)
            assertEquals("c", selected())
        }

    @Test
    fun `a choice event for a field that is not a select writes nothing`() =
        runChoice {
            send(SourceSettingsEvent.SetSelect("flag", "b"))
            send(SourceSettingsEvent.SetSelect("nope", "b"))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `adding to a multi select writes a real JSON array`() =
        runChoice(values = mapOf("tags" to "[\"a\"]")) {
            send(SourceSettingsEvent.ToggleMulti("tags", "b"))

            assertEquals("[\"a\",\"b\"]", stored("tags"))
            assertEquals(listOf("a", "b"), chosen())
        }

    @Test
    fun `choosing a chosen value again takes it out`() =
        runChoice(values = mapOf("tags" to "[\"a\",\"b\"]")) {
            send(SourceSettingsEvent.ToggleMulti("tags", "a"))

            assertEquals("[\"b\"]", stored("tags"))
            assertEquals(listOf("b"), chosen())
        }

    @Test
    fun `taking out the last value writes an empty array that beats the default`() =
        runChoice(values = mapOf("tags" to "[\"a\"]")) {
            send(SourceSettingsEvent.ToggleMulti("tags", "a"))

            assertEquals("[]", stored("tags"))
            assertEquals(emptyList(), chosen())
        }

    @Test
    fun `an unset multi select starts from its declared default`() =
        runChoice {
            send(SourceSettingsEvent.ToggleMulti("tags", "b"))

            assertEquals("[\"a\",\"b\"]", stored("tags"))
        }

    @Test
    fun `a corrupted multi select starts again from empty`() =
        runChoice(values = mapOf("tags" to "not json")) {
            send(SourceSettingsEvent.ToggleMulti("tags", "c"))

            assertEquals("[\"c\"]", stored("tags"))
        }

    @Test
    fun `two quick taps both count even while the first write is still running`() =
        runChoice(values = mapOf("tags" to "[]")) {
            installer.settingGate = CompletableDeferred()
            viewModel.onEvent(SourceSettingsEvent.ToggleMulti("tags", "a"))
            viewModel.onEvent(SourceSettingsEvent.ToggleMulti("tags", "b"))
            settle()

            installer.settingGate?.complete(Unit)
            settle()

            assertEquals("[\"a\",\"b\"]", stored("tags"))
            assertEquals(2, installer.settingWrites.size)
        }

    @Test
    fun `tapping the same value twice quickly puts it back`() =
        runChoice(values = mapOf("tags" to "[]")) {
            viewModel.onEvent(SourceSettingsEvent.ToggleMulti("tags", "a"))
            viewModel.onEvent(SourceSettingsEvent.ToggleMulti("tags", "a"))
            settle()

            assertEquals("[]", stored("tags"))
        }

    @Test
    fun `a multi event for a field that is not a multi select writes nothing`() =
        runChoice {
            send(SourceSettingsEvent.ToggleMulti("mode", "a"))
            send(SourceSettingsEvent.ToggleMulti("nope", "a"))

            assertEquals(emptyList(), installer.settingWrites)
        }

    @Test
    fun `a refused switch write keeps the old position and says why`() =
        runChoice(values = mapOf("flag" to "true")) {
            installer.settingFailure = AppError.Storage("Could not save the setting.")

            send(SourceSettingsEvent.SetToggle("flag", false))

            assertEquals(true, checked())
            assertEquals("Could not save the setting.", state.message?.text)
            assertTrue(state.message!!.isError)
        }

    @Test
    fun `a refused choice keeps the old choice`() =
        runChoice(values = mapOf("mode" to "b")) {
            installer.settingFailure = AppError.Storage("Could not save the setting.")

            send(SourceSettingsEvent.SetSelect("mode", "c"))

            assertEquals("b", selected())
            assertEquals("b", stored("mode"))
        }

    @Test
    fun `a refused multi select write keeps the old selection`() =
        runChoice(values = mapOf("tags" to "[\"a\"]")) {
            installer.settingFailure = AppError.Storage("Could not save the setting.")

            send(SourceSettingsEvent.ToggleMulti("tags", "b"))

            assertEquals(listOf("a"), chosen())
            assertEquals("[\"a\"]", stored("tags"))
        }

    @Test
    fun `a choice finishes and shows nothing when the reader leaves while it runs`() =
        runChoice {
            installer.settingGate = CompletableDeferred()
            viewModel.onEvent(SourceSettingsEvent.SetSelect("mode", "b"))
            settle()

            leave()
            installer.settingGate?.complete(Unit)
            settle()

            assertEquals("b", stored("mode"))
            assertNull(state.message)
        }
}
