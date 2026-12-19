package moe.boundless.data.comments

internal fun comment(
    id: String,
    parentId: String? = null,
    chapter: Double? = null,
    status: String = "visible",
    blocked: Boolean = false,
    body: String? = "text $id",
) = Comment(
    id = id,
    parentId = parentId,
    depth = if (parentId == null) 0 else 1,
    body = body,
    isSpoiler = false,
    chapterLabel = chapter?.let { ChapterNumbers.labelOf(it) },
    chapterNumber = chapter,
    rating = null,
    gifUrl = null,
    status = status,
    createdAtMillis = 0,
    blockedAuthor = blocked,
    author = null,
    score = 0,
    reactions = emptyList(),
)
