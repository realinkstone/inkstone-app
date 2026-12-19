package moe.boundless.core.model.library.missing

import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MissingSourceMatcherTest {
    private fun listing(
        id: String,
        name: String = id,
    ) = SourceListing(
        id = id,
        name = name,
        version = "1.0.0",
        medium = SourceMedium.Comics,
        description = null,
        capabilities = emptyList(),
        website = null,
        iconUrl = null,
        contentRating = SourceContentRating.Safe,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
    )

    private fun repo(
        url: String,
        vararg listings: SourceListing,
    ) = listings.map { RepoSource(url, "Repo $url", it) }

    @Test
    fun `the same id is found whatever the name`() {
        val found = MissingSourceMatcher.match("alpha", "Alpha", repo("r1", listing("alpha", "Alpha Renamed")))

        assertEquals(MatchKind.SameSource, found?.kind)
        assertEquals("alpha", found?.sourceId)
        assertEquals("r1", found?.repoUrl)
    }

    @Test
    fun `an id compares without case or padding`() {
        assertEquals(MatchKind.SameSource, MissingSourceMatcher.match(" Alpha ", "x", repo("r1", listing("alpha")))?.kind)
    }

    @Test
    fun `the first repository that lists the id wins`() {
        val found = MissingSourceMatcher.match("alpha", "Alpha", repo("r1", listing("alpha")) + repo("r2", listing("alpha")))

        assertEquals("r1", found?.repoUrl)
    }

    @Test
    fun `a different id with the same name is a replacement`() {
        val found = MissingSourceMatcher.match("old-id", "Manga Hub", repo("r1", listing("new-id", "MangaHub")))

        assertEquals(MatchKind.Replacement, found?.kind)
        assertEquals("new-id", found?.sourceId)
    }

    @Test
    fun `the id beats a name match in another repository`() {
        val found =
            MissingSourceMatcher.match(
                "alpha",
                "Alpha",
                repo("r1", listing("beta", "Alpha")) + repo("r2", listing("alpha", "Other")),
            )

        assertEquals(MatchKind.SameSource, found?.kind)
        assertEquals("r2", found?.repoUrl)
    }

    @Test
    fun `a name under three letters never matches`() {
        assertNull(MissingSourceMatcher.match("old", "ab", repo("r1", listing("new", "AB"))))
    }

    @Test
    fun `a label that is only the id is not a name`() {
        assertNull(MissingSourceMatcher.match("alpha-1", "alpha-1", repo("r1", listing("beta", "Alpha 1"))))
    }

    @Test
    fun `no repository means no match`() {
        assertNull(MissingSourceMatcher.match("alpha", "Alpha", emptyList()))
    }

    @Test
    fun `a different name is no match`() {
        assertNull(MissingSourceMatcher.match("alpha", "Alpha", repo("r1", listing("beta", "Beta"))))
    }
}
