package moe.boundless.feature.settings.account

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.ProfileChanges
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterFieldErrors
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.RegisterResult
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.data.account.sync.SyncReport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountViewModelTest {
    @Test
    fun `the page is not loaded until the stored session has been read`() =
        runAccountTest(open = false) {
            assertFalse(state.isLoaded)

            viewModel
            settle()

            assertTrue(state.isLoaded)
            assertNull(state.account)
        }

    @Test
    fun `a stored session shows the signed in reader and loads the profile once`() =
        runAccountTest(FakeAccounts(stored = AccountState.SignedIn(ANN_SESSION, null))) {
            assertEquals("ann@example.com", state.account?.email)
            assertEquals(ANN_PROFILE, state.account?.profile)
            assertEquals(1, accounts.profileLoads)
            assertFalse(state.isLoadingProfile)
        }

    @Test
    fun `a sign in sends the form and the captcha token as typed and shows the reader`() =
        runAccountTest {
            send(AccountEvent.SignIn("ann", "pw", "captcha"))

            assertEquals(listOf(listOf("ann", "pw", "captcha")), accounts.signIns)
            assertEquals("ann@example.com", state.account?.email)
            assertNull(state.signInError)
            assertFalse(state.isSubmitting)
            assertEquals(1, accounts.profileLoads)
        }

    @Test
    fun `a refusal shows the server's words until the reader edits the form`() =
        runAccountTest {
            accounts.signInAnswer = failure(AppError.Http(400, "Invalid login credentials"))

            send(AccountEvent.SignIn("ann", "wrong", "captcha"))

            assertEquals("Invalid login credentials", state.signInError)
            assertNull(state.account)
            assertFalse(state.isSubmitting)

            send(AccountEvent.ClearError)

            assertNull(state.signInError)
        }

    @Test
    fun `no connection is said in one plain sentence`() =
        runAccountTest {
            accounts.signInAnswer = failure(AppError.Network("java.net.UnknownHostException: x"))

            send(AccountEvent.SignIn("ann", "pw", "c"))

            assertEquals("Could not reach boundless.moe. Check your connection and try again.", state.signInError)
        }

    @Test
    fun `a second tap while a sign in is on its way is ignored`() =
        runAccountTest {
            val gate = CompletableDeferred<Unit>()
            accounts.signInGate = gate

            send(AccountEvent.SignIn("ann", "pw", "c1"))
            assertTrue(state.isSubmitting)
            send(AccountEvent.SignIn("ann", "pw", "c2"))
            gate.complete(Unit)
            settle()

            assertEquals(1, accounts.signIns.size)
            assertFalse(state.isSubmitting)
        }

    @Test
    fun `signing out returns to the form`() =
        runAccountTest(FakeAccounts(stored = AccountState.SignedIn(ANN_SESSION, ANN_PROFILE))) {
            send(AccountEvent.SignOut)

            assertEquals(1, accounts.signOuts)
            assertNull(state.account)
        }

    @Test
    fun `a profile that cannot load leaves the reader signed in and says so once`() =
        runAccountTest(FakeAccounts(stored = AccountState.SignedIn(ANN_SESSION, null))) {
            // The first load happened on open and succeeded; ask again with the server down.
            accounts.profileAnswer = failure(AppError.Http(503, "down"))

            send(AccountEvent.RefreshProfile)

            assertEquals("ann@example.com", state.account?.email)
            val message = assertNotNull(state.message)
            assertTrue(message.isError && message.text.contains("down"))

            send(AccountEvent.MessageShown(message.id))

            assertNull(state.message)
        }

    @Test
    fun `a shown message that is not the current one changes nothing`() =
        runAccountTest(FakeAccounts(stored = AccountState.SignedIn(ANN_SESSION, null))) {
            accounts.profileAnswer = failure(AppError.Parse("bad"))
            send(AccountEvent.RefreshProfile)

            send(AccountEvent.MessageShown(-1))

            assertNotNull(state.message)
        }

    @Test
    fun `asking for the profile again loads it again`() =
        runAccountTest(FakeAccounts(stored = AccountState.SignedIn(ANN_SESSION, null))) {
            send(AccountEvent.RefreshProfile)

            assertEquals(2, accounts.profileLoads)
        }

    @Test
    fun `a sign out then a sign in loads the profile for the new session`() =
        runAccountTest(FakeAccounts(stored = AccountState.SignedIn(ANN_SESSION, null))) {
            send(AccountEvent.SignOut)
            send(AccountEvent.SignIn("ann", "pw", "c"))

            assertEquals(2, accounts.profileLoads)
            assertEquals(Outcome.Success(Unit), accounts.signInAnswer)
        }
}

