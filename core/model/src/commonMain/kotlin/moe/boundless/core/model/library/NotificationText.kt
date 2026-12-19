package moe.boundless.core.model.library

/**
 * The words of the new chapters notification. A background check builds its notification where no screen holds the language, so the
 * platform that has the language sets [NotificationTexts.current] once at start; until then, and in tests, the words are English.
 */
public interface NotificationText {
    public fun genericTitle(): String

    public fun genericBody(): String

    public fun genericSummary(): String

    /** "3 new chapters." for one title. */
    public fun chaptersBody(chapters: Int): String

    /** "5 new chapters across 2 titles." */
    public fun groupedSummary(
        chapters: Int,
        titles: Int,
    ): String

    /** "and 3 more titles". */
    public fun more(titles: Int): String
}

/** Where the words of the notifications are kept. */
public object NotificationTexts {
    /** English, the words of the Flutter app. */
    public val English: NotificationText =
        object : NotificationText {
            override fun genericTitle(): String = "New Chapters"

            override fun genericBody(): String = "A title in your library has new chapters."

            override fun genericSummary(): String = "New chapters are ready in your library."

            override fun chaptersBody(chapters: Int): String = "$chapters new ${if (chapters == 1) "chapter" else "chapters"}."

            override fun groupedSummary(
                chapters: Int,
                titles: Int,
            ): String =
                "$chapters new ${if (chapters == 1) "chapter" else "chapters"} across $titles ${if (titles == 1) "title" else "titles"}."

            override fun more(titles: Int): String = "and $titles more ${if (titles == 1) "title" else "titles"}"
        }

    /** The words in use. */
    public var current: NotificationText = English
}
