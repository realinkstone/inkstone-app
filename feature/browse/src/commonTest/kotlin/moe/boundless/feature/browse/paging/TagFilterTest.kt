package moe.boundless.feature.browse.paging

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SearchTag
import moe.boundless.feature.browse.TagStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagFilterTest {
    private val action = SearchTag("action", "Action")
    private val drama = SearchTag("drama", "Drama")

    @Test
    fun `a fresh filter is due to ask`() {
        val filter = TagFilter()

        assertEquals(TagStatus.NotLoaded, filter.state.status)
        assertTrue(filter.canAsk)
    }

    @Test
    fun `asking shows loading and is not asked again meanwhile`() {
        val filter = TagFilter()

        filter.asking()

        assertEquals(TagStatus.Loading, filter.state.status)
        assertFalse(filter.canAsk)
    }

    @Test
    fun `tags are listed and not asked again`() {
        val filter = TagFilter()
        filter.asking()

        filter.answered(Outcome.Success(listOf(action, drama)))

        assertEquals(TagStatus.Ready, filter.state.status)
        assertEquals(listOf(action, drama), filter.state.available)
        assertFalse(filter.canAsk)
    }

    @Test
    fun `a tag id the source repeats keeps its first entry`() {
        val filter = TagFilter()

        filter.answered(Outcome.Success(listOf(action, SearchTag("action", "Again"), drama)))

        assertEquals(listOf(action, drama), filter.state.available)
    }

    @Test
    fun `no tags make the filter unavailable for good`() {
        val filter = TagFilter()

        filter.answered(Outcome.Success(emptyList()))

        assertEquals(TagStatus.Unavailable, filter.state.status)
        assertFalse(filter.canAsk)
    }

    @Test
    fun `a failure is due to ask again`() {
        val filter = TagFilter()
        filter.asking()

        filter.answered(Outcome.Failure(AppError.Source("filter down")))

        assertEquals(TagStatus.Failed, filter.state.status)
        assertTrue(filter.canAsk)
    }

    @Test
    fun `a cancelled call is due again and a finished one is left alone`() {
        val filter = TagFilter()
        filter.asking()
        filter.cancelled()
        assertEquals(TagStatus.NotLoaded, filter.state.status)

        filter.answered(Outcome.Success(listOf(action)))
        filter.cancelled()

        assertEquals(TagStatus.Ready, filter.state.status)
    }

    @Test
    fun `tags are chosen in order and unchosen by choosing them again`() {
        val filter = TagFilter()

        filter.toggle("b")
        filter.toggle("a")
        assertEquals(listOf("b", "a"), filter.selectedIds)

        filter.toggle("b")
        assertEquals(listOf("a"), filter.selectedIds)

        filter.clear()
        assertEquals(emptyList(), filter.selectedIds)
    }

    @Test
    fun `the chosen tags stay while the answer arrives`() {
        val filter = TagFilter()
        filter.toggle("drama")

        filter.answered(Outcome.Success(listOf(action, drama)))

        assertEquals(listOf("drama"), filter.selectedIds)
    }
}
