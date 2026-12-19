package moe.boundless.feature.shell.widgets

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.library.AccountStreak
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testLibraryRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetSnapshotsTest {
    private val zone = TimeZone.UTC
    private val today = LocalDate(2026, 10, 22)
    private val now = today.atStartOfDayIn(zone).toEpochMilliseconds() + HOUR
    private val hidesMature =
        SafetyLens.of(
            ContentRules(safety = SourceSafetySettings(levels = mapOf(SafetySurface.HomeWidget to SafetyHideLevel.MatureAndRestricted))),
            emptyList(),
        )

    private fun at(daysAgo: Int): Long = today.atStartOfDayIn(zone).toEpochMilliseconds() - daysAgo * DAY + HOUR

    private fun snapshot(
        records: List<HistoryRecord> = emptyList(),
        rows: List<LibraryRow> = emptyList(),
        lens: SafetyLens = SafetyLens.Plain,
    ) = WidgetSnapshots.of(records, rows, lens, AccentPalettes.boundless, zone, now)

    @Test
    fun `behind App Lock the snapshot keeps the streak and the minutes and names no title`() {
        val records = listOf(testHistoryRecord(at = at(0)), testHistoryRecord(chapterId = "b", at = at(1)))
        val open = snapshot(records = records)
        val locked = WidgetSnapshots.behindLock(open)
        assertEquals(open.streakDays, locked.streakDays)
        assertEquals(open.dailyMinutes, locked.dailyMinutes)
        assertEquals(open.accent, locked.accent)
        assertEquals(null, locked.continueReading, "the title in progress stays inside")
        assertEquals(emptyList(), locked.updates)
        assertEquals(emptyList(), locked.titles)
        assertEquals(0, locked.newChapters)
        assertEquals(true, open.continueReading != null, "the open snapshot did name the title")
    }

    @Test
    fun `the account's streak replaces the one counted here`() {
        val records = listOf(testHistoryRecord(at = at(0)), testHistoryRecord(chapterId = "b", at = at(1)))
        val epochDay = today.toEpochDays().toInt()

        val s =
            WidgetSnapshots.of(
                records,
                emptyList(),
                SafetyLens.Plain,
                AccentPalettes.boundless,
                zone,
                now,
                AccountStreak(36, 60, epochDay),
            )

        assertEquals(36, s.streakDays)
    }

    @Test
    fun `today counts once a chapter was read today`() {
        assertTrue(snapshot(listOf(testHistoryRecord(at = at(0)))).readToday)
        assertTrue(!snapshot(listOf(testHistoryRecord(at = at(1)))).readToday)
    }

    @Test
    fun `the best streak is the longest run here or on the account`() {
        val records = listOf(0, 1, 5, 6, 7, 8).map { testHistoryRecord(chapterId = "c$it", at = at(it)) }
        val epochDay = today.toEpochDays().toInt()

        assertEquals(4, snapshot(records).bestStreakDays)
        assertEquals(
            60,
            WidgetSnapshots
                .of(
                    records,
                    emptyList(),
                    SafetyLens.Plain,
                    AccentPalettes.boundless,
                    zone,
                    now,
                    AccountStreak(36, 60, epochDay),
                ).bestStreakDays,
        )
    }

    @Test
    fun `an account that counted today means today is read`() {
        val epochDay = today.toEpochDays().toInt()

        val s =
            WidgetSnapshots.of(
                emptyList(),
                emptyList(),
                SafetyLens.Plain,
                AccentPalettes.boundless,
                zone,
                now,
                AccountStreak(36, 60, epochDay),
            )

        assertTrue(s.readToday)
        assertEquals(36, s.streakDays)
    }

    @Test
    fun `minutes are counted on the day and hour of the last read`() {
        val records =
            listOf(
                testHistoryRecord(chapterId = "a", at = at(0), timeReadMs = 20 * MINUTE),
                testHistoryRecord(chapterId = "b", at = at(0), timeReadMs = 10 * MINUTE),
                testHistoryRecord(chapterId = "c", at = at(2), timeReadMs = 5 * MINUTE),
                testHistoryRecord(chapterId = "d", at = at(1), timeReadMs = 0L),
                testHistoryRecord(chapterId = "old", at = at(40), timeReadMs = 99 * MINUTE),
            )

        val s = snapshot(records)

        assertEquals(WidgetSnapshots.DAYS, s.dailyMinutes.size)
        assertEquals(30, s.dailyMinutes.last())
        assertEquals(1, s.dailyMinutes[WidgetSnapshots.DAYS - 2], "a day with a chapter but no time is still a day read")
        assertEquals(5, s.dailyMinutes[WidgetSnapshots.DAYS - 3])
        assertEquals(36, s.dailyMinutes.sum())
        assertEquals(35, s.hourlyMinutes.sum())
        assertEquals(35, s.hourlyMinutes[1], "the test day starts at one o'clock")
    }

    @Test
    fun `nothing read gives the empty state`() {
        val s = snapshot()
        assertNull(s.continueReading)
        assertEquals(0, s.streakDays)
        assertEquals(0, s.updatedTitles)
        assertTrue(s.updates.isEmpty())
    }

    @Test
    fun `continue reading is the newest record whatever the order`() {
        val s = snapshot(records = listOf(testHistoryRecord(mangaId = "old", at = at(3)), testHistoryRecord(mangaId = "new", at = at(0))))
        assertEquals("new", s.continueReading?.series?.mangaId)
        assertEquals("Chapter c1", s.continueReading?.chapter)
    }

    @Test
    fun `a title the widget level hides is skipped and the next one feeds continue reading`() {
        val s =
            snapshot(
                records =
                    listOf(
                        testHistoryRecord(mangaId = "adult", at = at(0), rating = ContentRating.Mature),
                        testHistoryRecord(mangaId = "safe", at = at(1)),
                    ),
                lens = hidesMature,
            )
        assertEquals("safe", s.continueReading?.series?.mangaId)
    }

    @Test
    fun `only hidden history leaves continue reading empty`() {
        val s =
            snapshot(records = listOf(testHistoryRecord(mangaId = "adult", at = at(0), rating = ContentRating.Mature)), lens = hidesMature)
        assertNull(s.continueReading)
    }

    @Test
    fun `updates list the most new chapters first and count all of them`() {
        val rows = (1..6).map { testLibraryRow(mangaId = "m$it", newCount = it) } + testLibraryRow(mangaId = "none", newCount = 0)
        val s = snapshot(rows = rows)
        assertEquals(listOf("m6", "m5", "m4", "m3"), s.updates.map { it.series.mangaId })
        assertEquals(21, s.newChapters)
        assertEquals(6, s.updatedTitles)
    }

    @Test
    fun `hidden titles leave the updates and their counts`() {
        val rows =
            listOf(
                testLibraryRow(mangaId = "adult", newCount = 9, rating = ContentRating.Mature),
                testLibraryRow(mangaId = "safe", newCount = 2),
            )
        val s = snapshot(rows = rows, lens = hidesMature)
        assertEquals(listOf("safe"), s.updates.map { it.series.mangaId })
        assertEquals(2, s.newChapters)
        assertEquals(1, s.updatedTitles)
    }

    @Test
    fun `the titles for the systems search keep the order given and skip hidden ones`() {
        val rows =
            listOf(
                testLibraryRow(mangaId = "adult", newCount = 0, rating = ContentRating.Mature),
                testLibraryRow(mangaId = "quiet", newCount = 0),
                testLibraryRow(mangaId = "busy", newCount = 3),
            )
        val s = snapshot(rows = rows, lens = hidesMature)
        assertEquals(listOf("quiet", "busy"), s.titles.map { it.series.mangaId })
    }

    @Test
    fun `the titles for the systems search are capped`() {
        val rows = (1..WidgetSnapshots.MAX_TITLES + 20).map { testLibraryRow(mangaId = "m$it", newCount = 0) }
        assertEquals(WidgetSnapshots.MAX_TITLES, snapshot(rows = rows).titles.size)
    }

    @Test
    fun `the streak counts consecutive days ending today`() {
        val records = listOf(0, 1, 2, 4).map { testHistoryRecord(mangaId = "m$it", at = at(it)) }
        assertEquals(3, snapshot(records = records).streakDays)
    }

    @Test
    fun `a day not read yet keeps a streak that reached yesterday`() {
        val records = listOf(1, 2).map { testHistoryRecord(mangaId = "m$it", at = at(it)) }
        assertEquals(2, snapshot(records = records).streakDays)
    }

    @Test
    fun `a gap of two days ends the streak`() {
        val records = listOf(2, 3).map { testHistoryRecord(mangaId = "m$it", at = at(it)) }
        assertEquals(0, snapshot(records = records).streakDays)
    }

    @Test
    fun `the covers keep their source so the app can fetch them`() {
        val s = snapshot(rows = listOf(testLibraryRow(mangaId = "m1", sourceId = "src", newCount = 1)))
        assertEquals(
            "src",
            s.updates
                .single()
                .cover
                ?.sourceId,
        )
    }

    @Test
    fun `the palette colors travel with the snapshot`() {
        val s = snapshot()
        assertEquals(AccentPalettes.boundless.brand, s.brand)
        assertEquals(AccentPalettes.boundless.accent, s.accent)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 3_600_000L
        const val DAY = 86_400_000L
    }
}
