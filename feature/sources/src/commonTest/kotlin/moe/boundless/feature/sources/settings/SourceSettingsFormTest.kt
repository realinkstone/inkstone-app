package moe.boundless.feature.sources.settings

import moe.boundless.core.common.AppError
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val OPTIONS = listOf(SettingsOption("a", "A"), SettingsOption("b", "B"), SettingsOption("c", "C"))

/** The fields a source declares as the screen shows them: grouping, one entry per key and the stored values. */
class SourceSettingsFormTest {
    private fun runForm(
        schema: List<SettingsField>,
        values: Map<String, String> = emptyMap(),
        block: suspend SourceSettingsFixture.() -> Unit,
    ) = runSourceSettingsTest(source = settingsSource(schema), values = values, block = block)

    @Test
    fun `a schema with no fields has no groups`() =
        runForm(emptyList()) {
            assertEquals(emptyList(), state.groups)
        }

    @Test
    fun `fields before the first section land in an untitled leading group`() =
        runForm(
            listOf(
                SettingsField.Text("a", "A"),
                SettingsField.Section("Login"),
                SettingsField.Text("b", "B"),
            ),
        ) {
            assertEquals(listOf(null, "Login"), state.groups.map { it.title })
            assertEquals(listOf(listOf("a"), listOf("b")), state.groups.map { group -> group.fields.map { it.key } })
        }

    @Test
    fun `a schema with no sections is one untitled group`() =
        runForm(listOf(SettingsField.Text("a", "A"), SettingsField.Toggle("b", "B"))) {
            assertEquals(1, state.groups.size)
            assertNull(state.groups.single().title)
        }

    @Test
    fun `a trailing section with nothing after it is dropped`() =
        runForm(listOf(SettingsField.Text("a", "A"), SettingsField.Section("Empty"))) {
            assertEquals(1, state.groups.size)
        }

    @Test
    fun `a schema that repeats a key lists the field once and the first one wins`() =
        runForm(
            listOf(
                SettingsField.Text("url", "First"),
                SettingsField.Section("More"),
                SettingsField.Text("url", "Second"),
                SettingsField.Toggle("flag", "Flag"),
            ),
        ) {
            val fields = state.groups.flatMap { it.fields }

            assertEquals(listOf("url", "flag"), fields.map { it.key })
            assertEquals("First", fields.first().label)
        }

    @Test
    fun `a section left empty by a repeated key is dropped`() =
        runForm(
            listOf(
                SettingsField.Text("url", "First"),
                SettingsField.Section("Again"),
                SettingsField.Text("url", "Second"),
            ),
        ) {
            assertEquals(listOf(null), state.groups.map { it.title })
        }

    @Test
    fun `a key shared by two kinds of field keeps the first kind`() =
        runForm(listOf(SettingsField.Text("x", "As text"), SettingsField.Toggle("x", "As switch"))) {
            assertIs<SettingsFieldUi.Text>(
                state.groups
                    .single()
                    .fields
                    .single(),
            )
        }

    @Test
    fun `a plain text field shows its stored value`() =
        runForm(
            listOf(SettingsField.Text("url", "Server", placeholder = "https://your.example")),
            values = mapOf("url" to "https://my.example"),
        ) {
            val field = text("url")

            assertEquals("https://my.example", field.value)
            assertTrue(field.isSet)
            assertFalse(field.secure)
            assertEquals("Server", field.label)
            assertEquals("https://your.example", field.placeholder)
        }

    @Test
    fun `a plain text field with nothing stored is empty and not set`() =
        runForm(listOf(SettingsField.Text("url", "Server"))) {
            assertEquals("", text("url").value)
            assertFalse(text("url").isSet)
        }

    @Test
    fun `a secure text field shows no value and says one is saved`() =
        runForm(listOf(SettingsField.Text("token", "Token", secure = true)), values = mapOf("token" to "hunter2")) {
            assertEquals("", text("token").value)
            assertTrue(text("token").isSet)
            assertTrue(text("token").secure)
        }

    @Test
    fun `a secure text field with nothing saved is not set`() =
        runForm(listOf(SettingsField.Text("token", "Token", secure = true))) {
            assertEquals("", text("token").value)
            assertFalse(text("token").isSet)
        }

    @Test
    fun `a secure field with an empty stored value is not set`() =
        runForm(listOf(SettingsField.Text("token", "Token", secure = true)), values = mapOf("token" to "")) {
            assertFalse(text("token").isSet)
        }

