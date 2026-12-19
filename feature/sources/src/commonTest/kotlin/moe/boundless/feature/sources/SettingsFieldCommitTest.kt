package moe.boundless.feature.sources

import moe.boundless.feature.sources.settings.SettingsFieldUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SettingsFieldCommitTest {
    private fun secure(isSet: Boolean) =
        SettingsFieldUi.Text(key = "token", label = "Token", placeholder = null, secure = true, value = "", isSet = isSet)

    private fun plain(value: String) =
        SettingsFieldUi.Text(key = "url", label = "Server", placeholder = null, secure = false, value = value, isSet = value.isNotEmpty())

    @Test
    fun `an untouched secure box commits nothing so a saved secret survives a focus change`() {
        assertNull(secure(isSet = true).textToCommit(""))
    }

    @Test
    fun `an empty secure box commits nothing when no secret is saved`() {
        assertNull(secure(isSet = false).textToCommit(""))
    }

    @Test
    fun `a typed secret commits as typed`() {
        assertEquals("s3cret", secure(isSet = false).textToCommit("s3cret"))
        assertEquals("s3cret", secure(isSet = true).textToCommit("s3cret"))
    }

    @Test
    fun `a plain box commits a changed text`() {
        assertEquals("https://b.example", plain("https://a.example").textToCommit("https://b.example"))
    }

    @Test
    fun `a plain box commits nothing when the text is as it was`() {
        assertNull(plain("https://a.example").textToCommit("https://a.example"))
    }

    @Test
    fun `a plain box can be emptied`() {
        assertEquals("", plain("https://a.example").textToCommit(""))
    }

    @Test
    fun `an empty plain box that was empty commits nothing`() {
        assertNull(plain("").textToCommit(""))
    }
}
