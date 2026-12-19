package moe.boundless.data.account

/**
 * What a sign in proves. The tokens are credentials, so [toString] never prints them: a session in a log line or a crash report
 * must not hand over the account.
 */
public class AccountSession(
    public val accessToken: String,
    public val refreshToken: String,
    /** When [accessToken] stops working, in epoch seconds. */
    public val expiresAtEpochSeconds: Long,
    public val userId: String,
    public val email: String,
    public val isAnonymous: Boolean,
) {
    /** True for a user with an email who is not anonymous. An anonymous session is no account, as in the Flutter app. */
    public val isSignedIn: Boolean get() = !isAnonymous && email.isNotBlank()

    override fun equals(other: Any?): Boolean =
        other is AccountSession &&
            accessToken == other.accessToken &&
            refreshToken == other.refreshToken &&
            expiresAtEpochSeconds == other.expiresAtEpochSeconds &&
            userId == other.userId &&
            email == other.email &&
            isAnonymous == other.isAnonymous

    override fun hashCode(): Int = listOf(accessToken, refreshToken, expiresAtEpochSeconds, userId, email, isAnonymous).hashCode()

    override fun toString(): String = "AccountSession(userId=$userId, email=$email, anonymous=$isAnonymous, tokens=hidden)"
}

/** A role on the site, such as creator or moderator. [key] is stable, [label] is what the reader sees. */
public data class AccountRole(
    val key: String,
    val label: String,
    val description: String,
)

/** A tag on a profile. */
public data class AccountTag(
    val key: String,
    val label: String,
    val description: String,
)

/** The level of the reader's Discord rank, when the account is linked to one. */
public data class AccountRank(
    val level: Int,
    val xp: Int,
    /** Progress to the next level, 0 to 100. */
    val percent: Double,
    val milestoneName: String?,
)

/** The reader's profile as `/me` answers it. Fields a server leaves out read as empty, never as a failure. */
public data class AccountProfile(
    val id: String,
    val email: String,
    val username: String,
    val displayName: String,
    val bio: String,
    val role: AccountRole?,
    val tags: List<AccountTag>,
    val verified: Boolean,
    /** A colour as the site writes it, such as `#7c5cff`. May be empty. */
    val accent: String,
    val avatarUrl: String,
    val bannerUrl: String?,
    val patreonLabel: String?,
    val advancedContentUnlocked: Boolean,
    val discordLinked: Boolean,
    val rank: AccountRank?,
    /** The account may attach an animated GIF to a comment, so the composer offers the picker. */
    val canAnimate: Boolean = false,
)

/** A code that links this account to a Discord account: the reader runs `/link code:<code>` in Discord before [expiresAt]. */
public data class DiscordLinkCode(
    val code: String,
    /** When the code stops working, as the server writes it (an ISO time). */
    val expiresAt: String,
)

/** Where the account stands. */
public sealed interface AccountState {
    /** The stored session is being read. */
    public data object Loading : AccountState

    public data object SignedOut : AccountState

    /** [profile] is null until `/me` has answered, and stays null while offline. */
    public data class SignedIn(
        val session: AccountSession,
        val profile: AccountProfile?,
    ) : AccountState
}
