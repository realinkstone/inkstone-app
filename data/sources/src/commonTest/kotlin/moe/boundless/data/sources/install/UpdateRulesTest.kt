package moe.boundless.data.sources.install

import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.fakes.sourceListing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When a listing is an update, and which hosts an update newly allows. */
class UpdateRulesTest {
    private val installed = installedSource("ext", version = "1.0.0").copy(sha256 = "aaa")

    @Test
    fun `a different version is an update`() {
        assertTrue(hasUpdate(installed, sourceListing("ext", version = "1.0.1", sha256 = "aaa")))
        assertTrue(hasUpdate(installed, sourceListing("ext", version = "0.9.0", sha256 = null)))
    }

    @Test
    fun `the same version and the same digest is not an update`() {
        assertFalse(hasUpdate(installed, sourceListing("ext", version = "1.0.0", sha256 = "aaa")))
    }

    @Test
    fun `the same version with a different digest is a republish and an update`() {
        assertTrue(hasUpdate(installed, sourceListing("ext", version = "1.0.0", sha256 = "bbb")))
    }

    @Test
    fun `a listing with no digest cannot show a republish`() {
        assertFalse(hasUpdate(installed, sourceListing("ext", version = "1.0.0", sha256 = null)))
    }

    @Test
    fun `an installed source with no digest heals once against a listing that has one`() {
        val legacy = installed.copy(sha256 = null)

        assertTrue(hasUpdate(legacy, sourceListing("ext", version = "1.0.0", sha256 = "aaa")))
        assertFalse(hasUpdate(legacy, sourceListing("ext", version = "1.0.0", sha256 = null)))
    }

    @Test
    fun `digests are compared as the repository wrote them`() {
        assertTrue(hasUpdate(installed, sourceListing("ext", version = "1.0.0", sha256 = "AAA")))
    }

    @Test
    fun `an empty previous list is unrestricted already so nothing widens`() {
        assertEquals(emptyList(), newlyAllowedHosts(emptyList(), listOf("a.example")))
        assertEquals(emptyList(), newlyAllowedHosts(emptyList(), emptyList()))
    }

    @Test
    fun `a listed previous list with an empty new one widens to any host`() {
        assertEquals(listOf("any host"), newlyAllowedHosts(listOf("a.example"), emptyList()))
    }

    @Test
    fun `only the hosts no earlier pattern covers are reported`() {
        val gained = newlyAllowedHosts(listOf("a.example", "*.cdn.example"), listOf("a.example", "img.cdn.example", "b.example"))

        assertEquals(listOf("b.example"), gained)
    }

    @Test
    fun `a reordered or identical list gains nothing`() {
        assertEquals(emptyList(), newlyAllowedHosts(listOf("a.example", "b.example"), listOf("b.example", "a.example")))
    }

    @Test
    fun `a wildcard that the old list did not cover is a gain`() {
        assertEquals(listOf("*.example"), newlyAllowedHosts(listOf("a.example"), listOf("a.example", "*.example")))
    }

    @Test
    fun `host patterns compare ignoring case`() {
        assertEquals(emptyList(), newlyAllowedHosts(listOf("A.Example"), listOf("a.example")))
    }
}
