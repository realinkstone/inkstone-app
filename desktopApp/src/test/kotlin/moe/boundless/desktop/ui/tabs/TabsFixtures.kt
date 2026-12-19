package moe.boundless.desktop.ui.tabs

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.feature.library.tabs.DayReading
import moe.boundless.feature.library.tabs.UpcomingRow

/** The rows the tests of these pages draw from. */
internal object TabsFixtures {
    fun libraryRow(
        id: String,
        new: Int = 2,
        title: String = "Title $id",
        pinned: Boolean = false,
    ) = LibraryRow(
        series = SeriesRef("alpha", id),
        sourceLabel = "Alpha Scans",
        title = title,
        titleKey = title.lowercase(),
        coverUrl = null,
        coverHeaders = null,
        contentRating = null,
        status = null,
        medium = null,
        knownChapterCount = 10,
        newChapterCount = new,
        readCount = 0,
        unreadCount = new,
        progressPermille = null,
        pinned = pinned,
        trackerScore = null,
        latestChapterAtEpochMillis = 0L,
        addedAtEpochMillis = 0L,
        lastReadAtEpochMillis = 0L,
    )

    fun prediction(
        id: String,
        daysAway: Int = 2,
        interval: Int = 7,
        window: Int = 0,
        unread: Int = 0,
        hiatus: Boolean = false,
        weekdays: Int = 0,
        confidence: ReleaseConfidence = ReleaseConfidence.High,
        title: String = "Title $id",
    ) = UpcomingRow(
        series = SeriesRef("alpha", id),
        title = title,
        sourceLabel = "Alpha Scans",
        coverUrl = null,
        coverHeaders = null,
        pinned = false,
        unreadCount = unread,
        expectedAtEpochMillis = 0L,
        daysAway = daysAway,
        intervalDays = interval,
        weekdays = weekdays,
        windowDays = window,
        confidence = confidence,
        onHiatus = hiatus,
    )

    /** Three days ending on Thursday 1 January 2026 (day 20454), which is "today". */
    fun days() =
        listOf(
            DayReading(epochDay = 20_452, dayOfWeek = 2, readMs = 0, isToday = false),
            DayReading(epochDay = 20_453, dayOfWeek = 3, readMs = 30 * 60_000L, isToday = false),
            DayReading(epochDay = 20_454, dayOfWeek = 4, readMs = 60 * 60_000L, isToday = true),
        )
}
