package moe.boundless.feature.settings.account

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestDispatcher
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.account.AccountProfile
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountSession
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.DiscordLinkCode
import moe.boundless.data.account.ProfileChanges
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.RegisterResult
import moe.boundless.data.account.sync.LibrarySync
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.data.account.sync.SyncReport
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.feature.settings.runSettingsScreenTest

internal val ANN_SESSION = AccountSession("a", "r", 2_000_000, "u1", "ann@example.com", isAnonymous = false)

internal val ANN_PROFILE =
    AccountProfile(
        id = "u1",
        email = "ann@example.com",
        username = "ann",
        displayName = "Ann",
        bio = "",
        role = null,
        tags = emptyList(),
        verified = false,
        accent = "",
        avatarUrl = "",
        bannerUrl = null,
        patreonLabel = null,
        advancedContentUnlocked = false,
        discordLinked = false,
        rank = null,
    )

/** A [LibrarySync] a test steers: what it answers and what it was asked. */
internal class FakeSync : LibrarySync {
    var answer: Outcome<SyncReport>? = null
    var gate: CompletableDeferred<Unit>? = null
    val runs = mutableListOf<SyncAction>()

    override suspend fun run(action: SyncAction): Outcome<SyncReport> {
        runs += action
        gate?.await()
        return answer ?: Outcome.Success(SyncReport(action, pushed = 3, added = 2))
    }
}

/** An [AccountRepository] a test steers: what restore finds, what each call answers, and how many times each was made. */
internal class FakeAccounts(
    private val stored: AccountState = AccountState.SignedOut,
) : AccountRepository {
    private val current = MutableStateFlow<AccountState>(AccountState.Loading)
    override val state: StateFlow<AccountState> = current

    override val signedIn: StateFlow<Boolean> get() = MutableStateFlow(current.value is AccountState.SignedIn)

    var signInAnswer: Outcome<Unit> = Outcome.Success(Unit)
    var redeemAnswer: Outcome<Unit> = Outcome.Success(Unit)
    var linkAnswer: Outcome<DiscordLinkCode> = Outcome.Success(DiscordLinkCode("ABC123", "2026-10-20T10:00:00Z"))
    var unlinkAnswer: Outcome<Unit> = Outcome.Success(Unit)
    val redeemed = mutableListOf<String>()
    var linkRequests = 0
        private set
    var unlinks = 0
        private set
    var profileAnswer: Outcome<AccountProfile> = Outcome.Success(ANN_PROFILE)

    /** When set, a sign in waits for it, so a test can act while one is on its way. */
    var signInGate: CompletableDeferred<Unit>? = null
    val signIns = mutableListOf<List<String>>()
    var profileLoads = 0
        private set
    var signOuts = 0
        private set

    override suspend fun restore() {
        if (current.value == AccountState.Loading) current.value = stored
    }

    override suspend fun signIn(
        identifier: String,
        password: String,
        captchaToken: String,
    ): Outcome<Unit> {
        signIns += listOf(identifier, password, captchaToken)
        signInGate?.await()
        if (signInAnswer is Outcome.Success) current.value = AccountState.SignedIn(ANN_SESSION, null)
        return signInAnswer
    }

    override suspend fun signOut() {
        signOuts++
        current.value = AccountState.SignedOut
    }

    override suspend fun accessToken(): String? = (current.value as? AccountState.SignedIn)?.session?.accessToken

    override suspend fun redeemUnrestrictedCode(code: String): Outcome<Unit> {
        redeemed += code
        return redeemAnswer
    }

    var registerAnswer: Outcome<RegisterResult> = Outcome.Success(RegisterResult.SignedIn)
    var deleteAnswer: Outcome<Unit> = Outcome.Success(Unit)
    var profileSaveAnswer: Outcome<Unit> = Outcome.Success(Unit)
    val registered = mutableListOf<RegisterInput>()
    val deletedWith = mutableListOf<String>()
    val savedProfiles = mutableListOf<ProfileChanges>()

    override suspend fun register(input: RegisterInput): Outcome<RegisterResult> {
        registered += input
        if (registerAnswer == Outcome.Success(RegisterResult.SignedIn)) current.value = AccountState.SignedIn(ANN_SESSION, null)
        return registerAnswer
    }

    override suspend fun deleteAccount(password: String): Outcome<Unit> {
        deletedWith += password
        if (deleteAnswer is Outcome.Success) current.value = AccountState.SignedOut
        return deleteAnswer
    }

    override suspend fun updateProfile(changes: ProfileChanges): Outcome<Unit> {
        savedProfiles += changes
        return profileSaveAnswer
    }

    val imagesSet = mutableListOf<Pair<ProfileImageKind, Int>>()
    val imagesRemoved = mutableListOf<ProfileImageKind>()
    var imageAnswer: Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun setProfileImage(
        kind: ProfileImageKind,
        bytes: ByteArray,
        mime: String,
    ): Outcome<Unit> {
        imagesSet += kind to bytes.size
        return imageAnswer
    }

    override suspend fun removeProfileImage(kind: ProfileImageKind): Outcome<Unit> {
        imagesRemoved += kind
        return imageAnswer
    }

    override suspend fun requestDiscordLinkCode(): Outcome<DiscordLinkCode> {
        linkRequests++
        return linkAnswer
    }

    override suspend fun unlinkDiscord(): Outcome<Unit> {
        unlinks++
        return unlinkAnswer
    }

    override suspend fun refreshProfile(): Outcome<AccountProfile> {
        profileLoads++
        val answer = profileAnswer
        if (answer is Outcome.Success) current.value = AccountState.SignedIn(ANN_SESSION, answer.value)
        return answer
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class AccountFixture(
    private val dispatcher: TestDispatcher,
    val accounts: FakeAccounts,
    val sync: FakeSync,
    private val networkPreferences: NetworkPreferences? = null,
    private val network: DownloadNetwork? = null,
) {
    private val store = ViewModelStore()

    val viewModel: AccountViewModel by lazy {
        val factory =
            viewModelFactory { addInitializer(AccountViewModel::class) { AccountViewModel(accounts, sync, networkPreferences, network) } }
        ViewModelProvider.create(store, factory)[AccountViewModel::class]
    }

    val state: AccountUiState get() = viewModel.state.value

    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    fun send(event: AccountEvent) {
        viewModel.onEvent(event)
        settle()
    }

    fun leave() = store.clear()
}

/** Runs [block] on the Account page over [accounts], opened and settled unless [open] is false. */
internal fun runAccountTest(
    accounts: FakeAccounts = FakeAccounts(),
    sync: FakeSync = FakeSync(),
    open: Boolean = true,
    networkPreferences: NetworkPreferences? = null,
    network: DownloadNetwork? = null,
    block: suspend AccountFixture.() -> Unit,
) = runSettingsScreenTest { dispatcher ->
    val fixture = AccountFixture(dispatcher, accounts, sync, networkPreferences, network)
    try {
        if (open) {
            fixture.viewModel
            fixture.settle()
        }
        fixture.block()
    } finally {
        fixture.leave()
    }
}

internal fun failure(error: AppError): Outcome.Failure = Outcome.Failure(error)
