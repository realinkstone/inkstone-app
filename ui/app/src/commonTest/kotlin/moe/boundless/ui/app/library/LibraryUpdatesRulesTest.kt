package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.feature.library.LibraryUpdatesUiState
import moe.boundless.feature.library.TrackedCategoryRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.libupd_trigger_background
import moe.boundless.ui.app.resources.libupd_trigger_launch
import moe.boundless.ui.app.resources.libupd_trigger_manual
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryUpdatesRulesTest {
    private fun status(
        missing: Int = 0,
        disabled: Int = 0,
        unreachable: Int = 0,
        sources: Map<String, SourceSweepStat> = emptyMap(),
    ) = LibraryUpdateStatus(
        atEpochMillis = 1_000L,
        trigger = UpdateTrigger.Manual,
        checked = 10,
        skipped = 2,
        updated = 3,
        failed = 1,
        skippedMissing = missing,
        skippedDisabled = disabled,
        skippedUnreachable = unreachable,
        durationMs = 5_000L,
        sources = sources,
    )

    private fun shelves(vararg tracked: Boolean) = tracked.mapIndexed { i, on -> TrackedCategoryRow("s$i", "Shelf $i", on) }

    @Test
    fun `the notice shows when checks notify and the system will not show them`() {
        val settings = LibraryUpdateSettings(autoCheckEnabled = true, notifyOnNewChapters = true)
        assertTrue(LibraryUpdatesRules.noticeVisible(settings, notificationsOn = false))
    }

    @Test
    fun `the notice is quiet when notifications can be shown`() {
        val settings = LibraryUpdateSettings(autoCheckEnabled = true, notifyOnNewChapters = true)
        assertFalse(LibraryUpdatesRules.noticeVisible(settings, notificationsOn = true))
    }

    @Test
    fun `the notice is quiet when the checks do not notify or are off`() {
        val quiet = LibraryUpdateSettings(autoCheckEnabled = true, notifyOnNewChapters = false)
        val off = LibraryUpdateSettings(autoCheckEnabled = false, notifyOnNewChapters = true)
        assertFalse(LibraryUpdatesRules.noticeVisible(quiet, notificationsOn = false))
        assertFalse(LibraryUpdatesRules.noticeVisible(off, notificationsOn = false))
    }

    @Test
    fun `every shelf and uncategorized on reads all`() {
        val state = LibraryUpdatesUiState(categories = shelves(true, true))
        assertEquals(ShelvesSummary.All, LibraryUpdatesRules.shelvesSummary(state))
    }

    @Test
    fun `a shelf switched off reads n of m with uncategorized counted`() {
        val state = LibraryUpdatesUiState(categories = shelves(true, false, true))
        assertEquals(ShelvesSummary.Some(on = 3, total = 4), LibraryUpdatesRules.shelvesSummary(state))
    }

    @Test
    fun `leaving uncategorized out counts one fewer`() {
        val state = LibraryUpdatesUiState(settings = LibraryUpdateSettings(excludeUncategorized = true), categories = shelves(true, true))
        assertEquals(ShelvesSummary.Some(on = 2, total = 3), LibraryUpdatesRules.shelvesSummary(state))
    }

    @Test
    fun `with no shelf only uncategorized is counted`() {
        assertEquals(ShelvesSummary.All, LibraryUpdatesRules.shelvesSummary(LibraryUpdatesUiState()))
        val excluded = LibraryUpdatesUiState(settings = LibraryUpdateSettings(excludeUncategorized = true))
        assertEquals(ShelvesSummary.Some(on = 0, total = 1), LibraryUpdatesRules.shelvesSummary(excluded))
    }

    @Test
    fun `update all does nothing while a check runs`() {
        assertTrue(LibraryUpdatesRules.updateAllEnabled(LibraryUpdateProgress.Idle))
        assertFalse(LibraryUpdatesRules.updateAllEnabled(LibraryUpdateProgress(running = true, total = 5, done = 1)))
    }

    @Test
    fun `the bar shows once the total is known`() {
        assertFalse(LibraryUpdatesRules.showsProgress(LibraryUpdateProgress(running = true, total = 0)))
        assertFalse(LibraryUpdatesRules.showsProgress(LibraryUpdateProgress(running = false, total = 5, done = 5)))
        assertTrue(LibraryUpdatesRules.showsProgress(LibraryUpdateProgress(running = true, total = 5, done = 1)))
    }

    @Test
    fun `the bar fills by done of total`() {
        assertEquals(0.4f, LibraryUpdatesRules.progressFraction(LibraryUpdateProgress(running = true, total = 5, done = 2)))
        assertEquals(0f, LibraryUpdatesRules.progressFraction(LibraryUpdateProgress(running = true, total = 0, done = 0)))
        assertEquals(1f, LibraryUpdatesRules.progressFraction(LibraryUpdateProgress(running = true, total = 5, done = 9)))
    }

    @Test
    fun `a duration under a second reads in milliseconds`() {
        assertEquals(DurationText.Millis(850), LibraryUpdatesRules.durationOf(850))
        assertEquals(DurationText.Millis(0), LibraryUpdatesRules.durationOf(-5))
    }

    @Test
    fun `a duration under a minute reads in seconds`() {
        assertEquals(DurationText.Seconds(1.5), LibraryUpdatesRules.durationOf(1_500))
        assertEquals(DurationText.Seconds(59.9), LibraryUpdatesRules.durationOf(59_900))
    }

    @Test
    fun `a duration of a minute or more reads in minutes and seconds`() {
        assertEquals(DurationText.Minutes(1, 0), LibraryUpdatesRules.durationOf(60_000))
        assertEquals(DurationText.Minutes(2, 5), LibraryUpdatesRules.durationOf(125_000))
    }

    @Test
    fun `the sources that waited longest come first`() {
        val sources =
            mapOf(
                "fast" to SourceSweepStat(checked = 5, failed = 0, elapsedMs = 100, tripped = false),
                "slow" to SourceSweepStat(checked = 5, failed = 1, elapsedMs = 9_000, tripped = true),
                "mid" to SourceSweepStat(checked = 5, failed = 0, elapsedMs = 2_000, tripped = false),
            )
        assertEquals(listOf("slow", "mid", "fast"), LibraryUpdatesRules.sourceLines(sources).map { it.sourceId })
    }

    @Test
    fun `equal waits keep the id order`() {
        val same = SourceSweepStat(checked = 1, failed = 0, elapsedMs = 500, tripped = false)
        assertEquals(
            listOf("a", "b", "c"),
            LibraryUpdatesRules.sourceLines(mapOf("c" to same, "a" to same, "b" to same)).map { it.sourceId },
        )
    }

    @Test
    fun `no more than eight sources are listed`() {
        val sources = (1..12).associate { "s$it" to SourceSweepStat(checked = 1, failed = 0, elapsedMs = it * 10L, tripped = false) }
        val lines = LibraryUpdatesRules.sourceLines(sources)
        assertEquals(LibraryUpdatesRules.SOURCE_LINES, lines.size)
        assertEquals("s12", lines.first().sourceId)
    }

    @Test
    fun `a source line carries its numbers`() {
        val line =
            LibraryUpdatesRules
                .sourceLines(
                    mapOf("x" to SourceSweepStat(checked = 7, failed = 2, elapsedMs = 1_200, tripped = true)),
                ).single()
        assertEquals(SourceLine("x", checked = 7, failed = 2, tripped = true, duration = DurationText.Seconds(1.2)), line)
    }

    @Test
    fun `only the reasons with a count become notes`() {
        assertEquals(emptyList(), LibraryUpdatesRules.skipNotes(status()))
        assertEquals(
            listOf(SkipNote(SkipKind.Missing, 2), SkipNote(SkipKind.Unreachable, 5)),
            LibraryUpdatesRules.skipNotes(status(missing = 2, unreachable = 5)),
        )
    }

    @Test
    fun `the notes keep the Flutter order`() {
        assertEquals(
            listOf(SkipKind.Missing, SkipKind.Disabled, SkipKind.Unreachable),
            LibraryUpdatesRules.skipNotes(status(missing = 1, disabled = 1, unreachable = 1)).map { it.kind },
        )
    }

    @Test
    fun `each trigger has its own words`() {
        assertEquals(Res.string.libupd_trigger_background, LibraryUpdatesRules.triggerRes(UpdateTrigger.Background))
        assertEquals(Res.string.libupd_trigger_launch, LibraryUpdatesRules.triggerRes(UpdateTrigger.Launch))
        assertEquals(Res.string.libupd_trigger_manual, LibraryUpdatesRules.triggerRes(UpdateTrigger.Manual))
    }
}
