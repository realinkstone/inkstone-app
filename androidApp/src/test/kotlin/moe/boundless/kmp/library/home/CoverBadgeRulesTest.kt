package moe.boundless.kmp.library.home

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.kmp.library.libraryCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverBadgeRulesTest {
    private val allOn = LibraryBadges()

    @Test
    fun `new chapters read plus and the count`() {
        assertEquals("+3", CoverBadgeRules.text(CountBadge.New(3)))
    }

    @Test
    fun `new chapters are capped at 99 plus`() {
        assertEquals("+99", CoverBadgeRules.text(CountBadge.New(99)))
        assertEquals("99+", CoverBadgeRules.text(CountBadge.New(100)))
        assertEquals("99+", CoverBadgeRules.text(CountBadge.New(5000)))
    }

    @Test
    fun `unread reads as the count`() {
        assertEquals("12", CoverBadgeRules.text(CountBadge.Unread(12)))
    }

    @Test
    fun `unread is capped at 99 plus`() {
        assertEquals("99", CoverBadgeRules.text(CountBadge.Unread(99)))
        assertEquals("99+", CoverBadgeRules.text(CountBadge.Unread(100)))
    }

    @Test
    fun `new chapters win the corner over the unread count`() {
        val badge = CoverBadgeRules.countBadgeOf(libraryCard(newChapters = 2, unread = 40), allOn)
        assertEquals(CountBadge.New(2), badge)
    }

    @Test
    fun `the unread count shows when nothing is new`() {
        assertEquals(CountBadge.Unread(40), CoverBadgeRules.countBadgeOf(libraryCard(unread = 40), allOn))
    }

    @Test
    fun `the unread count shows when the new badge is off`() {
        val badges = allOn.copy(newChapters = false)
        assertEquals(CountBadge.Unread(40), CoverBadgeRules.countBadgeOf(libraryCard(newChapters = 2, unread = 40), badges))
    }

    @Test
    fun `the downloaded badge shows the saved chapters`() {
        assertEquals(12, CoverBadgeRules.downloadedOf(libraryCard().copy(downloadedChapters = 12), allOn))
    }

    @Test
    fun `no downloaded badge shows for a title with nothing saved or with the switch off`() {
        assertNull(CoverBadgeRules.downloadedOf(libraryCard(), allOn))
        assertNull(CoverBadgeRules.downloadedOf(libraryCard().copy(downloadedChapters = 4), allOn.copy(downloadedCount = false)))
    }

    @Test
    fun `the downloaded badge is capped at 99 plus`() {
        assertEquals("99", CoverBadgeRules.downloadedText(99))
        assertEquals("99+", CoverBadgeRules.downloadedText(100))
    }

    @Test
    fun `no count badge shows with both counts at zero`() {
        assertNull(CoverBadgeRules.countBadgeOf(libraryCard(), allOn))
    }

    @Test
    fun `no count badge shows with both switches off`() {
        val badges = allOn.copy(newChapters = false, unreadCount = false)
        assertNull(CoverBadgeRules.countBadgeOf(libraryCard(newChapters = 2, unread = 40), badges))
    }

    @Test
    fun `the rating badge follows its switch`() {
        val card = libraryCard(rating = ContentRating.Mature)
        assertEquals(ContentRating.Mature, CoverBadgeRules.ratingOf(card, allOn))
        assertNull(CoverBadgeRules.ratingOf(card, allOn.copy(contentRating = false)))
    }

    @Test
    fun `a card without a rating has no rating badge`() {
        assertNull(CoverBadgeRules.ratingOf(libraryCard(), allOn))
    }

    @Test
    fun `the status badge follows its switch`() {
        val card = libraryCard(status = MangaStatus.Ongoing)
        assertEquals(MangaStatus.Ongoing, CoverBadgeRules.statusOf(card, allOn))
        assertNull(CoverBadgeRules.statusOf(card, allOn.copy(readingStatus = false)))
    }

    @Test
    fun `both counts show when new chapters and unread sit in different corners`() {
        val moved = allOn.withCorner(PosterBadgeKind.UnreadCount, PosterBadgeCorner.TopLeft)

        val badges = CoverBadgeRules.countBadgesOf(libraryCard(newChapters = 2, unread = 40), moved)

        assertEquals(listOf(CountBadge.New(2), CountBadge.Unread(40)), badges)
    }

    @Test
    fun `new chapters take the corner from the unread count when they share it`() {
        val badges = CoverBadgeRules.countBadgesOf(libraryCard(newChapters = 2, unread = 40), allOn)

        assertEquals(listOf(CountBadge.New(2)), badges)
    }

    @Test
    fun `the unread count shows beside nothing new and with the new switch off`() {
        assertEquals(listOf(CountBadge.Unread(40)), CoverBadgeRules.countBadgesOf(libraryCard(unread = 40), allOn))
        assertEquals(
            listOf(CountBadge.Unread(40)),
            CoverBadgeRules.countBadgesOf(libraryCard(newChapters = 2, unread = 40), allOn.copy(newChapters = false)),
        )
        assertEquals(
            emptyList(),
            CoverBadgeRules.countBadgesOf(libraryCard(newChapters = 2, unread = 40), allOn.copy(newChapters = false, unreadCount = false)),
        )
    }

    @Test
    fun `each count says which badge it is`() {
        assertEquals(PosterBadgeKind.NewChapters, CountBadge.New(1).kind)
        assertEquals(PosterBadgeKind.UnreadCount, CountBadge.Unread(1).kind)
    }

    @Test
    fun `the tracker score badge is off until asked for and needs a score`() {
        val scored = libraryCard().copy(trackerScore = 8.5)

        assertNull(CoverBadgeRules.scoreOf(scored, allOn))
        assertEquals("8.5", CoverBadgeRules.scoreOf(scored, allOn.copy(trackerScore = true)))
        assertNull(CoverBadgeRules.scoreOf(libraryCard(), allOn.copy(trackerScore = true)))
    }

    @Test
    fun `the source badge is off until asked for and needs a name`() {
        assertNull(CoverBadgeRules.sourceOf(libraryCard(), allOn))
        assertEquals("Source", CoverBadgeRules.sourceOf(libraryCard(), allOn.copy(source = true)))
        assertNull(CoverBadgeRules.sourceOf(libraryCard().copy(sourceLabel = ""), allOn.copy(source = true)))
    }
}
