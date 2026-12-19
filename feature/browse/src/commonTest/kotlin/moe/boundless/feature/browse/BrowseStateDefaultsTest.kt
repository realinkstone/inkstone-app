package moe.boundless.feature.browse

import moe.boundless.core.model.design.BrowseLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowseStateDefaultsTest {
    @Test
    fun `a fresh source screen waits for the installed list and shows nothing`() {
        val state = SourceBrowseUiState()

        assertEquals(BrowseAvailability.Loading, state.availability)
        assertTrue(state.items.isEmpty())
        assertTrue(state.feeds.isEmpty())
        assertNull(state.error)
        assertNull(state.emptyReason)
        assertNull(state.navRequest)
    }

    @Test
    fun `a fresh pager is idle with nothing loaded`() {
        val paging = PagingState()

        assertFalse(paging.isLoading)
        assertFalse(paging.isReplacing)
        assertFalse(paging.endReached)
        assertFalse(paging.autoFillStopped)
        assertEquals(0, paging.pagesLoaded)
    }

    @Test
    fun `the tag filter starts unloaded with nothing chosen`() {
        val tags = TagFilterState()

        assertEquals(TagStatus.NotLoaded, tags.status)
        assertTrue(tags.selectedIds.isEmpty())
    }

    @Test
    fun `the filter button shows until the source is known to declare no filter`() {
        val shown = TagStatus.entries.filter { TagFilterState(status = it).showsFilterButton }

        assertEquals(
            listOf(TagStatus.NotLoaded, TagStatus.Loading, TagStatus.Ready, TagStatus.Failed),
            shown,
        )
    }

    @Test
    fun `the feed row shows only for a source with feeds and no search or tag filter`() {
        val feeds = listOf(FeedChip(id = "popular", name = "Popular", pinned = false))

        val topBar = SourceBrowseUiState(layout = BrowseLayout.TopBar, feeds = feeds)

        assertTrue(topBar.showsFeedRow)
        assertFalse(SourceBrowseUiState(layout = BrowseLayout.TopBar).showsFeedRow)
        assertFalse(topBar.copy(query = "naruto").showsFeedRow)
        assertFalse(topBar.copy(tags = TagFilterState(selectedIds = listOf("action"))).showsFeedRow)
        assertFalse(SourceBrowseUiState(feeds = feeds).showsFeedRow, "the List layout has no feed row")
    }

    @Test
    fun `the rows show only in the List layout for a source with feeds and nothing narrowing it`() {
        val feeds = listOf(FeedChip(id = "popular", name = "Popular", pinned = false))
        val list = SourceBrowseUiState(feeds = feeds)

        assertEquals(BrowseLayout.Sectioned, list.layout)
        assertTrue(list.showsSections)
        assertFalse(SourceBrowseUiState().showsSections)
        assertFalse(list.copy(query = "naruto").showsSections)
        assertFalse(list.copy(tags = TagFilterState(selectedIds = listOf("action"))).showsSections)
        assertFalse(list.copy(seeAll = true).showsSections)
        assertFalse(list.copy(layout = BrowseLayout.TopBar).showsSections)
    }

    @Test
    fun `the browse tab waits for the installed list before it shows an empty state`() {
        assertFalse(BrowseHomeUiState().isLoaded)
    }
}
