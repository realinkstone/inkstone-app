package moe.boundless.data.account

import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Outcome

/**
 * The reader's account on boundless.moe. Nothing in the app needs it: a reader who never signs in loses only what an account
 * adds. Every call returns an [Outcome] with the server's own words for a refusal.
 */
public interface AccountRepository {
    public val state: StateFlow<AccountState>

    /** Whether a real account is signed in, now and after every change. What the content rules read as "signed in". */
    public val signedIn: StateFlow<Boolean>

    /** Reads the stored session once, at start. Calling it again does nothing. */
    public suspend fun restore()

    /**
     * Signs in. [identifier] is an email or a username, [captchaToken] the answer a person gave to the site's check (blank when the
     * server asks for none). A username is resolved to its email first.
     */
    public suspend fun signIn(
        identifier: String,
        password: String,
        captchaToken: String,
    ): Outcome<Unit>

    /** Signs out. The local session is gone before this returns, whatever the network does. */
    public suspend fun signOut()

    /**
     * A token that works now, refreshed first when it is about to end, or null when nobody is signed in or the token cannot be
     * renewed. Sync and posting ask for it per call and never hold one.
     */
    public suspend fun accessToken(): String?

    /** Loads the profile into [state]. A failure leaves the reader signed in. */
    public suspend fun refreshProfile(): Outcome<AccountProfile>

    /**
     * Redeems [code] from the Discord bot's `/unrestricted-content` command. On success the profile is loaded again, which unlocks
     * restricted content on this device. The server's own words come back for a code that is wrong, spent or expired.
     */
    public suspend fun redeemUnrestrictedCode(code: String): Outcome<Unit>

    /**
     * Makes an account through the site's own sign up and, when the site hands back a session, signs in with it. A form that did not
     * pass comes back as [RegisterResult.Invalid] with a message for each field, not as a failure.
     */
    public suspend fun register(input: RegisterInput): Outcome<RegisterResult>

    /** Deletes the account for good after the password is checked again, then signs out here. The server removes everything it holds. */
    public suspend fun deleteAccount(password: String): Outcome<Unit>

    /** Saves the changes to the profile, then loads it again. */
    public suspend fun updateProfile(changes: ProfileChanges): Outcome<Unit>

    /** Asks for a code that links this account to Discord. */
    public suspend fun setProfileImage(
        kind: ProfileImageKind,
        bytes: ByteArray,
        mime: String,
    ): Outcome<Unit>

    /** Takes the profile picture or background down. */
    public suspend fun removeProfileImage(kind: ProfileImageKind): Outcome<Unit>

    public suspend fun requestDiscordLinkCode(): Outcome<DiscordLinkCode>

    /** Unlinks Discord from this account, then loads the profile again. */
    public suspend fun unlinkDiscord(): Outcome<Unit>
}

/**
 * Where "restricted content is unlocked" is kept: the account's entitlement, written here whenever the profile says so and cleared
 * when nobody is signed in. A seam, so the account module does not depend on the preference store; the settings feature binds it.
 */
public fun interface AdvancedContentSink {
    public suspend fun set(unlocked: Boolean)
}
