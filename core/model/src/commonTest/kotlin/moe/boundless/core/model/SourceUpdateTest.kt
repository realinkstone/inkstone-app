package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceUpdateTest {
    private fun installed(
        version: String = "1.0.0",
        sha256: String? = null,
    ) = InstalledSource(
        id = "s",
        name = "S",
        version = version,
        repoUrl = "https://example.com/repo",
        medium = SourceMedium.Comics,
        description = null,
        website = null,
        iconUrl = null,
        rating = SourceContentRating.Safe,
        language = null,
        sha256 = sha256,
        hosts = emptyList(),
        settingsSchema = emptyList(),
    )

    private fun listing(
        version: String = "1.0.0",
        sha256: String? = null,
    ) = SourceListing(
        id = "s",
        name = "S",
        version = version,
        medium = SourceMedium.Comics,
        description = null,
        capabilities = emptyList(),
        website = null,
        iconUrl = null,
        contentRating = SourceContentRating.Safe,
        language = null,
        sha256 = sha256,
        hosts = emptyList(),
        settingsSchema = emptyList(),
    )

    @Test
    fun `a different version is an update`() {
        assertTrue(installed("1.0.0").hasUpdateFrom(listing("1.1.0")))
        assertTrue(installed("1.1.0").hasUpdateFrom(listing("1.0.0")))
    }

    @Test
    fun `the same version and digest is not`() {
        assertFalse(installed(sha256 = "aa").hasUpdateFrom(listing(sha256 = "aa")))
    }

    @Test
    fun `the same version with another digest is a republish`() {
        assertTrue(installed(sha256 = "aa").hasUpdateFrom(listing(sha256 = "bb")))
    }

    @Test
    fun `an installed source with no digest heals once against a listing that has one`() {
        assertTrue(installed(sha256 = null).hasUpdateFrom(listing(sha256 = "aa")))
    }

    @Test
    fun `a listing with no digest never forces an update by itself`() {
        assertFalse(installed(sha256 = "aa").hasUpdateFrom(listing(sha256 = null)))
        assertFalse(installed(sha256 = null).hasUpdateFrom(listing(sha256 = null)))
    }

    @Test
    fun `a listing from another repository is never an update`() {
        assertFalse(installed("1.0.0").hasUpdateFrom(listing("2.0.0"), "https://evil.example/repo"))
        assertFalse(installed(sha256 = "aa").hasUpdateFrom(listing(sha256 = "bb"), "https://evil.example/repo"))
    }

    @Test
    fun `the same repository written with a slash or other case still offers an update`() {
        assertTrue(installed("1.0.0").hasUpdateFrom(listing("2.0.0"), "HTTPS://example.com/repo/"))
        assertTrue(installed("1.0.0").isFromRepo(" https://Example.com/repo "))
    }
}
