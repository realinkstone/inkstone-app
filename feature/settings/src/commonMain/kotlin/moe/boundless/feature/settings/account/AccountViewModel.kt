package moe.boundless.feature.settings.account

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppError
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.runDetached
import moe.boundless.core.preferences.AccountSyncPreferences
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.ProfileChanges
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterFieldErrors
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.RegisterResult
import moe.boundless.data.account.sync.LibrarySync
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.data.account.sync.SyncReport
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.feature.settings.network.syncRefusal

private const val SIGN_IN_FAILED = "Could not sign in. Try again."
private const val SIGN_UP_FAILED = "Could not create the account. Try again."
private const val DELETE_FAILED = "Could not delete the account. Try again."
private const val DELETED = "Your account has been deleted."
private const val PROFILE_SAVED = "Profile saved."
private const val IMAGE_UNREADABLE = "That picture could not be read, or it is too big. Try another."
private const val LOAD_FAILED = "Could not read your account."
private const val REDEEM_FAILED = "Could not redeem that code. Try again."
private const val UNLOCKED = "Unrestricted Content unlocked."
private const val OFFLINE = "Could not reach boundless.moe. Check your connection and try again."

/**
 * State holder of the Account page. It mirrors the repository's state and turns each event into one repository call. The profile
 * is loaded once per sign in, and again when the reader asks; a profile that cannot load leaves the reader signed in.
 */
