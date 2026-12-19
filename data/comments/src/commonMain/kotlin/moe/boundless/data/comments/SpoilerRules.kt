package moe.boundless.data.comments

/** Which thread roots show: the open chapter, up to the reader's progress, or all. */
public enum class VisibilityMode(
    /** The name the preference stores. */
    public val storedName: String,
) {
    ThisChapter("thisChapter"),
    UpToProgress("upToProgress"),
    All("all"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The mode stored as [name], or [All] for an unknown name or null. */
        public fun parse(name: String?): VisibilityMode = entries.firstOrNull { it.storedName == name } ?: All
    }
}

/** How one comment shows under the current filter and spoiler protection. */
public data class CommentVisibility(
    /** False when the filter hides this comment or its thread root. */
    val visible: Boolean,
    /** Past the viewer's progress, or under a root that is. */
    val blurred: Boolean = false,
    /** The chapter that caused the blur, like "Ch. 12". Null unless [blurred]. */
    val blurChapterLabel: String? = null,
    val chapterNumber: Double? = null,
) {
    /** Nothing known: shown plain. */
    public companion object {
        public val Shown: CommentVisibility = CommentVisibility(visible = true)
    }
}

/** Every comment's [CommentVisibility] for one filter and progress. */
public data class CommentVisibilityResult(
    /** The mode that applied, see [SpoilerRules.effectiveMode]. */
    val mode: VisibilityMode,
    val byId: Map<String, CommentVisibility>,
    /** Counted comments shown, replies and blurred ones included. */
    val visibleCount: Int,
    /** Counted comments the filter hides. */
    val hiddenCount: Int,
) {
    /** The visibility of [id], plain when nothing is known of it. */
    public fun of(id: String): CommentVisibility = byId[id] ?: CommentVisibility.Shown

    /** The visible comments in order, whole threads, ready for [buildThreadItems]. */
    public fun filter(comments: List<Comment>): List<Comment> = comments.filter { of(it.id).visible }
}

/** What a viewer may see by how far they have read (the Flutter `comment_visibility.dart`). */
public object SpoilerRules {
    /** [mode] as it applies: "this chapter" needs an open chapter, else all. */
    public fun effectiveMode(
        mode: VisibilityMode,
        openChapter: Double?,
    ): VisibilityMode = if (mode == VisibilityMode.ThisChapter && openChapter == null) VisibilityMode.All else mode

    /** The modes a screen offers, in picker order. */
    public fun availableModes(openChapter: Double?): List<VisibilityMode> =
        listOfNotNull(
            VisibilityMode.ThisChapter.takeIf {
                openChapter !=
                    null
            },
            VisibilityMode.UpToProgress,
            VisibilityMode.All,
        )

    /** True when no chapter of the title has been read. */
    public fun hasNoProgress(progress: Double): Boolean = (ChapterNumbers.normalize(progress) ?: 0.0) == 0.0

    /** "Ch. 12" when [comment] is past [progress] and protection is on, else null. */
    public fun spoilerChapter(
        comment: Comment,
        progress: Double,
        spoilerProtection: Boolean = true,
    ): String? {
        val number = comment.chapterNumber
        if (!spoilerProtection || number == null) return null
        val reached = ChapterNumbers.normalize(progress) ?: 0.0
        return if (ChapterNumbers.after(number, reached)) ChapterNumbers.labelOf(number) else null
    }

    /** The mode decides on roots, replies follow; protection blurs what is past [progress]. */
    public fun compute(
        comments: List<Comment>,
        mode: VisibilityMode,
        progress: Double,
        openChapter: Double?,
        spoilerProtection: Boolean = true,
    ): CommentVisibilityResult {
        val open = ChapterNumbers.normalize(openChapter)
        val reached = ChapterNumbers.normalize(progress) ?: 0.0
        val effective = effectiveMode(mode, open)
        val byId = comments.associateBy { it.id }
        val items = buildThreadItems(comments, expandedParents = comments.mapTo(HashSet()) { it.id })

        fun passes(comment: Comment): Boolean {
            val number = comment.chapterNumber
            return when (effective) {
                VisibilityMode.All -> true
                VisibilityMode.ThisChapter -> number != null && open != null && ChapterNumbers.same(number, open)
                VisibilityMode.UpToProgress -> number == null || !ChapterNumbers.after(number, reached)
            }
        }

        val out = HashMap<String, CommentVisibility>()
        var shown = 0
        var hidden = 0
        var rootShown = false
        var rootBlur: String? = null
        for (item in items) {
            if (item !is ThreadItem.Row) continue
            val comment = byId.getValue(item.id)
            if (!item.isReply) {
                rootShown = passes(comment)
                rootBlur = if (rootShown) spoilerChapter(comment, reached, spoilerProtection) else null
            }
            val counted = comment.isCounted()
            if (!rootShown) {
                out[comment.id] = CommentVisibility(visible = false, chapterNumber = comment.chapterNumber)
                if (counted) hidden += 1
                continue
            }
            val blur = spoilerChapter(comment, reached, spoilerProtection) ?: rootBlur
            val blurred = blur != null && counted
            out[comment.id] =
                CommentVisibility(
                    visible = true,
                    blurred = blurred,
                    blurChapterLabel = if (blurred) blur else null,
                    chapterNumber = comment.chapterNumber,
                )
            if (counted) shown += 1
        }
        return CommentVisibilityResult(mode = effective, byId = out, visibleCount = shown, hiddenCount = hidden)
    }
}
