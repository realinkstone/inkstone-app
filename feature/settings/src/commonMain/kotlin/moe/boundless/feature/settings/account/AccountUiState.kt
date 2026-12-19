package moe.boundless.feature.settings.account

import moe.boundless.core.common.UserMessage
import moe.boundless.data.account.AccountProfile
import moe.boundless.data.account.DiscordLinkCode
import moe.boundless.data.account.ProfileChanges
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterFieldErrors
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.data.account.sync.SyncReport

/** The reader who is signed in. [profile] is null until `/me` has answered, and while offline; [email] is always known. */
public data class SignedInAccount(
    val email: String,
    val profile: AccountProfile? = null,
)

/** Everything the Account page shows: the sign in form while nobody is signed in, the profile card once somebody is. */
public data class AccountUiState(
    /** Whether the stored session has been read. Until then the page shows a spinner, not a form that could flash. */
    val isLoaded: Boolean = false,
    /** The signed in reader, or null for the sign in form. */
    val account: SignedInAccount? = null,
    /** True while a sign in is on its way. A second tap meanwhile is ignored. */
    val isSubmitting: Boolean = false,
    val isLoadingProfile: Boolean = false,
    /** True while a redemption code is being sent. */
    val isRedeeming: Boolean = false,
    /** Why the last redemption failed, in the server's words. Stays until the reader edits the code or tries again. */
    val redeemError: String? = null,
    /** The code to run in Discord to link it, once asked for and until the link shows in the profile. */
    val discordCode: DiscordLinkCode? = null,
    val isRequestingDiscordCode: Boolean = false,
    val isUnlinkingDiscord: Boolean = false,
    /** The library sync that is running, or null. The buttons are off while one runs. */
    val syncing: SyncAction? = null,
    /** Sync Only on Wi-Fi, the switch under the sync card. Stored with the Network settings. */
    val syncWifiOnly: Boolean = false,
    /** Automatic Sync: every chapter marked read or unread goes to the account on its own and the marks of other devices come back. */
    val autoSync: Boolean = true,
    /** What the last library sync of this visit did. */
    val lastSync: SyncReport? = null,
    /** True while an account is being made, deleted or edited. A second tap meanwhile is ignored. */
    val isMaking: Boolean = false,
    val isDeleting: Boolean = false,
    val isSavingProfile: Boolean = false,
    /** The picture being sent or taken down, or null. */
    val savingImage: ProfileImageKind? = null,
    /** The site's messages for the sign up form, each for its own field. Cleared when the reader edits the form or tries again. */
    val signUpErrors: RegisterFieldErrors = RegisterFieldErrors(),
    /** The address a confirmation email went to, when an account was made but cannot sign in until it is confirmed. */
    val pendingEmail: String? = null,
    /** Why the last delete failed, in the server's words. */
    val deleteError: String? = null,
    /** Why the last sign in failed, in the server's words. Stays until the reader edits the form or tries again. */
    val signInError: String? = null,
    /** A notice for the reader, such as a profile that could not load. The view shows it once, then sends MessageShown. */
    val message: UserMessage? = null,
)

/** What the reader can do on the Account page. */
public sealed interface AccountEvent {
    /**
     * Signs in. [identifier] is an email or a username. [captchaToken] is what the hCaptcha sheet returned: the page always shows
     * the check first, so the token is there when the form is sent.
     */
    public data class SignIn(
        val identifier: String,
        val password: String,
        val captchaToken: String,
    ) : AccountEvent

    public data object SignOut : AccountEvent

    /** Makes an account. [input] carries the check the page ran first, like a sign in does. */
    public data class SignUp(
        val input: RegisterInput,
    ) : AccountEvent

    /** Deletes the account for good after [password] is checked again. The page confirms before it sends this. */
    public data class DeleteAccount(
        val password: String,
    ) : AccountEvent

    /** Saves the profile. A null field is left as it is. */
    public data class SaveProfile(
        val changes: ProfileChanges,
    ) : AccountEvent

    /** Puts [bytes], a finished image of type [mime], up as the profile picture or background. */
    public class SetProfileImage(
        public val kind: ProfileImageKind,
        public val bytes: ByteArray,
        public val mime: String,
    ) : AccountEvent

    /** Takes the profile picture or background down. */
    public data class RemoveProfileImage(
        val kind: ProfileImageKind,
    ) : AccountEvent

    /** The chosen picture could not be read, or is too big once squeezed. */
    public data object ProfileImageUnreadable : AccountEvent

    /** Loads the profile again. */
    public data object RefreshProfile : AccountEvent

    /** Turns Sync Only on Wi-Fi on or off. It is the same setting as the one on the Network page. */
    public data class SetSyncWifiOnly(
        val on: Boolean,
    ) : AccountEvent

    /** Turns Automatic Sync of read marks on or off. */
    public data class SetAutoSync(
        val on: Boolean,
    ) : AccountEvent

    /** Runs a library sync: Push or Pull, as a merge or a replace. The page confirms a replace before it sends this. */
    public data class Sync(
        val action: SyncAction,
    ) : AccountEvent

    /** Redeems [code] from the Discord bot's `/unrestricted-content` command, which unlocks restricted content. */
    public data class RedeemCode(
        val code: String,
    ) : AccountEvent

    /** Asks for a code that links this account to Discord. */
    public data object LinkDiscord : AccountEvent

    /** Unlinks Discord from this account. */
    public data object UnlinkDiscord : AccountEvent

    /** Clears the sign in and redemption errors, as when the reader starts typing again. */
    public data object ClearError : AccountEvent

    public data class MessageShown(
        val id: Long,
    ) : AccountEvent
}
