package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** `library_preferences_store_v1` against the cases of the Dart library preferences tests. */
class LibraryBlobTest {
    private val harness = BlobHarness()
    private val blob = harness.blob("library_preferences_store_v1")

    // Every field away from its default, the kept ones too: what a Flutter file of a reader who changed everything holds.
    private val dart =
        parse(
            """{"sortBy":"trackerScore","descending":true,"displayMode":"detailedList","gridDensity":"large",
            |"showContentRatingBadge":false,"showReadingStatusBadge":false,"showNewChaptersBadge":false,
            |"showUnreadCountBadge":false,"showDownloadedCountBadge":false,"upscaleCovers":true,"chapterGrid":true,
            |"gridExtentDp":150.0,"gridColumns":4,"browseGridScale":1.25,"progressReadout":"percentLeft",
            |"progressStyle":"circularBadge","badgeCorners":{"pinned":"bottomRight"},"showTrackerScoreBadge":true,
            |"showSourceBadge":true,"showInLibraryBadge":false,"showExtraCardInfo":true}
            """.trimMargin(),
        )

    private val keptFields =
        setOf(
            "chapterGrid",
            "gridExtentDp",
            "gridColumns",
        )

    @Test
    fun `the adapter is filed under library preferences`() {
        assertEquals(BackupSectionId.LibraryPreferences, blob.section)
    }

    @Test
    fun `a fresh store reads the Dart defaults`() =
        runTest {
            val defaults =
                parse(
                    """{"sortBy":"title","descending":false,"displayMode":"grid","gridDensity":"medium",
                    |"showContentRatingBadge":true,"showReadingStatusBadge":true,"showNewChaptersBadge":true,
                    |"showUnreadCountBadge":true,"showDownloadedCountBadge":true,"progressReadout":"none",
                    |"showTrackerScoreBadge":false,"showSourceBadge":false,"showInLibraryBadge":true,"showExtraCardInfo":false,
                    |"progressStyle":"bottomBar","browseGridScale":1.0,"badgeCorners":{},"upscaleCovers":false}
                    """.trimMargin(),
                )

            assertEquals(defaults, blob.read())
        }

    @Test
    fun `a Dart blob round trips`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(blob.write(dart))

            assertEquals(dart, blob.read())
        }

    @Test
    fun `the mapped fields reach the store`() =
        runTest {
            blob.write(dart)

            assertEquals(
                LibrarySettings(
                    sort = LibrarySort(LibrarySortKey.TrackerScore, descending = true),
                    displayMode = LibraryDisplayMode.DetailedList,
                    density = LibraryGridDensity.Large,
                    badges =
                        LibraryBadges(
                            contentRating = false,
                            readingStatus = false,
                            newChapters = false,
                            unreadCount = false,
                            downloadedCount = false,
                            trackerScore = true,
                            source = true,
                            inLibrary = false,
                            corners = mapOf(PosterBadgeKind.Pinned to PosterBadgeCorner.BottomRight),
                        ),
                    progressReadout = LibraryProgressReadout.PercentLeft,
                    progressStyle = CardProgressStyle.CircularBadge,
                    showExtraCardInfo = true,
                    browseGridScale = 1.25f,
                    upscaleCovers = true,
                ),
                harness.library.settings.first(),
            )
        }

    @Test
    fun `the retained blob holds only the fields with no home`() =
        runTest {
            blob.write(dart)

            assertEquals(keptFields, harness.retained.get("library_preferences_store_v1")?.keys)
        }

    @Test
    fun `an unknown name takes the default`() =
        runTest {
            blob.write(parse("""{"sortBy":"sortFromAFutureBuild","displayMode":"mosaicFromAFutureBuild","progressReadout":"sparkles"}"""))

            assertEquals(LibrarySettings(), harness.library.settings.first())
        }

    @Test
    fun `a value of the wrong type takes the default`() =
        runTest {
            blob.write(parse("""{"descending":"yes","gridDensity":3,"showContentRatingBadge":0}"""))

            assertEquals(LibrarySettings(), harness.library.settings.first())
        }

    @Test
    fun `an unknown field survives a write then a read`() =
        runTest {
            blob.write(parse("""{"sortBy":"random","fromTheFuture":{"nested":[1,2,{"deep":true}]}}"""))

            val read = checkNotNull(blob.read())
            assertEquals(parse("""{"nested":[1,2,{"deep":true}]}"""), read["fromTheFuture"])
            assertEquals("random", read.str("sortBy"))
        }

    @Test
    fun `the fields only Kotlin has are never exported and never changed`() =
        runTest {
            harness.library.update {
                it.copy(showFilterChips = false, contentType = LibraryContentType.Novels, showContinueRail = false, showAllTab = false)
            }

            blob.write(dart)

            val settings = harness.library.settings.first()
            assertFalse(settings.showFilterChips)
            assertEquals(LibraryContentType.Novels, settings.contentType)
            assertFalse(settings.showContinueRail)
            assertFalse(settings.showAllTab)
            val read = checkNotNull(blob.read())
            assertTrue(setOf("showFilterChips", "contentType", "showContinueRail", "showAllTab").none { it in read })
        }

    @Test
    fun `the current fields win over a stale retained one`() =
        runTest {
            harness.retained.put("library_preferences_store_v1", parse("""{"sortBy":"random","extra":1}"""))
            harness.library.update { it.copy(sort = LibrarySort(LibrarySortKey.DateAdded)) }

            val read = checkNotNull(blob.read())

            assertEquals("dateAdded", read.str("sortBy"))
            assertEquals("1", read.str("extra"))
        }

    @Test
    fun `a corner that is the default of its kind is not kept and an unknown one is dropped`() =
        runTest {
            blob.write(
                parse("""{"badgeCorners":{"pinned":"topLeft","source":"middle","fromTheFuture":"topRight","inLibrary":"topLeft"}}"""),
            )

            assertEquals(
                mapOf(PosterBadgeKind.InLibrary to PosterBadgeCorner.TopLeft),
                harness.library.settings
                    .first()
                    .badges.corners,
            )
        }

    @Test
    fun `the Browse grid scale is held to its range and written to two places`() =
        runTest {
            blob.write(parse("""{"browseGridScale":9.0}"""))
            assertEquals(
                LibrarySettings.MAX_BROWSE_SCALE,
                harness.library.settings
                    .first()
                    .browseGridScale,
            )

            harness.library.update { it.copy(browseGridScale = 1.05f) }

            assertEquals("1.05", checkNotNull(blob.read()).str("browseGridScale"))
        }

    @Test
    fun `the Kotlin only rail style is never exported and never changed`() =
        runTest {
            harness.library.update { it.copy(continueRailStyle = ContinueRailStyle.Compact) }

            blob.write(dart)

            assertEquals(
                ContinueRailStyle.Compact,
                harness.library.settings
                    .first()
                    .continueRailStyle,
            )
            assertTrue("continueRailStyle" !in checkNotNull(blob.read()))
        }

    @Test
    fun `restoring twice is the same as restoring once`() =
        runTest {
            blob.write(dart)
            val once = blob.read()
            val settings = harness.library.settings.first()

            blob.write(dart)

            assertEquals(once, blob.read())
            assertEquals(settings, harness.library.settings.first())
        }
}