public class AccountViewModel internal constructor(
    private val accounts: AccountRepository,
    private val librarySync: LibrarySync,
    private val networkPreferences: NetworkPreferences? = null,
    private val network: DownloadNetwork? = null,
    private val syncPreferences: AccountSyncPreferences? = null,
) : ScreenViewModel<AccountUiState, AccountEvent>() {
    private val mutableState = MutableStateFlow(AccountUiState())
    override val state: StateFlow<AccountUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var profileAskedFor: String? = null

    init {
        viewModelScope.launch {
            runDetached(onFailure = { post(LOAD_FAILED) }) {
                accounts.restore()
                accounts.state.collect(::show)
            }
        }
        networkPreferences?.let { prefs ->
            viewModelScope.launch {
                prefs.settings.collect { settings -> mutableState.update { it.copy(syncWifiOnly = settings.syncWifiOnly) } }
            }
        }
        syncPreferences?.let { prefs ->
            viewModelScope.launch {
                prefs.settings.collect { settings -> mutableState.update { it.copy(autoSync = settings.auto) } }
            }
        }
    }

    override fun onEvent(event: AccountEvent) {
        when (event) {
            is AccountEvent.SignIn -> {
                signIn(event)
            }

            AccountEvent.SignOut -> {
                signOut()
            }

            is AccountEvent.SignUp -> {
                signUp(event.input)
            }

            is AccountEvent.DeleteAccount -> {
                deleteAccount(event.password)
            }

            is AccountEvent.SaveProfile -> {
                saveProfile(event.changes)
            }

            is AccountEvent.SetProfileImage -> {
                changeImage(event.kind) { accounts.setProfileImage(event.kind, event.bytes, event.mime) }
            }

            is AccountEvent.RemoveProfileImage -> {
                changeImage(event.kind) { accounts.removeProfileImage(event.kind) }
            }

            AccountEvent.ProfileImageUnreadable -> {
                post(IMAGE_UNREADABLE)
            }

            AccountEvent.RefreshProfile -> {
                loadProfile()
            }

            is AccountEvent.Sync -> {
                sync(event.action)
            }

            is AccountEvent.SetAutoSync -> {
                viewModelScope.launch { syncPreferences?.update { it.copy(auto = event.on) } }
            }

            is AccountEvent.SetSyncWifiOnly -> {
                viewModelScope.launch { networkPreferences?.update { it.copy(syncWifiOnly = event.on) } }
            }

            is AccountEvent.RedeemCode -> {
                redeem(event.code)
            }

            AccountEvent.LinkDiscord -> {
                requestDiscordCode()
            }

            AccountEvent.UnlinkDiscord -> {
                unlinkDiscord()
            }

            AccountEvent.ClearError -> {
                mutableState.update {
                    it.copy(signInError = null, redeemError = null, signUpErrors = RegisterFieldErrors(), deleteError = null)
                }
            }

            is AccountEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun show(account: AccountState) {
        when (account) {
            AccountState.Loading -> {
                // The stored session is still being read: the page keeps its spinner.
            }

            AccountState.SignedOut -> {
                profileAskedFor = null
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        account = null,
                        isLoadingProfile = false,
                        redeemError = null,
                        discordCode = null,
                        lastSync = null,
                    )
                }
            }

            is AccountState.SignedIn -> {
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        account = SignedInAccount(account.session.email, account.profile),
                        // Once the profile shows Discord linked, the code has done its work.
                        discordCode = if (account.profile?.discordLinked == true) null else it.discordCode,
                    )
                }
                if (account.profile == null && profileAskedFor != account.session.userId) {
                    profileAskedFor = account.session.userId
                    loadProfile()
                }
            }
        }
    }

    private fun signIn(event: AccountEvent.SignIn) {
        if (mutableState.value.isSubmitting) return
        mutableState.update { it.copy(isSubmitting = true, signInError = null) }
        viewModelScope.launch {
            runDetached(onFailure = { finishSignIn(SIGN_IN_FAILED) }) {
                val result = accounts.signIn(event.identifier, event.password, event.captchaToken)
                finishSignIn((result as? Outcome.Failure)?.let { words(it.error) })
            }
        }
    }

    private fun finishSignIn(error: String?) {
        mutableState.update { it.copy(isSubmitting = false, signInError = error) }
    }

    private fun sync(action: SyncAction) {
        if (mutableState.value.syncing != null) return
        mutableState.update { it.copy(syncing = action) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(syncing = null) } }) {
                val refusal = syncRefusal(networkPreferences, network)
                if (refusal != null) {
                    mutableState.update { it.copy(syncing = null) }
                    post(refusal)
                    return@runDetached
                }
                val result = librarySync.run(action)
                mutableState.update { it.copy(syncing = null, lastSync = (result as? Outcome.Success)?.value ?: it.lastSync) }
                when (result) {
                    is Outcome.Success -> post(summary(result.value), isError = false)
                    is Outcome.Failure -> post(words(result.error))
                }
            }
        }
    }

    private fun redeem(code: String) {
        if (mutableState.value.isRedeeming) return
        mutableState.update { it.copy(isRedeeming = true, redeemError = null) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isRedeeming = false, redeemError = REDEEM_FAILED) } }) {
                val result = accounts.redeemUnrestrictedCode(code)
                mutableState.update {
                    it.copy(
                        isRedeeming = false,
                        redeemError =
                            (result as? Outcome.Failure)?.let { failed ->
                                words(failed.error)
                            },
                    )
                }
                if (result is Outcome.Success) post(UNLOCKED, isError = false)
            }
        }
    }

    private fun requestDiscordCode() {
        if (mutableState.value.isRequestingDiscordCode) return
        mutableState.update { it.copy(isRequestingDiscordCode = true) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isRequestingDiscordCode = false) } }) {
                val result = accounts.requestDiscordLinkCode()
                mutableState.update {
                    it.copy(
                        isRequestingDiscordCode = false,
                        discordCode =
                            (result as? Outcome.Success)?.value ?: it.discordCode,
                    )
                }
                if (result is Outcome.Failure) post(words(result.error))
            }
        }
    }

    private fun unlinkDiscord() {
        if (mutableState.value.isUnlinkingDiscord) return
        mutableState.update { it.copy(isUnlinkingDiscord = true) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isUnlinkingDiscord = false) } }) {
                val result = accounts.unlinkDiscord()
                mutableState.update {
                    it.copy(
                        isUnlinkingDiscord = false,
                        discordCode = if (result is Outcome.Success) null else it.discordCode,
                    )
                }
                if (result is Outcome.Failure) post(words(result.error))
            }
        }
    }

    private fun signUp(input: RegisterInput) {
        if (mutableState.value.isMaking) return
        mutableState.update { it.copy(isMaking = true, signInError = null, signUpErrors = RegisterFieldErrors(), pendingEmail = null) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isMaking = false, signInError = SIGN_UP_FAILED) } }) {
                val result = accounts.register(input)
                mutableState.update {
                    when (result) {
                        is Outcome.Failure -> {
                            it.copy(isMaking = false, signInError = words(result.error))
                        }

                        is Outcome.Success -> {
                            when (val made = result.value) {
                                RegisterResult.SignedIn -> {
                                    it.copy(isMaking = false)
                                }

                                is RegisterResult.PendingEmail -> {
                                    it.copy(isMaking = false, pendingEmail = made.email)
                                }

                                is RegisterResult.Invalid -> {
                                    // The one message that is about no field is the form's own, shown where a sign in error shows.
                                    it.copy(isMaking = false, signUpErrors = made.errors, signInError = made.errors.form)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun deleteAccount(password: String) {
        if (mutableState.value.isDeleting) return
        mutableState.update { it.copy(isDeleting = true, deleteError = null) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isDeleting = false, deleteError = DELETE_FAILED) } }) {
                val result = accounts.deleteAccount(password)
                mutableState.update {
                    it.copy(isDeleting = false, deleteError = (result as? Outcome.Failure)?.let { failed -> words(failed.error) })
                }
                if (result is Outcome.Success) post(DELETED, isError = false)
            }
        }
    }

    private fun saveProfile(changes: ProfileChanges) {
        if (mutableState.value.isSavingProfile) return
        mutableState.update { it.copy(isSavingProfile = true) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isSavingProfile = false) } }) {
                val result = accounts.updateProfile(changes)
                mutableState.update { it.copy(isSavingProfile = false) }
                post(if (result is Outcome.Failure) words(result.error) else PROFILE_SAVED, isError = result is Outcome.Failure)
            }
        }
    }

    private fun changeImage(
        kind: ProfileImageKind,
        send: suspend () -> Outcome<Unit>,
    ) {
        if (mutableState.value.savingImage != null) return
        mutableState.update { it.copy(savingImage = kind) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(savingImage = null) } }) {
                val result = send()
                mutableState.update { it.copy(savingImage = null) }
                post(if (result is Outcome.Failure) words(result.error) else PROFILE_SAVED, isError = result is Outcome.Failure)
            }
        }
    }

    private fun signOut() {
        viewModelScope.launch {
            runDetached(onFailure = { post(LOAD_FAILED) }) { accounts.signOut() }
        }
    }

    private fun loadProfile() {
        if (mutableState.value.isLoadingProfile) return
        mutableState.update { it.copy(isLoadingProfile = true) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isLoadingProfile = false) } }) {
                val result = accounts.refreshProfile()
                mutableState.update { it.copy(isLoadingProfile = false) }
                if (result is Outcome.Failure) post("Could not load your profile. ${words(result.error)}")
            }
        }
    }

    private fun post(
        text: String,
        isError: Boolean = true,
    ) {
        val message = UserMessage(id = ids.next(), text = text, isError = isError)
        mutableState.update { it.copy(message = message) }
    }
}

