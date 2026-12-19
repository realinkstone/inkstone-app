package moe.boundless.core.model.library

/**
 * How a category orders its titles. [storedName] is the Flutter string, so a backup record maps one to one and an unknown
 * stored name reads as [LibraryDefault].
 */
public enum class CategorySortMode(
    /** The name the mode is stored under, the Flutter name. */
    public val storedName: String,
) {
    /** Use the Library's own sort. */
    LibraryDefault("libraryDefault"),

    /**
     * The order the reader gave the titles of this category. Stored and ordered, but nothing in this slice lets a reader arrange
     * titles, so it is not [offered]: a shelf has it only when an import brought it, and then it keeps working.
     */
    CustomOrder("customOrder"),
    Title("title"),
    DateAdded("dateAdded"),
    LastRead("lastRead"),
    ChapterCount("chapterCount"),
    TrackerScore("trackerScore"),
    LatestUpdated("latestUpdated"),
    Random("random"),
    UnreadCount("unreadCount"),
    ReadingProgress("readingProgress"),
    NewChapters("newChapters"),
    ;

    /** The modes a sort dialog offers, and the way back from a stored name. */
    public companion object {
        /** The modes a sort dialog offers: every one but [CustomOrder]. */
        public val offered: List<CategorySortMode> = entries.filter { it != CustomOrder }

        /** The mode stored as [stored], or [LibraryDefault] for a text this build does not know. */
        public fun fromStored(stored: String?): CategorySortMode = entries.firstOrNull { it.storedName == stored } ?: LibraryDefault
    }
}

/** One shelf of the Library. [id] is a uuid, generated on the device that created it, the same on every device. */
public data class Category(
    val id: String,
    val name: String,
    /** Place in the tab rail, counting from zero. */
    val sortOrder: Int,
    /** Moved by a create, a rename, a reorder. The options below never move it (they stay on the device). */
    val updatedAtEpochMillis: Long,
    /** Whether automatic update checks include the titles of this category. */
    val trackUpdates: Boolean = true,
    val sortMode: CategorySortMode = CategorySortMode.LibraryDefault,
    val sortDescending: Boolean = false,
    /** Whether the category gets a tab in the Library. */
    val showInLibrary: Boolean = true,
)

/** A [category] and how many titles are filed in it. */
public data class CategorySummary(
    val category: Category,
    val titleCount: Int,
)

/** The local options of a category that a Manage Categories screen edits in one write. */
public data class CategoryOptions(
    val trackUpdates: Boolean,
    val sortMode: CategorySortMode,
    val sortDescending: Boolean,
    val showInLibrary: Boolean,
)

/** How many of a selection of titles are filed in one category, for the tri state checkbox of the assignment sheet. */
public enum class CategoryMembership {
    None,
    Some,
    All,
}

/**
 * The text of the two refusals the Flutter store threw, so every screen shows the same sentence. Names compare ignoring
 * case and surrounding spaces.
 */
public object CategoryNames {
    /** The name as stored: trimmed. */
    public fun clean(name: String): String = name.trim()

    /** The key two names are equal by. */
    public fun key(name: String): String = clean(name).lowercase()

    /** The sentence for an empty name, in the words of the Flutter store. */
    public const val EMPTY_MESSAGE: String = "Category name cannot be empty"

    /** The sentence for a name another shelf already has. */
    public fun duplicateMessage(name: String): String = "A category named \"${clean(name)}\" already exists"
}
