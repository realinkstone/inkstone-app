package moe.boundless.core.model.updates

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReleaseVersionsTest {
    @Test
    fun `a tag loses its release and v prefixes`() {
        assertEquals("3.0.2", ReleaseVersions.fromTag("release-v3.0.2"))
        assertEquals("3.0.2", ReleaseVersions.fromTag("v3.0.2"))
        assertEquals("3.0.2", ReleaseVersions.fromTag("3.0.2"))
        assertEquals("", ReleaseVersions.fromTag(""))
    }

    @Test
    fun `a newer part wins from the major down`() {
        assertTrue(ReleaseVersions.isNewer("4.0.0", "3.9.9"))
        assertTrue(ReleaseVersions.isNewer("3.5.0", "3.4.9"))
        assertTrue(ReleaseVersions.isNewer("3.4.1", "3.4.0"))
        assertFalse(ReleaseVersions.isNewer("3.4.0", "3.4.0"))
        assertFalse(ReleaseVersions.isNewer("3.3.12", "3.4.0"))
        assertFalse(ReleaseVersions.isNewer("2.99.99", "3.0.0"))
    }

    @Test
    fun `a missing or odd part reads as zero and a suffix is ignored`() {
        assertTrue(ReleaseVersions.isNewer("3.4.1", "3.4"))
        assertFalse(ReleaseVersions.isNewer("3.4", "3.4.0"))
        assertFalse(ReleaseVersions.isNewer("3.4.0+155", "3.4.0"))
        assertFalse(ReleaseVersions.isNewer("3.4.0-beta", "3.4.0"))
        assertTrue(ReleaseVersions.isNewer("3.4.1-beta", "3.4.0"))
        assertFalse(ReleaseVersions.isNewer("", "3.4.0"))
    }

    @Test
    fun `ten is newer than nine`() {
        assertTrue(ReleaseVersions.isNewer("3.10.0", "3.9.0"))
    }
}
