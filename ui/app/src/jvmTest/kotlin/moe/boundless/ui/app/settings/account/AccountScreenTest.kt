package moe.boundless.ui.app.settings.account

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.data.account.AccountProfile
import moe.boundless.data.account.AccountRole
import moe.boundless.data.account.DiscordLinkCode
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterFieldErrors
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.feature.settings.account.AccountEvent
import moe.boundless.feature.settings.account.AccountUiState
import moe.boundless.feature.settings.account.SignedInAccount
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AccountScreenTest {
    private fun profile(
        role: String = "member",
        discordLinked: Boolean = false,
        unlocked: Boolean = false,
        avatar: String = "",
    ) = AccountProfile(
        id = "u1",
        email = "me@example.com",
        username = "bob",
        displayName = "Bob",
        bio = "hi",
        role = AccountRole(role, role.replaceFirstChar { it.uppercase() }, ""),
        tags = emptyList(),
        verified = false,
        accent = "",
        avatarUrl = avatar,
        bannerUrl = null,
        patreonLabel = null,
        advancedContentUnlocked = unlocked,
        discordLinked = discordLinked,
        rank = null,
    )

    private val out = AccountUiState(isLoaded = true)

    private fun signedIn(p: AccountProfile? = profile()) = AccountUiState(isLoaded = true, account = SignedInAccount("me@example.com", p))

    private class Calls {
        val signIns = mutableListOf<Pair<String, String>>()
        val signUps = mutableListOf<RegisterInput>()
        val picks = mutableListOf<ProfileImageKind>()
        var cleared = 0
        var profiles = 0
        var moderation = 0
    }

    private fun ComposeUiTest.show(
        state: AccountUiState,
        mode: AccountMode,
        sent: Sent<AccountEvent>,
        calls: Calls = Calls(),
        checkFailed: Boolean = false,
    ) = mint {
        AccountScreen(
            state,
            mode,
            sent.send,
            checkFailed,
            { calls.cleared++ },
            { i, p -> calls.signIns += i to p },
            { calls.signUps += it },
            { calls.picks += it },
            { calls.profiles++ },
            { calls.moderation++ },
            { null },
            {},
            animate = false,
        )
    }

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.type(
        tag: String,
        text: String,
    ) {
        onNodeWithTag(tag).performScrollTo().performTextInput(text)
    }

    @Test
    fun `a page still loading shows no form`() =
        runComposeUiTest {
            show(AccountUiState(), AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(AccountTags.IDENTIFIER).assertDoesNotExist()
            onNodeWithTag(AccountTags.PROFILE).assertDoesNotExist()
        }

    @Test
    fun `signed out shows the sign in form and no profile`() =
        runComposeUiTest {
            show(out, AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.IDENTIFIER).assertIsDisplayed()
            onNodeWithTag(AccountTags.PASSWORD).assertIsDisplayed()
            onNodeWithTag(AccountTags.PROFILE).assertDoesNotExist()
        }

    @Test
    fun `sign in waits for both fields and hands them over as typed`() =
        runComposeUiTest {
            val calls = Calls()
            show(out, AccountMode.Profile, Sent(), calls)
            onNodeWithTag(AccountTags.SIGN_IN).performScrollTo()
            tap(AccountTags.SIGN_IN)
            assertEquals(emptyList(), calls.signIns)
            type(AccountTags.IDENTIFIER, "bob@example.com")
            tap(AccountTags.SIGN_IN)
            assertEquals(emptyList(), calls.signIns)
            type(AccountTags.PASSWORD, "hunter2")
            tap(AccountTags.SIGN_IN)
            assertEquals(listOf("bob@example.com" to "hunter2"), calls.signIns)
        }

    @Test
    fun `a sign in under way does not hand over again`() =
        runComposeUiTest {
            val calls = Calls()
            show(out.copy(isSubmitting = true), AccountMode.Profile, Sent(), calls)
            type(AccountTags.IDENTIFIER, "a")
            type(AccountTags.PASSWORD, "b")
            tap(AccountTags.SIGN_IN)
            assertEquals(emptyList(), calls.signIns)
            onNodeWithText("Signing in…", ignoreCase = true).assertExists()
        }

    @Test
    fun `typing clears the human check and a standing error`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            val calls = Calls()
            show(out.copy(signInError = "Wrong password"), AccountMode.Profile, sent, calls)
            onNodeWithText("Wrong password", ignoreCase = true).assertIsDisplayed()
            type(AccountTags.PASSWORD, "x")
            assertEquals(true, calls.cleared > 0)
            assertEquals(true, AccountEvent.ClearError in sent.all)
        }

    @Test
    fun `a failed human check shows its error`() =
        runComposeUiTest {
            show(out, AccountMode.Profile, Sent(), checkFailed = true)
            onNodeWithTag(AccountTags.ERROR).assertIsDisplayed()
        }

    @Test
    fun `create account swaps to the sign up form and back`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(out, AccountMode.Profile, sent)
            tap(AccountTags.CREATE_SWITCH)
            onNodeWithTag("account_sign_up_email").assertIsDisplayed()
            onNodeWithTag(AccountTags.IDENTIFIER).assertDoesNotExist()
            assertEquals(listOf<AccountEvent>(AccountEvent.ClearError), sent.all)
            tap("account_sign_in_switch")
            onNodeWithTag(AccountTags.IDENTIFIER).assertIsDisplayed()
        }

    @Test
    fun `sign up hands over the whole form`() =
        runComposeUiTest {
            val calls = Calls()
            show(out, AccountMode.Profile, Sent(), calls)
            tap(AccountTags.CREATE_SWITCH)
            onNodeWithTag("account_sign_up").performScrollTo().assertExists()
            tap("account_sign_up")
            assertEquals(emptyList(), calls.signUps)
            type("account_sign_up_email", "a@b.co")
            type("account_sign_up_username", "ab")
            type("account_sign_up_password", "pw123456")
            type("account_sign_up_confirm", "pw123456")
            tap("account_sign_up")
            assertEquals(listOf(RegisterInput("a@b.co", "ab", "pw123456", "pw123456", "", false, false)), calls.signUps)
        }

    @Test
    fun `sign up shows the site messages under their fields and the check email note`() =
        runComposeUiTest {
            val state = out.copy(signUpErrors = RegisterFieldErrors(email = "Email taken"), pendingEmail = "a@b.co")
            show(state, AccountMode.Profile, Sent())
            tap(AccountTags.CREATE_SWITCH)
            onNodeWithText("Email taken", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("account_check_email").assertIsDisplayed()
        }

    @Test
    fun `a signed in profile shows who the reader is`() =
        runComposeUiTest {
            show(signedIn(), AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.PROFILE).assertIsDisplayed()
            onAllNodesWithText("Bob", ignoreCase = true)[0].assertIsDisplayed()
            onNodeWithText("@bob", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag(AccountTags.IDENTIFIER).assertDoesNotExist()
        }

    @Test
    fun `a profile that did not load offers a retry`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(null), AccountMode.Profile, sent)
            tap(AccountTags.RETRY_PROFILE)
            assertEquals(listOf<AccountEvent>(AccountEvent.RefreshProfile), sent.all)
        }

    @Test
    fun `a profile still loading shows no retry`() =
        runComposeUiTest {
            show(signedIn(null).copy(isLoadingProfile = true), AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.RETRY_PROFILE).assertDoesNotExist()
        }

    @Test
    fun `the moderation row shows only for the creator`() =
        runComposeUiTest {
            show(signedIn(), AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.MODERATION).assertDoesNotExist()
        }

    @Test
    fun `the creator opens moderation`() =
        runComposeUiTest {
            val calls = Calls()
            show(signedIn(profile("creator")), AccountMode.Profile, Sent(), calls)
            tap(AccountTags.MODERATION)
            assertEquals(1, calls.moderation)
        }

    @Test
    fun `change picture asks the platform for the avatar and the background`() =
        runComposeUiTest {
            val calls = Calls()
            show(signedIn(), AccountMode.Profile, Sent(), calls)
            tap("account_change_avatar")
            tap("account_change_banner")
            assertEquals(listOf(ProfileImageKind.Avatar, ProfileImageKind.Banner), calls.picks)
        }

    @Test
    fun `remove picture is off until there is one of the readers own`() =
        runComposeUiTest {
            show(signedIn(), AccountMode.Profile, Sent())
            onNodeWithTag("account_remove_avatar").performScrollTo().assertIsNotEnabled()
            onNodeWithTag("account_remove_banner").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `an own avatar can be removed`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(profile(avatar = "https://x/profile-avatars/u1.png")), AccountMode.Profile, sent)
            tap("account_remove_avatar")
            assertEquals(listOf<AccountEvent>(AccountEvent.RemoveProfileImage(ProfileImageKind.Avatar)), sent.all)
        }

    @Test
    fun `saving sends only what changed`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Profile, sent)
            tap("account_save_profile")
            assertEquals(emptyList(), sent.all)
            type("account_edit_display_name", "Robert")
            tap("account_save_profile")
            val saved =
                sent.all
                    .filterIsInstance<AccountEvent.SaveProfile>()
                    .single()
                    .changes
            assertEquals(true, saved.displayName?.contains("Robert") == true)
            assertEquals(null, saved.bio)
        }

    @Test
    fun `a code is redeemed as typed and an unlocked account has no field`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Profile, sent)
            tap(AccountTags.REDEEM)
            assertEquals(emptyList(), sent.all)
            type(AccountTags.REDEEM_FIELD, "ABC-123")
            tap(AccountTags.REDEEM)
            assertEquals(listOf<AccountEvent>(AccountEvent.RedeemCode("ABC-123")), sent.all)
        }

    @Test
    fun `an unlocked account hides the redeem field`() =
        runComposeUiTest {
            show(signedIn(profile(unlocked = true)), AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.REDEEM_FIELD).assertDoesNotExist()
            onNodeWithText("Unlocked", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `discord link sends its event and shows the code once asked`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Profile, sent)
            tap(AccountTags.DISCORD_LINK)
            assertEquals(listOf<AccountEvent>(AccountEvent.LinkDiscord), sent.all)
        }

    @Test
    fun `a discord code replaces the link row`() =
        runComposeUiTest {
            show(signedIn().copy(discordCode = DiscordLinkCode("XYZ", "soon")), AccountMode.Profile, Sent())
            onNodeWithTag(AccountTags.DISCORD_CODE).performScrollTo().assertIsDisplayed()
            onNodeWithTag(AccountTags.DISCORD_LINK).assertDoesNotExist()
        }

    @Test
    fun `unlinking discord asks first`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(profile(discordLinked = true)), AccountMode.Profile, sent)
            tap(AccountTags.DISCORD_UNLINK)
            assertEquals(emptyList(), sent.all)
            onNodeWithText("Unlink Discord?", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `sign out asks first and then sends`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Profile, sent)
            tap(AccountTags.SIGN_OUT)
            assertEquals(emptyList(), sent.all)
            onNodeWithText("Sign out of boundless.moe?", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag(AccountTags.SIGN_OUT_CONFIRM).performClick()
            assertEquals(listOf<AccountEvent>(AccountEvent.SignOut), sent.all)
        }

    @Test
    fun `delete account needs the password`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Profile, sent)
            tap(AccountTags.DELETE)
            onNodeWithText("Delete my account?", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("account_delete_confirm").assertIsNotEnabled()
            onNodeWithTag("account_delete_password").performTextInput("hunter2")
            onNodeWithTag("account_delete_confirm").performClick()
            assertEquals(listOf<AccountEvent>(AccountEvent.ClearError, AccountEvent.DeleteAccount("hunter2")), sent.all)
        }

    @Test
    fun `sync mode signed out points to the profile`() =
        runComposeUiTest {
            val calls = Calls()
            show(out, AccountMode.Sync, Sent(), calls)
            onNodeWithText("Sign in to sync", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Open Profile", ignoreCase = true).performClick()
            assertEquals(1, calls.profiles)
        }

    @Test
    fun `sync mode signed in sends a merge at once`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Sync, sent)
            onNodeWithText("Signed in as me@example.com", ignoreCase = true).assertIsDisplayed()
            tap(AccountTags.sync(SyncAction.PushMerge))
            tap(AccountTags.sync(SyncAction.PullMerge))
            assertEquals(listOf<AccountEvent>(AccountEvent.Sync(SyncAction.PushMerge), AccountEvent.Sync(SyncAction.PullMerge)), sent.all)
        }

    @Test
    fun `a replace asks first and then sends`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Sync, sent)
            tap(AccountTags.sync(SyncAction.PushReplace))
            assertEquals(emptyList(), sent.all)
            onNodeWithText("Replace Cloud Library?", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag(AccountTags.SYNC_CONFIRM).performClick()
            assertEquals(listOf<AccountEvent>(AccountEvent.Sync(SyncAction.PushReplace)), sent.all)
        }

    @Test
    fun `a sync under way turns the others off`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn().copy(syncing = SyncAction.PushMerge), AccountMode.Sync, sent)
            tap(AccountTags.sync(SyncAction.PullMerge))
            assertEquals(emptyList(), sent.all)
        }

    @Test
    fun `auto sync and wifi only send the opposite`() =
        runComposeUiTest {
            val sent = Sent<AccountEvent>()
            show(signedIn(), AccountMode.Sync, sent)
            tap(AccountTags.AUTO_SYNC)
            tap(AccountTags.WIFI_ONLY)
            assertEquals(listOf<AccountEvent>(AccountEvent.SetAutoSync(false), AccountEvent.SetSyncWifiOnly(true)), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint {
                AccountScreen(out, AccountMode.Profile, {}, false, {}, { _, _ -> }, {}, {}, {}, {}, { null }, { backs++ }, animate = false)
            }
            tapBack()
            assertEquals(1, backs)
        }
}