    @Test
    fun `a toggle shows its stored text`() =
        runForm(
            listOf(SettingsField.Toggle("a", "A", default = true), SettingsField.Toggle("b", "B")),
            values =
                mapOf(
                    "a" to "false",
                    "b" to "true",
                ),
        ) {
            assertEquals(false, (field("a") as SettingsFieldUi.Toggle).checked)
            assertEquals(true, (field("b") as SettingsFieldUi.Toggle).checked)
        }

    @Test
    fun `an unset toggle shows its declared default else off`() =
        runForm(listOf(SettingsField.Toggle("a", "A", default = true), SettingsField.Toggle("b", "B"))) {
            assertEquals(true, (field("a") as SettingsFieldUi.Toggle).checked)
            assertEquals(false, (field("b") as SettingsFieldUi.Toggle).checked)
        }

    @Test
    fun `a select shows the stored choice else the default else nothing`() =
        runForm(
            listOf(
                SettingsField.Select("a", "A", OPTIONS, default = "b"),
                SettingsField.Select("b", "B", OPTIONS, default = "b"),
                SettingsField.Select("c", "C", OPTIONS),
            ),
            values = mapOf("a" to "c"),
        ) {
            assertEquals("c", (field("a") as SettingsFieldUi.Select).selected)
            assertEquals("b", (field("b") as SettingsFieldUi.Select).selected)
            assertEquals("", (field("c") as SettingsFieldUi.Select).selected)
            assertEquals(OPTIONS, (field("a") as SettingsFieldUi.Select).options)
        }

    @Test
    fun `a multi select shows the stored array else the default else nothing`() =
        runForm(
            listOf(
                SettingsField.MultiSelect("a", "A", OPTIONS, default = listOf("c")),
                SettingsField.MultiSelect("b", "B", OPTIONS, default = listOf("c")),
                SettingsField.MultiSelect("c", "C", OPTIONS),
            ),
            values = mapOf("a" to "[\"a\",\"b\"]"),
        ) {
            assertEquals(listOf("a", "b"), (field("a") as SettingsFieldUi.MultiSelect).selected)
            assertEquals(listOf("c"), (field("b") as SettingsFieldUi.MultiSelect).selected)
            assertEquals(emptyList(), (field("c") as SettingsFieldUi.MultiSelect).selected)
        }

    @Test
    fun `a corrupted multi select shows nothing chosen and does not fail the screen`() =
        runForm(
            listOf(SettingsField.MultiSelect("a", "A", OPTIONS, default = listOf("c"))),
            values = mapOf("a" to "not json"),
        ) {
            assertEquals(SettingsPhase.Ready, state.phase)
            assertEquals(emptyList(), (field("a") as SettingsFieldUi.MultiSelect).selected)
        }

    @Test
    fun `an option repeated in a select is listed once`() =
        runForm(
            listOf(
                SettingsField.Select(
                    "a",
                    "A",
                    listOf(SettingsOption("x", "First"), SettingsOption("x", "Second"), SettingsOption("y", "Y")),
                ),
            ),
        ) {
            assertEquals(listOf(SettingsOption("x", "First"), SettingsOption("y", "Y")), (field("a") as SettingsFieldUi.Select).options)
        }

    @Test
    fun `a value changed elsewhere shows at once`() =
        runForm(listOf(SettingsField.Text("url", "Server"))) {
            settings.set(SOURCE_ID, "url", "https://elsewhere.example")
            settle()

            assertEquals("https://elsewhere.example", text("url").value)
        }

    @Test
    fun `a secret never appears in any state`() =
        runForm(
            listOf(SettingsField.Text("token", "Token", secure = true), SettingsField.Text("url", "Server")),
            values = mapOf("token" to "hunter2"),
        ) {
            recordStates()
            settle()

            send(SourceSettingsEvent.SetText("token", "n3w-s3cret"))
            send(SourceSettingsEvent.SetText("url", "https://a.example"))
            send(SourceSettingsEvent.SetText("token", ""))

            assertTrue(seen.isNotEmpty())
            val everything = seen.joinToString(" ") { it.toString() }
            assertFalse("hunter2" in everything)
            assertFalse("n3w-s3cret" in everything)
        }

    @Test
    fun `a secret saved in a failing store never appears in a message`() =
        runForm(listOf(SettingsField.Text("token", "Token", secure = true)), values = mapOf("token" to "hunter2")) {
            recordStates()
            settle()
            installer.settingFailure = AppError.Storage("Secure storage is locked.")

            send(SourceSettingsEvent.SetText("token", "n3w-s3cret"))

            assertFalse("n3w-s3cret" in seen.joinToString(" ") { it.toString() })
            assertEquals("Secure storage is locked.", state.message?.text)
        }
}
