package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.library.LibraryContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `content_settings_store_v1`: the rating actions of both surfaces, and the rule that a file cannot unlock anything. */
class ContentBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("content_settings_store_v1")

    private val dart =
        parse(
            """{"libraryRatingActions":{"unknown":"hide","mature":"show","restricted":"blur"},
            |"browseRatingActions":{"unknown":"blur","mature":"hide","restricted":"show"},
            |"genreRules":[{"genre":"gore","action":"hide"}],"unrestrictedUnlocked":true,"showAdultSources":true,
            |"similarTagMatching":true,"highlightWarningTags":false}
            """.trimMargin(),
        )

    @Test
    fun `the adapter is filed under content rating rules`() {
        assertEquals(BackupSectionId.ContentRatingRules, blob.section)
    }

    @Test
    fun `a fresh store reads the Dart defaults`() =
        runTest {
            val defaults =
                parse(
                    """{"libraryRatingActions":{"unknown":"show","mature":"blur","restricted":"hide"},
                    |"browseRatingActions":{"unknown":"show","mature":"blur","restricted":"hide"},"showAdultSources":false}
                    """.trimMargin(),
                )

            assertEquals(defaults, blob.read())
        }

    @Test
    fun `the actions of both surfaces reach their stores`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(blob.write(dart))

            val browse = harness.content.settings.first()
            assertEquals(ContentAction.Blur, browse.unknownAction)
            assertEquals(ContentAction.Hide, browse.matureAction)
            assertEquals(ContentAction.Show, browse.restrictedAction)
            val shelf = harness.libraryContent.actions.first()
            assertEquals(LibraryContentSettings(ContentAction.Hide, ContentAction.Show, ContentAction.Blur), shelf)
        }

    @Test
    fun `an unknown action or rating takes the default`() =
        runTest {
            blob.write(parse("""{"browseRatingActions":{"unknown":"explode","mature":7,"adult":"hide"},"libraryRatingActions":"hide"}"""))

            assertEquals(ContentSettings(), harness.content.settings.first())
            assertEquals(LibraryContentSettings(), harness.libraryContent.actions.first())
        }

    @Test
    fun `the genre rules and tag options ride in the retained blob`() =
        runTest {
            blob.write(dart)

            val read = checkNotNull(blob.read())
            assertEquals(dart["genreRules"], read["genreRules"])
            assertEquals(dart["similarTagMatching"], read["similarTagMatching"])
            assertEquals(dart["highlightWarningTags"], read["highlightWarningTags"])
            val kept = harness.retained.get("content_settings_store_v1")
            assertEquals(setOf("genreRules", "similarTagMatching", "highlightWarningTags"), kept?.keys)
        }

    @Test
    fun `the unlock flag is never read from a file`() =
        runTest {
            blob.write(parse("""{"unrestrictedUnlocked":false}"""))

            // Inkstone has no lock, so the device stays unlocked and the flag is not kept.
            assertTrue(
                harness.content.settings
                    .first()
                    .unrestrictedUnlocked,
            )
            blob.write(dart)
            assertNull(checkNotNull(blob.read())["unrestrictedUnlocked"])
            assertTrue("unrestrictedUnlocked" !in checkNotNull(harness.retained.get("content_settings_store_v1")))
        }

    @Test
    fun `a fresh install takes the adult sources choice from a file`() =
        runTest {
            blob.write(dart)

            assertTrue(
                harness.content.settings
                    .first()
                    .showAdultSources,
            )
        }

    @Test
    fun `adult sources apply while restricted content is unlocked here`() =
        runTest {
            harness.content.setUnrestrictedUnlocked(true)

            blob.write(dart)

            assertTrue(
                harness.content.settings
                    .first()
                    .showAdultSources,
            )
            assertEquals("true", checkNotNull(blob.read()).getValue("showAdultSources").toString())
        }

    @Test
    fun `a file with the flag off turns adult sources off while unlocked`() =
        runTest {
            harness.content.setUnrestrictedUnlocked(true)
            harness.content.setShowAdultSources(true)

            blob.write(parse("""{"showAdultSources":false,"unrestrictedUnlocked":false}"""))

            val settings = harness.content.settings.first()
            assertFalse(settings.showAdultSources)
            assertTrue(settings.unrestrictedUnlocked)
        }

    @Test
    fun `a file cannot lock the device either`() =
        runTest {
            harness.content.setUnrestrictedUnlocked(true)

            blob.write(parse("""{"unrestrictedUnlocked":false}"""))

            assertTrue(
                harness.content.settings
                    .first()
                    .unrestrictedUnlocked,
            )
        }
}
