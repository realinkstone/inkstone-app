package moe.boundless.core.model.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackAutomationTest {
    private val day = 24L * 60L * 60L * 1000L
    private val now = 1_000L * day

    private fun facts(
        current: LocalTrackStatus? = LocalTrackStatus.Reading,
        read: Int = 5,
        total: Int? = 20,
        done: Boolean = false,
        lastRead: Long = now,
        drop: Int = 30,
        supported: List<LocalTrackStatus> = LocalTrackStatus.entries,
        since: Long = 0L,
    ) = StatusFacts(current, read, total, done, lastRead, now, drop, supported, since)

    @Test
    fun `nothing read changes nothing`() {
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.PlanToRead, read = 0)))
    }

    @Test
    fun `every chapter read of a finished title is Completed`() {
        assertEquals(LocalTrackStatus.Completed, TrackStatusRules.decide(facts(read = 20, done = true)))
    }

    @Test
    fun `every chapter read of a running title is Reading and never takes Completed back`() {
        assertEquals(LocalTrackStatus.Reading, TrackStatusRules.decide(facts(current = LocalTrackStatus.PlanToRead, read = 20)))
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.Completed, read = 20)))
    }

    @Test
    fun `chapters left and a long silence is Dropped from Reading or Plan to Read`() {
        val old = now - 31 * day
        assertEquals(LocalTrackStatus.Dropped, TrackStatusRules.decide(facts(lastRead = old)))
        assertEquals(LocalTrackStatus.Dropped, TrackStatusRules.decide(facts(current = LocalTrackStatus.PlanToRead, lastRead = old)))
        assertEquals(LocalTrackStatus.Dropped, TrackStatusRules.decide(facts(current = null, lastRead = old)))
    }

    @Test
    fun `the days count from the day the switch went on when that is later than the last read`() {
        val old = now - 90 * day
        // Not read for 90 days, but Auto Update Status went on 5 days ago: nothing is dropped yet.
        assertNull(TrackStatusRules.decide(facts(lastRead = old, since = now - 5 * day)))
        assertNull(TrackStatusRules.decide(facts(lastRead = old, since = now - 30 * day)))
        // 31 days after the switch it is.
        assertEquals(LocalTrackStatus.Dropped, TrackStatusRules.decide(facts(lastRead = old, since = now - 31 * day)))
        // A read after the switch counts from the read.
        assertNull(TrackStatusRules.decide(facts(lastRead = now - 10 * day, since = now - 90 * day)))
        assertEquals(LocalTrackStatus.Dropped, TrackStatusRules.decide(facts(lastRead = now - 31 * day, since = now - 90 * day)))
    }

    @Test
    fun `the switch time is kept per tracker and is given once and forgotten when it goes off`() {
        val settings = TrackAutomationSettings(autoStatus = setOf(TrackerId.AniList, TrackerId.MyAnimeList))

        val stamped = settings.stampingStatusSince(5_000L)
        assertEquals(5_000L, stamped.statusSince(TrackerId.AniList))
        assertEquals(5_000L, stamped.statusSince(TrackerId.MyAnimeList))
        assertNull(stamped.statusSince(TrackerId.Kitsu))
        // A tracker that has a time keeps it; a later stamp changes nothing.
        assertEquals(stamped, stamped.stampingStatusSince(9_000L))
        val later = stamped.withAutoStatus(TrackerId.Kitsu, true).stampingStatusSince(9_000L)
        assertEquals(5_000L, later.statusSince(TrackerId.AniList))
        assertEquals(9_000L, later.statusSince(TrackerId.Kitsu))
        // Off forgets it, and on again starts over.
        val off = later.withAutoStatus(TrackerId.AniList, false)
        assertNull(off.statusSince(TrackerId.AniList))
        assertEquals(12_000L, off.withAutoStatus(TrackerId.AniList, true).stampingStatusSince(12_000L).statusSince(TrackerId.AniList))
    }

    @Test
    fun `a status the reader set by hand is not dropped by the clock`() {
        val old = now - 90 * day
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.OnHold, lastRead = old)))
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.Completed, lastRead = old)))
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.Dropped, lastRead = old)))
    }

    @Test
    fun `exactly the number of days is not yet idle and zero turns the rule off`() {
        assertNull(TrackStatusRules.decide(facts(lastRead = now - 30 * day)))
        assertNull(TrackStatusRules.decide(facts(lastRead = now - 400 * day, drop = 0)))
    }

    @Test
    fun `finishing a chapter brings a dropped or held title back to Reading`() {
        assertEquals(LocalTrackStatus.Reading, TrackStatusRules.decide(facts(current = LocalTrackStatus.Dropped).copy(justRead = true)))
        assertEquals(LocalTrackStatus.Reading, TrackStatusRules.decide(facts(current = LocalTrackStatus.OnHold).copy(justRead = true)))
    }

    @Test
    fun `a sweep leaves a dropped or held title as the reader set it`() {
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.Dropped)))
        assertNull(TrackStatusRules.decide(facts(current = LocalTrackStatus.OnHold)))
    }

    @Test
    fun `a status the tracker cannot hold is never picked`() {
        val noDropped = LocalTrackStatus.entries - LocalTrackStatus.Dropped
        assertNull(TrackStatusRules.decide(facts(lastRead = now - 60 * day, supported = noDropped)))
    }

    @Test
    fun `an unknown total never counts as all read`() {
        assertNull(TrackStatusRules.decide(facts(total = null, read = 500)))
    }

    @Test
    fun `titles match when only case and punctuation differ`() {
        assertTrue(TrackTitleMatch.same("Solo Leveling", "solo-leveling!"))
        assertTrue(TrackTitleMatch.same("Re:Zero", "re zero"))
        assertFalse(TrackTitleMatch.same("Solo Leveling", "Solo Leveling: Ragnarok"))
        assertFalse(TrackTitleMatch.same("!!!", "???"))
    }

    @Test
    fun `a perfect search match is the only one with the same title`() {
        fun r(
            id: String,
            title: String,
        ) = TrackSearchResult(TrackerId.AniList, id, title)
        assertEquals("1", TrackTitleMatch.perfect("Berserk", listOf(r("1", "Berserk"), r("2", "Berserk of Gluttony")))?.remoteId)
        assertNull(TrackTitleMatch.perfect("Berserk", listOf(r("1", "Berserk"), r("2", "BERSERK"))))
        assertNull(TrackTitleMatch.perfect("Berserk", listOf(r("2", "Berserk of Gluttony"))))
        assertEquals("1", TrackTitleMatch.perfect("Berserk", listOf(r("1", "Berserk"), r("1", "Berserk")))?.remoteId)
    }

    @Test
    fun `a list entry matches by any of its names`() {
        val item = RemoteLibraryItem(TrackerId.AniList, "9", "e1", "Shingeki no Kyojin", altTitles = listOf("Attack on Titan"))
        val other = RemoteLibraryItem(TrackerId.AniList, "10", "e2", "One Piece")
        assertEquals("9", TrackTitleMatch.perfect("attack on titan", listOf(item, other))?.remoteId)
        assertNull(TrackTitleMatch.perfect("Bleach", listOf(item, other)))
    }

    @Test
    fun `the settings keep each tracker apart`() {
        val on = TrackAutomationSettings().withAutoLink(TrackerId.Kitsu, true).withAutoStatus(TrackerId.MyAnimeList, true)
        assertTrue(on.autoLinks(TrackerId.Kitsu) && !on.autoLinks(TrackerId.MyAnimeList))
        assertTrue(on.autoStatuses(TrackerId.MyAnimeList) && on.anyOn)
        assertFalse(on.withAutoLink(TrackerId.Kitsu, false).withAutoStatus(TrackerId.MyAnimeList, false).anyOn)
        assertEquals(30, TrackAutomationSettings.clampDrop(25))
        assertEquals(0, TrackAutomationSettings.clampDrop(-3))
        assertEquals(90, TrackAutomationSettings.clampDrop(500))
    }
}
