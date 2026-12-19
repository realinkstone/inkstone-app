package moe.boundless.ui.app.updates

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.UpdatesFeedSettings
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesGroup
import moe.boundless.feature.library.tabs.UpdatesUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesRulesTest {
    private fun row(
        source: String = "alpha",
        manga: String = "1",
    ) = LibraryRow(
        series = SeriesRef(source, manga),
        sourceLabel = "Alpha",
        title = "Title $manga",
        titleKey = "title $manga",
        coverUrl = null,
        coverHeaders = null,
        contentRating = null,
        status = null,
        medium = null,
        knownChapterCount = 10,
        newChapterCount = 2,
        readCount = 0,
        unreadCount = 2,
        progressPermille = null,
        pinned = false,
        trackerScore = null,
        latestChapterAtEpochMillis = 0L,
        addedAtEpochMillis = 0L,
        lastReadAtEpochMillis = 0L,
    )

    @Test
    fun `the body is loading until the feed is read then empty when it holds nothing then the list`() {
        assertEquals(UpdatesBody.Loading, UpdatesRules.bodyOf(UpdatesUiState()))
        assertEquals(UpdatesBody.Empty, UpdatesRules.bodyOf(UpdatesUiState(isLoaded = true)))
        val group = UpdatesGroup(UpdatesDay.Today, listOf(row()))
        assertEquals(UpdatesBody.List, UpdatesRules.bodyOf(UpdatesUiState(isLoaded = true, groups = listOf(group), total = 1)))
    }

    @Test
    fun `a feed that is not read yet says nothing under the name`() {
        assertNull(UpdatesRules.subtitleOf(UpdatesUiState(isLoaded = false, total = 4)))
    }

    @Test
    fun `an empty feed is caught up and a full one counts its titles`() {
        assertEquals(UpdatesSubtitle.CaughtUp, UpdatesRules.subtitleOf(UpdatesUiState(isLoaded = true)))
        assertEquals(UpdatesSubtitle.Titles(1), UpdatesRules.subtitleOf(UpdatesUiState(isLoaded = true, total = 1)))
        assertEquals(UpdatesSubtitle.Titles(7), UpdatesRules.subtitleOf(UpdatesUiState(isLoaded = true, total = 7)))
    }

    @Test
    fun `a title keeps one key by its source and id whatever else changes`() {
        assertEquals("row:alpha:1", UpdatesRules.rowKey(row()))
        assertEquals(UpdatesRules.rowKey(row()), UpdatesRules.rowKey(row().copy(newChapterCount = 9, title = "Renamed")))
        assertTrue(UpdatesRules.rowKey(row("alpha", "1")) != UpdatesRules.rowKey(row("beta", "1")))
        assertTrue(UpdatesRules.rowKey(row("alpha", "1")) != UpdatesRules.rowKey(row("alpha", "2")))
    }

    @Test
    fun `the limits are the ones the feed settings offer in their order`() {
        assertEquals(UpdatesFeedSettings.LIMITS, UpdatesRules.limits)
        assertEquals(UpdatesRules.limits.sorted(), UpdatesRules.limits)
        assertTrue(UpdatesFeedSettings.DEFAULT_LIMIT in UpdatesRules.limits)
    }
}