// What a sync did, in titles, as one short line for the notice.
private fun summary(report: SyncReport): String =
    when (report.action) {
        SyncAction.PushMerge, SyncAction.PushReplace -> {
            val removed = if (report.removed > 0) " and removed ${titles(report.removed)} from the cloud" else ""
            val shelves = if (report.shelves > 0) " and ${shelves(report.shelves)}" else ""
            val history = if (report.history > 0) " and ${entries(report.history)} of reading" else ""
            "Pushed ${titles(report.pushed)}$shelves$history$removed."
        }

        SyncAction.PullMerge, SyncAction.PullReplace -> {
            val removed = if (report.removed > 0) " and removed ${titles(report.removed)} from this device" else ""
            if (report.added == 0 && report.updated == 0 && report.removed == 0 && report.shelves == 0 && report.history == 0) {
                "Already up to date."
            } else {
                val updated = if (report.updated > 0) " and updated ${titles(report.updated)}" else ""
                val shelves = if (report.shelves > 0) " and ${shelves(report.shelves)}" else ""
                val history = if (report.history > 0) " and ${entries(report.history)} of reading" else ""
                "Added ${titles(report.added)}$shelves$history$updated$removed."
            }
        }
    }

private fun entries(count: Int): String = if (count == 1) "1 entry" else "$count entries"

private fun shelves(count: Int): String = if (count == 1) "1 shelf" else "$count shelves"

private fun titles(count: Int): String = if (count == 1) "1 title" else "$count titles"

// The server's own words where it gave some; a missing connection gets one plain sentence instead of a socket error.
private fun words(error: AppError): String = if (error is AppError.Network) OFFLINE else error.message
