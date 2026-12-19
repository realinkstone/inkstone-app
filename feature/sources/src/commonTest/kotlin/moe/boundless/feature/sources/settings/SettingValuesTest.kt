package moe.boundless.feature.sources.settings

import moe.boundless.feature.sources.settings.form.readMultiSelectSetting
import moe.boundless.feature.sources.settings.form.readToggleSetting
import moe.boundless.feature.sources.settings.form.toggledSelection
import moe.boundless.feature.sources.settings.form.writeMultiSelectSetting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The read helpers of the Dart `settings_field_test`, and the write that pairs with them. */
class SettingValuesTest {
    @Test
    fun `an unset toggle falls back to the declared default`() {
        assertTrue(readToggleSetting(null, true))
        assertFalse(readToggleSetting(null, false))
    }

    @Test
    fun `an unset toggle with no default is off`() {
        assertFalse(readToggleSetting(null, null))
    }

    @Test
    fun `a stored toggle overrides the default`() {
        assertFalse(readToggleSetting("false", true))
        assertTrue(readToggleSetting("true", false))
    }

    @Test
    fun `a toggle is on only for the exact text true`() {
        assertFalse(readToggleSetting("True", true))
        assertFalse(readToggleSetting("1", true))
        assertFalse(readToggleSetting("", true))
        assertFalse(readToggleSetting("yes", null))
    }

    @Test
    fun `an unset multi select falls back to the declared default`() {
        assertEquals(listOf("a"), readMultiSelectSetting(null, listOf("a")))
    }

    @Test
    fun `an unset multi select with no default is empty`() {
        assertEquals(emptyList(), readMultiSelectSetting(null, null))
    }

    @Test
    fun `a stored JSON array round trips`() {
        assertEquals(listOf("a", "b"), readMultiSelectSetting("[\"a\",\"b\"]", null))
    }

    @Test
    fun `a stored empty array beats the default`() {
        assertEquals(emptyList(), readMultiSelectSetting("[]", listOf("a")))
    }

    @Test
    fun `a corrupted multi select reads as empty and not as the default`() {
        assertEquals(emptyList(), readMultiSelectSetting("not json", listOf("a")))
        assertEquals(emptyList(), readMultiSelectSetting("", listOf("a")))
        assertEquals(emptyList(), readMultiSelectSetting("[\"a\"", listOf("a")))
    }

    @Test
    fun `a stored value that is not an array reads as empty`() {
        assertEquals(emptyList(), readMultiSelectSetting("{\"not\":\"a list\"}", listOf("a")))
        assertEquals(emptyList(), readMultiSelectSetting("null", listOf("a")))
        assertEquals(emptyList(), readMultiSelectSetting("\"a\"", listOf("a")))
    }

    @Test
    fun `entries that are not strings are skipped`() {
        assertEquals(listOf("a", "b"), readMultiSelectSetting("[\"a\",1,null,true,{},[],\"b\"]", null))
    }

    @Test
    fun `a multi select is written as a real JSON array`() {
        assertEquals("[\"a\",\"b\"]", writeMultiSelectSetting(listOf("a", "b")))
        assertEquals("[]", writeMultiSelectSetting(emptyList()))
    }

    @Test
    fun `what is written reads back unchanged even with quotes and commas`() {
        val values = listOf("a,b", "say \"hi\"", "back\\slash", "café")

        assertEquals(values, readMultiSelectSetting(writeMultiSelectSetting(values), null))
    }

    @Test
    fun `toggling adds a value at the end`() {
        assertEquals(listOf("a", "b"), toggledSelection(listOf("a"), "b"))
    }

    @Test
    fun `toggling a chosen value takes it out`() {
        assertEquals(listOf("b"), toggledSelection(listOf("a", "b"), "a"))
    }

    @Test
    fun `toggling treats a repeated entry as one`() {
        assertEquals(listOf("b"), toggledSelection(listOf("a", "a", "b"), "a"))
        assertEquals(listOf("a", "b"), toggledSelection(listOf("a", "a"), "b"))
    }
}
