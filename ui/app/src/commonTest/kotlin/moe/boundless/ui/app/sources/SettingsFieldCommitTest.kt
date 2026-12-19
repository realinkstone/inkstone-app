package moe.boundless.ui.app.sources

import moe.boundless.core.model.SettingsOption
import moe.boundless.feature.sources.settings.SettingsFieldUi
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsFieldCommitTest {
    private fun plain(
        value: String,
        isSet: Boolean = value.isNotEmpty(),
    ) = SettingsFieldUi.Text(key = "server", label = "Server", placeholder = null, secure = false, value = value, isSet = isSet)

    private fun secret(isSet: Boolean) =
        SettingsFieldUi.Text(key = "token", label = "Token", placeholder = null, secure = true, value = "", isSet = isSet)

    @Test
    fun `a plain field sends nothing when the text did not change`() {
        assertNull(plain("https://a.example").commitOf("https://a.example"))
    }

    @Test
    fun `a plain field sends the changed text and keeps its box`() {
        val commit = plain("https://a.example").commitOf("https://b.example")

        assertEquals(SourceSettingsEvent.SetText("server", "https://b.example"), commit?.event)
        assertFalse(commit!!.clearBox)
    }

    @Test
    fun `a plain field emptied by the reader sends the empty text`() {
        val commit = plain("https://a.example").commitOf("")

        assertEquals(SourceSettingsEvent.SetText("server", ""), commit?.event)
    }

    @Test
    fun `an untouched plain field that was empty sends nothing`() {
        assertNull(plain("").commitOf(""))
    }

    @Test
    fun `a secure field sends nothing for an empty box even with a secret saved`() {
        assertNull(secret(isSet = true).commitOf(""))
        assertNull(secret(isSet = false).commitOf(""))
    }

    @Test
    fun `a secure field sends the typed text and empties its box`() {
        val commit = secret(isSet = false).commitOf("hunter2")

        assertEquals(SourceSettingsEvent.SetText("token", "hunter2"), commit?.event)
        assertTrue(commit!!.clearBox)
    }

    @Test
    fun `typing a new secret over a saved one replaces it`() {
        val commit = secret(isSet = true).commitOf("new")

        assertEquals(SourceSettingsEvent.SetText("token", "new"), commit?.event)
        assertTrue(commit!!.clearBox)
    }

    @Test
    fun `the Remove saved value action sends an empty value for the key`() {
        assertEquals(SourceSettingsEvent.SetText("token", ""), secret(isSet = true).removeSavedValueEvent())
    }

    @Test
    fun `only a secure field with a value saved offers Remove saved value`() {
        assertTrue(secret(isSet = true).offersRemoveSaved())
        assertFalse(secret(isSet = false).offersRemoveSaved())
        assertFalse(plain("https://a.example", isSet = true).offersRemoveSaved())
    }

    @Test
    fun `a select marks the one chosen option`() {
        val field =
            SettingsFieldUi.Select(
                "quality",
                "Quality",
                listOf(SettingsOption("hd", "HD"), SettingsOption("sd", "SD")),
                selected = "hd",
            )

        assertTrue(field.isOptionSelected("hd"))
        assertFalse(field.isOptionSelected("sd"))
    }

    @Test
    fun `a multi select marks every chosen option`() {
        val field = SettingsFieldUi.MultiSelect("langs", "Languages", emptyList(), selected = listOf("en", "ja"))

        assertTrue(field.isOptionSelected("en"))
        assertTrue(field.isOptionSelected("ja"))
        assertFalse(field.isOptionSelected("fr"))
    }

    @Test
    fun `a tap on a select option sets it and a tap on a multi select option toggles it`() {
        val select = SettingsFieldUi.Select("quality", "Quality", emptyList(), selected = "hd")
        val multi = SettingsFieldUi.MultiSelect("langs", "Languages", emptyList(), selected = listOf("en"))

        assertEquals(SourceSettingsEvent.SetSelect("quality", "sd"), select.optionEvent("sd"))
        assertEquals(SourceSettingsEvent.ToggleMulti("langs", "en"), multi.optionEvent("en"))
        assertEquals(SourceSettingsEvent.ToggleMulti("langs", "fr"), multi.optionEvent("fr"))
    }

    @Test
    fun `fields without options have no option events and no marks`() {
        val toggle = SettingsFieldUi.Toggle("covers", "Covers", checked = true)

        assertNull(toggle.optionEvent("x"))
        assertFalse(toggle.isOptionSelected("x"))
        assertNull(plain("a").optionEvent("x"))
    }
}