class AccountCodesTest {
    private val signedIn = AccountState.SignedIn(ANN_SESSION, null)

    @Test
    fun `a redemption code goes out as typed and says when it unlocked`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.RedeemCode("CODE-1"))

            assertEquals(listOf("CODE-1"), accounts.redeemed)
            assertFalse(state.isRedeeming)
            assertNull(state.redeemError)
            val message = assertNotNull(state.message)
            assertFalse(message.isError)
            assertEquals("Unrestricted Content unlocked.", message.text)
        }

    @Test
    fun `a refused code shows the server's words until the reader types again`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            accounts.redeemAnswer = failure(AppError.Http(400, "That code was already used."))

            send(AccountEvent.RedeemCode("CODE-1"))

            assertEquals("That code was already used.", state.redeemError)
            assertNull(state.message)

            send(AccountEvent.ClearError)

            assertNull(state.redeemError)
        }

    @Test
    fun `each finished redemption is its own and none is sent twice`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.RedeemCode("CODE-1"))
            send(AccountEvent.RedeemCode("CODE-2"))

            assertEquals(listOf("CODE-1", "CODE-2"), accounts.redeemed)
            assertFalse(state.isRedeeming)
        }

    @Test
    fun `a link code is shown and kept until the profile shows Discord linked`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.LinkDiscord)

            assertEquals("ABC123", state.discordCode?.code)
            assertEquals(1, accounts.linkRequests)
            assertFalse(state.isRequestingDiscordCode)
        }

    @Test
    fun `a link code that cannot be had says so and shows none`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            accounts.linkAnswer = failure(AppError.Http(429, "Slow down."))

            send(AccountEvent.LinkDiscord)

            assertNull(state.discordCode)
            assertEquals("Slow down.", assertNotNull(state.message).text)
        }

    @Test
    fun `unlinking asks once and drops the code`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.LinkDiscord)
            send(AccountEvent.UnlinkDiscord)

            assertEquals(1, accounts.unlinks)
            assertNull(state.discordCode)
            assertFalse(state.isUnlinkingDiscord)
        }

    @Test
    fun `signing out forgets the codes`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.LinkDiscord)

            send(AccountEvent.SignOut)

            assertNull(state.discordCode)
            assertNull(state.redeemError)
        }
}

class AccountSyncTest {
    private val signedIn = AccountState.SignedIn(ANN_SESSION, ANN_PROFILE)

    @Test
    fun `a push goes out as asked and the notice says how many titles`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            sync.answer = Outcome.Success(SyncReport(SyncAction.PushMerge, pushed = 12))

            send(AccountEvent.Sync(SyncAction.PushMerge))

            assertEquals(listOf(SyncAction.PushMerge), sync.runs)
            assertEquals("Pushed 12 titles.", assertNotNull(state.message).text)
            assertEquals(SyncReport(SyncAction.PushMerge, pushed = 12), state.lastSync)
            assertNull(state.syncing)
        }

    @Test
    fun `a replace says what it removed`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            sync.answer = Outcome.Success(SyncReport(SyncAction.PushReplace, pushed = 1, removed = 2))
            send(AccountEvent.Sync(SyncAction.PushReplace))
            assertEquals("Pushed 1 title and removed 2 titles from the cloud.", assertNotNull(state.message).text)
        }

    @Test
    fun `a pull with nothing new says it is up to date`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            sync.answer = Outcome.Success(SyncReport(SyncAction.PullMerge))
            send(AccountEvent.Sync(SyncAction.PullMerge))
            assertEquals("Already up to date.", assertNotNull(state.message).text)
        }

    @Test
    fun `a failed sync shows the server's words as an error and keeps the last result`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.Sync(SyncAction.PullMerge))
            sync.answer = failure(AppError.Http(403, "row level security"))

            send(AccountEvent.Sync(SyncAction.PushMerge))

            val message = assertNotNull(state.message)
            assertTrue(message.isError)
            assertEquals("row level security", message.text)
            assertEquals(SyncAction.PullMerge, state.lastSync?.action)
        }

    @Test
    fun `no second sync starts while one is running`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            val gate = CompletableDeferred<Unit>()
            sync.gate = gate

            send(AccountEvent.Sync(SyncAction.PushMerge))
            assertEquals(SyncAction.PushMerge, state.syncing)
            send(AccountEvent.Sync(SyncAction.PullMerge))
            gate.complete(Unit)
            settle()

            assertEquals(listOf(SyncAction.PushMerge), sync.runs)
            assertNull(state.syncing)
        }

    @Test
    fun `signing out forgets the last sync`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.Sync(SyncAction.PushMerge))
            send(AccountEvent.SignOut)
            assertNull(state.lastSync)
        }
}

