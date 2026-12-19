package moe.boundless.data.social

import moe.boundless.core.model.community.FriendPage
import moe.boundless.core.model.community.FriendSettings
import moe.boundless.core.model.community.FriendsState
import moe.boundless.core.model.community.OtherFriends
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.TitleReaders

/**
 * The reader's friends, over `/social`. Friends are mutual and private, not a feed. Every call needs the account; signed out it
 * fails as [CommunityError.Unauthorized] without a request. Rules (limits, who may ask) are the server's.
 */
public interface FriendsRepository {
    /** Incoming and outgoing requests, nudges and the counts. */
    public suspend fun state(): CommunityResult<FriendsState>

    /** The reader's own friends, 12 a page from [offset]. */
    public suspend fun friends(offset: Int): CommunityResult<FriendPage>

    /** Another reader's friends. The page says `hidden` when they do not allow it. */
    public suspend fun friendsOf(
        username: String,
        offset: Int,
    ): CommunityResult<OtherFriends>

    public suspend fun sendRequest(username: String): CommunityResult<Unit>

    public suspend fun cancelRequest(username: String): CommunityResult<Unit>

    public suspend fun respond(
        username: String,
        accept: Boolean,
    ): CommunityResult<Unit>

    public suspend fun declineAll(): CommunityResult<Unit>

    public suspend fun removeFriend(username: String): CommunityResult<Unit>

    public suspend fun blocks(): CommunityResult<List<Person>>

    public suspend fun block(username: String): CommunityResult<Unit>

    public suspend fun unblock(username: String): CommunityResult<Unit>

    public suspend fun settings(): CommunityResult<FriendSettings>

    public suspend fun saveSettings(settings: FriendSettings): CommunityResult<FriendSettings>

    /** A fixed nudge to a friend, once a day per friend. Too soon is [CommunityError.NudgeToday]. */
    public suspend fun nudge(username: String): CommunityResult<Unit>

    /** The friends who share what they read and are on the title with [titleKey], the catalog key. */
    public suspend fun reading(titleKey: String): CommunityResult<TitleReaders>

    public suspend fun report(
        username: String,
        reason: String,
    ): CommunityResult<Unit>
}
