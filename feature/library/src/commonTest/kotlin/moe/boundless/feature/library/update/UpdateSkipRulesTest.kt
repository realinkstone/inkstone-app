package moe.boundless.feature.library.update

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.UpdateSkipReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The ports of `library_update_decision_test` and `category_opt_out_test`: the rules, with the Flutter order. */
class UpdateSkipRulesTest {
    private val now = 1_790_000_000_000L
    private val day = 86_400_000L

    private fun decide(
        sourceInstalled: Boolean = true,
        status: MangaStatus = MangaStatus.Ongoing,
        skipCompletedTitles: Boolean = false,
        hasBeenOpened: Boolean = true,
        skipUnreadTitles: Boolean = false,
        smartSkip: Boolean = false,
        nextExpected: Long? = null,
        categoryIds: List<String> = emptyList(),
        flags: Map<String, Boolean> = emptyMap(),
        excludeUncategorized: Boolean = false,
    ): UpdateSkipReason =
        UpdateSkipRules.decideSkipReason(
            sourceInstalled = sourceInstalled,
            status = status,
            skipCompletedTitles = skipCompletedTitles,
            hasBeenOpened = hasBeenOpened,
            skipUnreadTitles = skipUnreadTitles,
            smartSkip = smartSkip,
            nextExpectedAtEpochMillis = nextExpected,
            nowEpochMillis = now,
            categoryIds = categoryIds,
            categoryTrackFlags = flags,
            excludeUncategorized = excludeUncategorized,
        )

    @Test
    fun `a title is checked when every skip condition is off`() {
        assertEquals(UpdateSkipReason.None, decide())
    }

    @Test
    fun `a missing source is skipped whatever else is set`() {
        assertEquals(
            UpdateSkipReason.SourceMissing,
            decide(sourceInstalled = false, skipCompletedTitles = true, status = MangaStatus.Completed, excludeUncategorized = true),
        )
    }

    @Test
    fun `Skip Completed Titles skips a completed title only when the setting is on`() {
        assertEquals(UpdateSkipReason.CompletedTitle, decide(skipCompletedTitles = true, status = MangaStatus.Completed))
        assertEquals(UpdateSkipReason.None, decide(skipCompletedTitles = false, status = MangaStatus.Completed))
        assertEquals(UpdateSkipReason.None, decide(skipCompletedTitles = true, status = MangaStatus.Ongoing))
        assertEquals(UpdateSkipReason.None, decide(skipCompletedTitles = true, status = MangaStatus.Hiatus))
    }

    @Test
    fun `Skip Unread Titles skips a title never opened only when the setting is on`() {
        assertEquals(UpdateSkipReason.NeverOpened, decide(skipUnreadTitles = true, hasBeenOpened = false))
        assertEquals(UpdateSkipReason.None, decide(skipUnreadTitles = false, hasBeenOpened = false))
        assertEquals(UpdateSkipReason.None, decide(skipUnreadTitles = true, hasBeenOpened = true))
    }

    @Test
    fun `Smart Skip skips only while a chapter is not expected yet`() {
        assertEquals(UpdateSkipReason.NotExpectedYet, decide(smartSkip = true, nextExpected = now + 3 * day))
        // Past the estimate it is worth asking again, and at the estimate too.
        assertEquals(UpdateSkipReason.None, decide(smartSkip = true, nextExpected = now - day))
        assertEquals(UpdateSkipReason.None, decide(smartSkip = true, nextExpected = now))
        // No estimate yet: nothing to skip against.
        assertEquals(UpdateSkipReason.None, decide(smartSkip = true, nextExpected = null))
        assertEquals(UpdateSkipReason.None, decide(smartSkip = false, nextExpected = now + 3 * day))
    }

    @Test
    fun `earlier conditions are checked before later ones in the order the settings list them`() {
        assertEquals(
            UpdateSkipReason.CompletedTitle,
            decide(skipCompletedTitles = true, status = MangaStatus.Completed, skipUnreadTitles = true, hasBeenOpened = false),
        )
        assertEquals(
            UpdateSkipReason.NeverOpened,
            decide(skipUnreadTitles = true, hasBeenOpened = false, smartSkip = true, nextExpected = now + day),
        )
        assertEquals(
            UpdateSkipReason.CategoryExcluded,
            decide(excludeUncategorized = true, skipCompletedTitles = true, status = MangaStatus.Completed),
        )
    }

    @Test
    fun `defaults reproduce the plain result`() {
        assertEquals(UpdateSkipReason.None, decide(categoryIds = listOf("a", "b")))
    }

    @Test
    fun `a title on no shelf is checked unless uncategorized titles are excluded`() {
        assertEquals(UpdateSkipReason.None, decide(flags = mapOf("a" to false)))
        assertEquals(UpdateSkipReason.CategoryExcluded, decide(flags = mapOf("a" to false), excludeUncategorized = true))
    }

    @Test
    fun `a title on one excluded and one included shelf is checked`() {
        assertEquals(UpdateSkipReason.None, decide(categoryIds = listOf("off", "on"), flags = mapOf("off" to false, "on" to true)))
    }

    @Test
    fun `a title whose every shelf is excluded is skipped`() {
        val flags = mapOf("off1" to false, "off2" to false, "on" to true)
        assertEquals(UpdateSkipReason.CategoryExcluded, decide(categoryIds = listOf("off1", "off2"), flags = flags))
    }

    @Test
    fun `Exclude Uncategorized does not touch a title that is on a shelf`() {
        assertEquals(UpdateSkipReason.None, decide(categoryIds = listOf("on"), flags = mapOf("on" to true), excludeUncategorized = true))
    }

    @Test
    fun `ids of deleted shelves are ignored`() {
        // A deleted shelf neither protects nor excludes.
        assertEquals(UpdateSkipReason.CategoryExcluded, decide(categoryIds = listOf("gone", "off"), flags = mapOf("off" to false)))
        assertEquals(UpdateSkipReason.None, decide(categoryIds = listOf("gone", "on"), flags = mapOf("on" to true)))
        // Only deleted ids left: the title counts as uncategorized.
        assertEquals(UpdateSkipReason.None, decide(categoryIds = listOf("gone"), flags = mapOf("off" to false)))
        assertEquals(
            UpdateSkipReason.CategoryExcluded,
            decide(categoryIds = listOf("gone"), flags = mapOf("off" to false), excludeUncategorized = true),
        )
    }

    @Test
    fun `a missing source still wins over the shelf rules`() {
        assertEquals(UpdateSkipReason.SourceMissing, decide(sourceInstalled = false, excludeUncategorized = true))
    }

    @Test
    fun `the category rule alone`() {
        assertFalse(UpdateSkipRules.isExcludedByCategory(emptyList(), emptyMap(), excludeUncategorized = false))
        assertTrue(UpdateSkipRules.isExcludedByCategory(emptyList(), emptyMap(), excludeUncategorized = true))
        assertTrue(UpdateSkipRules.isExcludedByCategory(listOf("a"), mapOf("a" to false), excludeUncategorized = false))
        assertFalse(UpdateSkipRules.isExcludedByCategory(listOf("a"), mapOf("a" to true), excludeUncategorized = true))
    }
}
