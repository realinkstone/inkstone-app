package moe.boundless.core.model.community

/** What a friend lets others see, shown as the server sent it. */
public data class ReadingNow(
    val title: String,
    val chapter: String?,
)

/** One friend in the reader's own list. A null field is something the friend does not share. */
public data class FriendRow(
    val person: Person,
    val readingNow: ReadingNow?,
    val streak: Int?,
    val lastActiveMillis: Long?,
)

/** A person and when the request or nudge happened. */
public data class PersonAt(
    val person: Person,
    val atMillis: Long,
)

public data class FriendCounts(
    val likes: Int,
    val friends: Int,
    val viewsTotal: Int,
    /** Shares the reader has not opened. */
    val shares: Int = 0,
)

/** The requests and nudges waiting for the reader, and their counts. */
public data class FriendsState(
    val incoming: List<PersonAt>,
    val outgoing: List<PersonAt>,
    val counts: FriendCounts,
    val nudges: List<PersonAt>,
)

public data class FriendPage(
    val items: List<FriendRow>,
    val total: Int,
    val more: Boolean,
)

/** Another reader's friends, when they allow it. [hidden] is true when they do not and [items] is empty. */
public data class OtherFriends(
    val items: List<Person>,
    val total: Int,
    val more: Boolean,
    val hidden: Boolean,
)

/** Who may nudge the reader. */
public enum class NudgesFrom(
    public val key: String,
) {
    Friends("friends"),
    Nobody("nobody"),
    ;

    public companion object {
        public fun of(key: String?): NudgesFrom = entries.firstOrNull { it.key == key } ?: Friends
    }
}

/**
 * The reader's friend privacy. [requestsFrom] is the site's own word for who may send requests, passed through untouched
 * because the website owns its choices.
 */
public data class FriendSettings(
    val requestsFrom: String?,
    val shareReading: Boolean,
    val shareStreak: Boolean,
    val shareLastActive: Boolean,
    val showInFriendsReading: Boolean,
    val nudgesFrom: NudgesFrom,
    val sharesFrom: SharesFrom = SharesFrom.Friends,
)

/** A friend reading the title the reader is looking at. */
public data class FriendReading(
    val person: Person,
    val chapter: String?,
)

public data class TitleReaders(
    val friends: List<FriendReading>,
    val total: Int,
)
