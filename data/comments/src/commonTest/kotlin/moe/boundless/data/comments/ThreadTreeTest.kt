package moe.boundless.data.comments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThreadTreeTest {
    private fun ids(items: List<ThreadItem>) =
        items.map { if (it is ThreadItem.Row) it.id else "more:${(it as ThreadItem.MoreReplies).hidden}" }

    @Test
    fun `roots keep the server order and each is followed by its replies`() {
        val items =
            buildThreadItems(listOf(comment("a"), comment("b"), comment("a1", parentId = "a"), comment("a2", parentId = "a")))

        assertEquals(listOf("a", "a1", "a2", "b"), ids(items))
        assertTrue((items[0] as ThreadItem.Row).hasRepliesBelow)
        assertTrue((items[2] as ThreadItem.Row).isLastVisibleReply)
        assertFalse((items[1] as ThreadItem.Row).isLastVisibleReply)
    }

    @Test
    fun `a reply of a reply joins the group of its topmost ancestor`() {
        val items = buildThreadItems(listOf(comment("a"), comment("a1", parentId = "a"), comment("a1x", parentId = "a1")))

        assertEquals(listOf("a", "a1", "a1x"), ids(items))
    }

    @Test
    fun `a reply to a comment the server did not send is a root`() {
        assertEquals(listOf("x"), ids(buildThreadItems(listOf(comment("x", parentId = "gone")))))
    }

    @Test
    fun `more than three replies collapse to two with a count until the root is expanded`() {
        val comments = listOf(comment("a")) + (1..5).map { comment("r$it", parentId = "a") }

        assertEquals(listOf("a", "r1", "r2", "more:3"), ids(buildThreadItems(comments)))
        assertEquals(listOf("a", "r1", "r2", "r3", "r4", "r5"), ids(buildThreadItems(comments, expandedParents = setOf("a"))))
    }

    @Test
    fun `three replies show whole`() {
        val comments = listOf(comment("a")) + (1..3).map { comment("r$it", parentId = "a") }

        assertEquals(listOf("a", "r1", "r2", "r3"), ids(buildThreadItems(comments)))
    }

    @Test
    fun `a loop of parents ends and shows no root as the Flutter thread does`() {
        val items = buildThreadItems(listOf(comment("a", parentId = "b"), comment("b", parentId = "a")))

        assertTrue(items.isEmpty())
    }

    @Test
    fun `only visible comments of unblocked authors count`() {
        assertTrue(comment("a").isCounted())
        assertFalse(comment("a", status = "deleted").isCounted())
        assertFalse(comment("a", blocked = true).isCounted())
    }
}
