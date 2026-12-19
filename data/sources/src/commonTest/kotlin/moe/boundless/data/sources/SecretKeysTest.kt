package moe.boundless.data.sources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SecretKeysTest {
    @Test
    fun `a key starts with its sources prefix`() {
        assertTrue(SecretKeys.setting("komga", "password").startsWith(SecretKeys.settingsOf("komga")))
    }

    @Test
    fun `a slash in an id cannot make one sources prefix cover another`() {
        val outer = SecretKeys.settingsOf("a")
        val inner = SecretKeys.setting("a/b", "password")

        assertFalse(inner.startsWith(outer))
    }

    @Test
    fun `an id that starts with another id is not covered by its prefix`() {
        assertFalse(SecretKeys.setting("ab", "k").startsWith(SecretKeys.settingsOf("a")))
    }

    @Test
    fun `settings and state never share a key`() {
        assertNotEquals(SecretKeys.setting("a", "k"), SecretKeys.state("a"))
    }

    @Test
    fun `the state of one source is one key and never another sources key`() {
        assertNotEquals(SecretKeys.state("a"), SecretKeys.state("a/b"))
        assertNotEquals(SecretKeys.state("a"), SecretKeys.state("ab"))
    }

    @Test
    fun `plain ids stay readable and other characters are escaped`() {
        assertEquals("source-state/komga.example~1", SecretKeys.state("komga.example~1"))
        assertEquals("source-state/a%2Fb", SecretKeys.state("a/b"))
        assertEquals("source-setting/a/to%20ken", SecretKeys.setting("a", "to ken"))
        assertEquals("session-cookies/https%3A%2F%2Fa.example%3A8080", SecretKeys.sessionCookies("https://a.example:8080"))
    }

    @Test
    fun `non ascii text is escaped byte by byte`() {
        assertEquals("source-setting/a/caf%C3%A9", SecretKeys.setting("a", "café"))
        assertEquals("source-state/caf%C3%A9", SecretKeys.state("café"))
    }

    @Test
    fun `every session cookie key starts with the shared prefix`() {
        assertTrue(SecretKeys.sessionCookies("https://a.example").startsWith(SecretKeys.ALL_SESSION_COOKIES))
    }
}
