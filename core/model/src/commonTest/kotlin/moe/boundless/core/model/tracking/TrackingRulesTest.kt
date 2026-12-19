package moe.boundless.core.model.tracking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackingRulesTest {
    private val entry = TrackLibraryEntry(libraryEntryId = "1", progress = 10, status = "CURRENT", score = null, completedAt = null)
    private val parse: (String) -> LocalTrackStatus = { if (it == "CURRENT") LocalTrackStatus.Reading else LocalTrackStatus.Completed }

    @Test
    fun `every tracker has a stored name that comes back`() {
        for (tracker in TrackerId.entries) assertEquals(tracker, TrackerId.of(tracker.storedName))
        assertNull(TrackerId.of("nope"))
    }

    @Test
    fun `a patch with no entry fails with the tracker named`() {
        val e = assertFailsWith<TrackPatchException> { EntryPatches.apply(TrackerId.AniList, null, TrackEntryPatch(progress = 3), parse) }
        assertEquals("AniList has no entry for this title.", e.message)
    }

    @Test
    fun `a status the tracker lacks is refused`() {
        assertFailsWith<TrackPatchException> {
            EntryPatches.apply(TrackerId.Kitsu, entry, TrackEntryPatch(status = LocalTrackStatus.Repeating), parse)
        }
    }

    @Test
    fun `progress and status keep the entry when the patch leaves them out`() {
        val resolved = EntryPatches.apply(TrackerId.AniList, entry, TrackEntryPatch(score = 250), parse)
        assertEquals(10, resolved.progress)
        assertEquals(LocalTrackStatus.Reading, resolved.status)
        assertEquals(100, resolved.options.score)
    }

    @Test
    fun `clearing the score sends zero`() {
        assertEquals(
            0,
            EntryPatches.apply(TrackerId.MyAnimeList, entry, TrackEntryPatch(clearScore = true, score = 7), parse).options.score,
        )
    }

    @Test
    fun `completing fills an empty finish date and reading an empty start date`() {
        val done =
            EntryPatches.apply(
                TrackerId.AniList,
                entry,
                TrackEntryPatch(status = LocalTrackStatus.Completed),
                parse,
                today = "2026-10-22",
            )
        assertEquals("2026-10-22", done.options.completedAt)
        val reading =
            EntryPatches.apply(
                TrackerId.MangaBaka,
                entry.copy(status = "DONE"),
                TrackEntryPatch(status = LocalTrackStatus.Reading),
                parse,
                today = "2026-10-22",
            )
        assertEquals("2026-10-22", reading.options.startedAt)
    }

    @Test
    fun `mark up to leaves out unnumbered chapters and never lowers progress`() {
        val chapters =
            listOf(
                PullableChapter("a", 1.0, true),
                PullableChapter("b", 2.0, false),
                PullableChapter("c", 3.0, false),
                PullableChapter("x", 0.0, false),
                PullableChapter("n", Double.NaN, false),
            )
        val plan = TrackPullPlan.chaptersUpTo(2.5, chapters)
        assertEquals(listOf("b"), plan.toMark)
        assertEquals(1, plan.alreadyRead)
        assertEquals(2, plan.unnumbered)
        assertNull(TrackPullPlan.markUpToPatch(5.0, 8, LocalTrackStatus.Reading, TrackerId.AniList.statuses))
    }

    @Test
    fun `mark up to completes at the total and starts reading from plan to read`() {
        assertEquals(
            LocalTrackStatus.Completed,
            TrackPullPlan.markUpToPatch(30.0, 10, LocalTrackStatus.Reading, TrackerId.AniList.statuses, totalChapters = 30)?.status,
        )
        assertEquals(
            LocalTrackStatus.Reading,
            TrackPullPlan.markUpToPatch(3.0, 0, LocalTrackStatus.PlanToRead, TrackerId.AniList.statuses)?.status,
        )
        assertTrue(TrackPullPlan.furthestRead(listOf(1.0, 4.5, 3.0)) == 4)
    }

    @Test
    fun `scores read in each trackers own words`() {
        assertEquals("84/100", TrackerScoreFormat.of(TrackerId.AniList).label(84))
        assertEquals("8/10", TrackerScoreFormat.of(TrackerId.MyAnimeList).label(8))
        assertEquals("7.5/10", TrackerScoreFormat.of(TrackerId.Kitsu).label(15))
        assertEquals("★ 4/5", TrackerScoreFormat.of(TrackerId.MangaBaka, step = 20).label(80))
        assertNull(TrackerScoreFormat.of(TrackerId.AniList).label(0))
        assertEquals(listOf(20, 40, 60, 80, 100), TrackerScoreFormat.of(TrackerId.MangaBaka, step = 20).values)
        assertEquals(8.4, normalizeTrackerScore(84, TrackerId.AniList))
        assertEquals(10.0, normalizeTrackerScore(20, TrackerId.Kitsu))
        assertEquals(1.0, normalizeTrackerScore(2, TrackerId.Kitsu))
        assertEquals(5.0, normalizeTrackerScore(10, TrackerId.Kitsu))
    }

    @Test
    fun `a long scale is typed and a short one is picked`() {
        assertTrue(TrackerScoreFormat.of(TrackerId.AniList).typedEntry)
        assertTrue(TrackerScoreFormat.of(TrackerId.Kitsu).typedEntry)
        assertTrue(TrackerScoreFormat.of(TrackerId.MangaBaka).typedEntry)
        assertFalse(TrackerScoreFormat.of(TrackerId.MangaBaka, step = 10).typedEntry)
        assertFalse(TrackerScoreFormat.of(TrackerId.MyAnimeList).typedEntry)
        assertFalse(TrackerScoreFormat.of(TrackerId.Hardcover).typedEntry)
        assertEquals("100", TrackerScoreFormat.of(TrackerId.AniList).entryScale)
        assertEquals("10", TrackerScoreFormat.of(TrackerId.Kitsu).entryScale)
    }

    @Test
    fun `a typed score lands on a pickable one`() {
        val anilist = TrackerScoreFormat.of(TrackerId.AniList)
        assertEquals(84, anilist.parse("84"))
        assertEquals(84, anilist.parse(" 84 "))
        assertEquals(100, anilist.parse("250"))
        assertEquals(1, anilist.parse("0.4"))
        assertEquals(0, anilist.parse(""))
        assertEquals(0, anilist.parse("0"))
        assertEquals(0, anilist.parse("-5"))
        assertNull(anilist.parse("great"))
        assertNull(anilist.parse("NaN"))
        val kitsu = TrackerScoreFormat.of(TrackerId.Kitsu)
        assertEquals(15, kitsu.parse("7.5"))
        assertEquals(15, kitsu.parse("7,5"))
        assertEquals(20, kitsu.parse("12"))
        assertEquals(2, kitsu.parse("0.5"))
    }

    @Test
    fun `a score reads back as it was typed`() {
        val anilist = TrackerScoreFormat.of(TrackerId.AniList)
        assertEquals("84", anilist.entryText(84))
        assertEquals("", anilist.entryText(null))
        assertEquals("", anilist.entryText(0))
        val kitsu = TrackerScoreFormat.of(TrackerId.Kitsu)
        assertEquals("7.5", kitsu.entryText(15))
        assertEquals("8", kitsu.entryText(16))
        assertEquals("", kitsu.entryText(1))
    }

    @Test
    fun `cross references give the ids and the pages`() {
        val ids = TrackerLinks.crossIds(TrackerCrossRefs(anilist = 1, mal = 2, mangaUpdatesSlug = "a"))
        assertEquals("2", ids[TrackerId.Shikimori])
        assertEquals("10", ids[TrackerId.MangaUpdates])
        assertNull(ids[TrackerId.Bangumi])
        assertEquals("https://www.mangaupdates.com/series/a", TrackerLinks.mediaUrl(TrackerId.MangaUpdates, "10"))
    }
}