class AccountMakingTest {
    private val signedIn = AccountState.SignedIn(ANN_SESSION, null)
    private val form = RegisterInput("ann@example.com", "ann", "pw-secret", "pw-secret", "captcha")

    @Test
    fun `a sign up sends the form and the check and shows the new reader`() =
        runAccountTest {
            send(AccountEvent.SignUp(form))

            assertEquals(listOf(form), accounts.registered)
            assertEquals("ann@example.com", state.account?.email)
            assertFalse(state.isMaking)
            assertNull(state.pendingEmail)
        }

    @Test
    fun `a sign up that needs the email confirmed names the address and signs nobody in`() =
        runAccountTest {
            accounts.registerAnswer = Outcome.Success(RegisterResult.PendingEmail("ann@example.com"))

            send(AccountEvent.SignUp(form))

            assertEquals("ann@example.com", state.pendingEmail)
            assertNull(state.account)
            assertFalse(state.isMaking)
        }

    @Test
    fun `a form that did not pass keeps each message with its field until the reader edits`() =
        runAccountTest {
            accounts.registerAnswer =
                Outcome.Success(RegisterResult.Invalid(RegisterFieldErrors(username = "That username is taken.", form = "Check failed.")))

            send(AccountEvent.SignUp(form))

            assertEquals("That username is taken.", state.signUpErrors.username)
            assertEquals("Check failed.", state.signInError)
            assertNull(state.account)

            send(AccountEvent.ClearError)

            assertTrue(state.signUpErrors.isEmpty)
            assertNull(state.signInError)
        }

    @Test
    fun `a refused sign up shows the server's words`() =
        runAccountTest {
            accounts.registerAnswer = failure(AppError.Http(403, "Sign ups are closed."))

            send(AccountEvent.SignUp(form))

            assertEquals("Sign ups are closed.", state.signInError)
            assertFalse(state.isMaking)
        }

    @Test
    fun `deleting the account sends the password signs out and says so`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.DeleteAccount("pw-secret"))

            assertEquals(listOf("pw-secret"), accounts.deletedWith)
            assertNull(state.account)
            assertFalse(state.isDeleting)
            assertEquals("Your account has been deleted.", assertNotNull(state.message).text)
        }

    @Test
    fun `a wrong password leaves the reader signed in with the server's words`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            accounts.deleteAnswer = failure(AppError.Http(400, "That password is not right."))

            send(AccountEvent.DeleteAccount("nope"))

            assertEquals("That password is not right.", state.deleteError)
            assertNotNull(state.account)
            assertFalse(state.isDeleting)

            send(AccountEvent.ClearError)

            assertNull(state.deleteError)
        }

    @Test
    fun `saving the profile sends the changes and says it saved`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.SaveProfile(ProfileChanges(displayName = "Ann B")))

            assertEquals(listOf(ProfileChanges(displayName = "Ann B")), accounts.savedProfiles)
            assertFalse(state.isSavingProfile)
            assertEquals("Profile saved.", assertNotNull(state.message).text)
        }

    @Test
    fun `a new profile picture is sent and says it saved`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            send(AccountEvent.SetProfileImage(ProfileImageKind.Avatar, ByteArray(3), "image/jpeg"))

            assertEquals(listOf(ProfileImageKind.Avatar to 3), accounts.imagesSet)
            assertNull(state.savingImage)
            assertEquals("Profile saved.", assertNotNull(state.message).text)
        }

    @Test
    fun `taking the background down sends the removal and a refusal is shown`() =
        runAccountTest(FakeAccounts(stored = signedIn)) {
            accounts.imageAnswer = Outcome.Failure(AppError.Http(403, "Animated profile pictures are not available on this account."))

            send(AccountEvent.RemoveProfileImage(ProfileImageKind.Banner))

            assertEquals(listOf(ProfileImageKind.Banner), accounts.imagesRemoved)
            assertNull(state.savingImage)
            assertEquals("Animated profile pictures are not available on this account.", assertNotNull(state.message).text)
        }
}
