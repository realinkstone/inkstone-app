package moe.boundless.data.comments

/** One row of a thread in the order it shows. */
public sealed interface ThreadItem {
    /** A comment, a reply when [isReply]. */
    public data class Row(
        val id: String,
        val isReply: Boolean = false,
        val hasRepliesBelow: Boolean = false,
        val isLastVisibleReply: Boolean = false,
    ) : ThreadItem

    /** "Show N more replies" under the root [parentId]. */
    public data class MoreReplies(
        val parentId: String,
        val hidden: Int,
    ) : ThreadItem
}

private const val COLLAPSE_ABOVE = 3
private const val COLLAPSED_SHOWN = 2

/** Comments a reader can see: visible and not from someone they blocked. */
public fun Comment.isCounted(): Boolean = status == "visible" && !blockedAuthor

/**
 * The top level comments in server order, each followed by its replies, which collapse to two once there are more than three
 * unless the root is in [expandedParents] (the Flutter `buildThreadItems`).
 */
public fun buildThreadItems(
    comments: List<Comment>,
    expandedParents: Set<String> = emptySet(),
): List<ThreadItem> {
    val byId = comments.associateBy { it.id }

    // The topmost ancestor present, so replies of replies join its group.
    fun rootOf(comment: Comment): String? {
        var current = comment
        val seen = hashSetOf(comment.id)
        var top: String? = null
        while (current.parentId != null) {
            val parent = byId[current.parentId] ?: break
            if (!seen.add(parent.id)) break
            top = parent.id
            current = parent
        }
        return top
    }

    val roots = ArrayList<String>()
    val replies = HashMap<String, MutableList<String>>()
    for (comment in comments) {
        val root = if (comment.parentId == null) null else rootOf(comment)
        if (root == null) roots += comment.id else replies.getOrPut(root) { ArrayList() }.add(comment.id)
    }
    val items = ArrayList<ThreadItem>()
    for (id in roots) {
        val group = replies[id].orEmpty()
        items += ThreadItem.Row(id = id, hasRepliesBelow = group.isNotEmpty())
        if (group.isEmpty()) continue
        val collapse = group.size > COLLAPSE_ABOVE && id !in expandedParents
        val shown = if (collapse) group.take(COLLAPSED_SHOWN) else group
        shown.forEachIndexed { index, reply ->
            items += ThreadItem.Row(id = reply, isReply = true, isLastVisibleReply = !collapse && index == shown.lastIndex)
        }
        if (collapse) items += ThreadItem.MoreReplies(parentId = id, hidden = group.size - COLLAPSED_SHOWN)
    }
    return items
}
