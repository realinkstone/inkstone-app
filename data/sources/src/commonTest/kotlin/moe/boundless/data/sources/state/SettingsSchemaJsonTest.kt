package moe.boundless.data.sources.state

import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption
import kotlin.test.Test
import kotlin.test.assertEquals

/** Ports the settings schema group of `extensions_store_test.dart`: a schema survives the column it is kept in. */
class SettingsSchemaJsonTest {
    private fun roundTrip(schema: List<SettingsField>): List<SettingsField> = SettingsSchemaJson.decode(SettingsSchemaJson.encode(schema))

    @Test
    fun `an empty schema round trips as empty`() {
        assertEquals(emptyList(), roundTrip(emptyList()))
    }

    @Test
    fun `a real schema round trips field for field`() {
        val schema =
            listOf(
                SettingsField.Section("Server"),
                SettingsField.Text("serverUrl", "Server URL", placeholder = "https://your-komga.example"),
                SettingsField.Text("password", "Password", secure = true),
            )

        val decoded = roundTrip(schema)

        assertEquals(schema, decoded)
        assertEquals(true, (decoded[2] as SettingsField.Text).secure)
        assertEquals("https://your-komga.example", (decoded[1] as SettingsField.Text).placeholder)
    }

    @Test
    fun `toggles selects and multi selects keep their defaults and options`() {
        val options = listOf(SettingsOption("en", "English"), SettingsOption("fr", "French"))
        val schema =
            listOf(
                SettingsField.Toggle("nsfw", "Adult", default = true),
                SettingsField.Toggle("plain", "Plain"),
                SettingsField.Select("lang", "Language", options, default = "fr"),
                SettingsField.MultiSelect("langs", "Languages", options, default = listOf("en", "fr")),
                SettingsField.MultiSelect("none", "None", options),
            )

        assertEquals(schema, roundTrip(schema))
    }

    @Test
    fun `a text secure flag that is false is left out and reads back false`() {
        val text = SettingsSchemaJson.encode(listOf(SettingsField.Text("k", "Key")))

        assertEquals(false, "secure" in text)
        assertEquals(false, (SettingsSchemaJson.decode(text).single() as SettingsField.Text).secure)
    }

    @Test
    fun `text that is not a json array reads as an empty schema`() {
        assertEquals(emptyList(), SettingsSchemaJson.decode(""))
        assertEquals(emptyList(), SettingsSchemaJson.decode("not json"))
        assertEquals(emptyList(), SettingsSchemaJson.decode("{\"type\":\"text\"}"))
    }

    @Test
    fun `a field with no key is dropped and the others are kept`() {
        val text = """[{"type":"text","label":"No key"},{"type":"toggle","key":"on","label":"On"},"junk",{"type":"section","label":"S"}]"""

        assertEquals(listOf(SettingsField.Toggle("on", "On"), SettingsField.Section("S")), SettingsSchemaJson.decode(text))
    }

    @Test
    fun `an unknown type reads as text as the Dart fromJson does`() {
        val text = """[{"type":"slider","key":"k","label":"L"}]"""

        assertEquals(listOf(SettingsField.Text("k", "L")), SettingsSchemaJson.decode(text))
    }

    @Test
    fun `an option value that is a number reads as its text and a missing label falls back to the value`() {
        val text = """[{"type":"select","key":"k","label":"L","options":[{"value":3},{"value":"x","label":"Ex"}],"default":3}]"""

        val field = SettingsSchemaJson.decode(text).single() as SettingsField.Select

        assertEquals(listOf(SettingsOption("3", "3"), SettingsOption("x", "Ex")), field.options)
        assertEquals("3", field.default)
    }

    @Test
    fun `a toggle default that is not a boolean reads as no default`() {
        val text = """[{"type":"toggle","key":"k","label":"L","default":"yes"}]"""

        assertEquals(listOf(SettingsField.Toggle("k", "L", default = null)), SettingsSchemaJson.decode(text))
    }
}
