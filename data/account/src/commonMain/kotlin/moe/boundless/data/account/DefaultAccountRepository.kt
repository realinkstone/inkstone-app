package moe.boundless.data.account

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.time.Clock

private const val REFUSED_FROM = 400
private const val REFUSED_BELOW = 500

/**
 * One mutex guards every change to the session, so two callers never refresh at once and a sign out cannot race a refresh. A
 * refused refresh token ends the session; a refresh that never got an answer (offline, a server error) keeps it, so a reader
 * with no signal stays signed in.
 */
internal class DefaultAccountRepository(
    private val auth: GoTrueClient,
    private val api: AccountApi,
    private val store: SessionStore,
    private val clock: Clock,
    private val advancedContent: AdvancedContentSink = AdvancedContentSink { },
) : AccountRepository {
    private val mutex = Mutex()
    private val current = MutableStateFlow<AccountState>(AccountState.Loading)
    private val signedInNow = MutableStateFlow(false)

    override val state: StateFlow<AccountState> = current.asStateFlow()

    override val signedIn: StateFlow<Boolean> = signedInNow.asStateFlow()

    override suspend fun restore() {
        mutex.withLock {
            if (current.value != AccountState.Loading) return
            val stored = store.read()
            if (stored != null && stored.isSignedIn) {
                setState(AccountState.SignedIn(stored, null))
            } else {
                // Nobody is signed in, so nothing is unlocked, whatever an earlier session left in the preferences.
                setState(AccountState.SignedOut)
                advancedContent.set(false)
            }
        }
    }

    override suspend fun signIn(
        identifier: String,
        password: String,
        captchaToken: String,
    ): Outcome<Unit> =
        mutex.withLock {
            val typed = identifier.trim().lowercase()
            if (typed.isEmpty() || password.isEmpty()) {
                return@withLock Outcome.Failure(AppError.InvalidInput("Enter your email or username and your password."))
            }
            val email =
                if ('@' in typed) {
                    typed
                } else {
                    when (val resolved = api.resolveIdentifier(typed)) {
                        is Outcome.Failure -> return@withLock resolved
                        is Outcome.Success -> resolved.value
                    }
                }
            when (val granted = auth.passwordGrant(email, password, captchaToken)) {
                is Outcome.Failure -> granted
                is Outcome.Success -> keep(granted.value)
            }
        }

    override suspend fun signOut() {
        val ending =
            mutex.withLock {
                val session = (current.value as? AccountState.SignedIn)?.session
                end()
                session
            }
        // Best effort, after the local session is gone: the server learning of it is not worth keeping the reader signed in for.
        if (ending != null) auth.logout(ending.accessToken)
    }

    override suspend fun accessToken(): String? =
        mutex.withLock {
            val signedIn = current.value as? AccountState.SignedIn ?: return@withLock null
            val session = signedIn.session
            val now = clock.now().epochSeconds
            if (session.expiresAtEpochSeconds - now > REFRESH_MARGIN_SECONDS) return@withLock session.accessToken
            when (val renewed = auth.refresh(session.refreshToken, session.email)) {
                is Outcome.Success -> {
                    val next = renewed.value
                    store.write(next)
                    setState(signedIn.copy(session = next))
                    next.accessToken
                }

                is Outcome.Failure -> {
                    val error = renewed.error
                    if (error is AppError.Http && error.status in REFUSED_FROM until REFUSED_BELOW) {
                        end()
                        null
                    } else {
                        session.accessToken.takeIf { session.expiresAtEpochSeconds > now }
                    }
                }
            }
        }

    override suspend fun refreshProfile(): Outcome<AccountProfile> {
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to see your profile."))
        val loaded = api.me(token)
        if (loaded is Outcome.Success) {
            // What the server says the account is entitled to is what this device unlocks, nothing else.
            advancedContent.set(loaded.value.advancedContentUnlocked)
            mutex.withLock {
                val signedIn = current.value as? AccountState.SignedIn
                if (signedIn != null && signedIn.session.userId == loaded.value.id) setState(signedIn.copy(profile = loaded.value))
            }
        }
        return loaded
    }

    override suspend fun redeemUnrestrictedCode(code: String): Outcome<Unit> {
        val typed = code.trim()
        if (typed.isEmpty()) return Outcome.Failure(AppError.InvalidInput("Enter the redemption code."))
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to redeem a code."))
        val redeemed = api.redeemUnrestrictedCode(token, typed)
        if (redeemed is Outcome.Success) {
            // The server accepted the code, so the account is unlocked even if the profile cannot be read just now.
            advancedContent.set(true)
            refreshProfile()
        }
        return redeemed
    }

    override suspend fun register(input: RegisterInput): Outcome<RegisterResult> {
        val email = input.email.trim()
        if (email.isEmpty() || input.username.isBlank() || input.password.isEmpty()) {
            return Outcome.Failure(AppError.InvalidInput("Enter an email, a username and a password."))
        }
        return when (val answer = api.register(input.copy(email = email, username = input.username.trim()))) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                when (val made = answer.value) {
                    is RegisterAnswer.Invalid -> {
                        Outcome.Success(RegisterResult.Invalid(made.errors))
                    }

                    is RegisterAnswer.Pending -> {
                        Outcome.Success(RegisterResult.PendingEmail(made.email))
                    }

                    is RegisterAnswer.Session -> {
                        // The pair was just minted together, but trading it for a session also reads the user, which a session needs.
                        mutex.withLock {
                            when (val granted = auth.refresh(made.refreshToken, email)) {
                                is Outcome.Failure -> {
                                    Outcome.Failure(
                                        AppError.InvalidInput("The account was created, but signing in failed. Try signing in."),
                                    )
                                }

                                is Outcome.Success -> {
                                    keep(granted.value).let { kept ->
                                        if (kept is Outcome.Failure) kept else Outcome.Success(RegisterResult.SignedIn)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override suspend fun deleteAccount(password: String): Outcome<Unit> {
        if (password.isEmpty()) return Outcome.Failure(AppError.InvalidInput("Enter your password to confirm."))
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to delete your account."))
        val deleted = api.deleteAccount(token, password)
        // The account is gone on the server, so its session is worth nothing: end it here without asking the server to.
        if (deleted is Outcome.Success) mutex.withLock { end() }
        return deleted
    }

    override suspend fun updateProfile(changes: ProfileChanges): Outcome<Unit> {
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to edit your profile."))
        val saved = api.updateProfile(token, changes)
        if (saved is Outcome.Success) refreshProfile()
        return saved
    }

    override suspend fun setProfileImage(
        kind: ProfileImageKind,
        bytes: ByteArray,
        mime: String,
    ): Outcome<Unit> {
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to edit your profile."))
        val saved = api.uploadImage(token, kind, bytes, mime)
        if (saved is Outcome.Success) refreshProfile()
        return saved
    }

    override suspend fun removeProfileImage(kind: ProfileImageKind): Outcome<Unit> {
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to edit your profile."))
        val removed = api.removeImage(token, kind)
        if (removed is Outcome.Success) refreshProfile()
        return removed
    }

    override suspend fun requestDiscordLinkCode(): Outcome<DiscordLinkCode> {
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to link Discord."))
        return api.discordLinkCode(token)
    }

    override suspend fun unlinkDiscord(): Outcome<Unit> {
        val token = accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Sign in to unlink Discord."))
        val unlinked = api.discordUnlink(token)
        if (unlinked is Outcome.Success) refreshProfile()
        return unlinked
    }

    // A session is kept only when it is a real account and the secret store took it: a session that would not survive a restart is
    // not worth a half signed in app.
    private suspend fun keep(session: AccountSession): Outcome<Unit> {
        if (!session.isSignedIn) {
            auth.logout(session.accessToken)
            return Outcome.Failure(AppError.InvalidInput("This account has no email address, so it cannot sign in here."))
        }
        return when (val saved = store.write(session)) {
            is Outcome.Failure -> {
                auth.logout(session.accessToken)
                Outcome.Failure(AppError.Storage("Could not keep you signed in on this device: ${saved.error.message}"))
            }

            is Outcome.Success -> {
                setState(AccountState.SignedIn(session, null))
                Outcome.Success(Unit)
            }
        }
    }

    private suspend fun end() {
        setState(AccountState.SignedOut)
        store.clear()
        advancedContent.set(false)
    }

    private fun setState(next: AccountState) {
        current.value = next
        signedInNow.value = next is AccountState.SignedIn
    }
}
