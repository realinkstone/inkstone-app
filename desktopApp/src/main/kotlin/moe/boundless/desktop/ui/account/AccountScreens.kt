package moe.boundless.desktop.ui.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterInput
import moe.boundless.desktop.ui.LocalImageLoader
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.account.AccountEvent
import moe.boundless.feature.settings.account.AccountViewModel
import moe.boundless.ui.app.settings.account.AccountMode
import moe.boundless.ui.app.settings.account.AccountScreen

private const val PICTURE_LONGEST_SIDE = 1600

/** A sign in or a sign up that waits for the human check. */
private sealed interface Pending {
    class SignIn(
        val identifier: String,
        val password: String,
    ) : Pending

    class SignUp(
        val input: RegisterInput,
    ) : Pending
}

/** The Profile page (Route.Profile): the sign in and sign up forms while nobody is signed in, the profile and its cards once they are. */
@Composable
internal fun ProfileScreen() {
    val holder = rememberHolder<AccountViewModel>()
    val shortcuts = LocalShortcuts.current
    val signedIn by rememberUpdatedState(
        holder.state
            .collectAsState()
            .value.account != null,
    )
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect { if (it is Shortcut.Refresh && signedIn) holder.onEvent(AccountEvent.RefreshProfile) }
    }
    AccountPage(holder, AccountMode.Profile)
}

/** The Account Sync page (Route.AccountSync): the sync of the library with the account, what it did last, and its switches. */
@Composable
internal fun AccountSyncScreen() {
    AccountPage(rememberHolder<AccountViewModel>(), AccountMode.Sync)
}

@Composable
private fun AccountPage(
    holder: AccountViewModel,
    mode: AccountMode,
) {
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: AccountEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val picker = LocalFilePicker.current
    val loader = LocalImageLoader.current
    val notices = LocalNotices.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pending?>(null) }
    SettingsMintPage { padding, animate, onBack ->
        AccountScreen(
            state = state,
            mode = mode,
            onEvent = send,
            checkFailed = false,
            onCheckCleared = {},
            onSignIn = { identifier, password -> pending = Pending.SignIn(identifier, password) },
            onSignUp = { input -> pending = Pending.SignUp(input) },
            onPickPicture = { kind ->
                scope.launch {
                    val file = picker.openFile("Choose a picture") ?: return@launch
                    val picture = ProfilePicture.prepare(file, kind)
                    if (picture == null) {
                        send(AccountEvent.ProfileImageUnreadable)
                    } else {
                        send(AccountEvent.SetProfileImage(kind, picture.bytes, picture.mime))
                    }
                }
            },
            onOpenProfile = { navigator.push(Route.Profile) },
            onOpenModeration = { navigator.push(Route.Moderation) },
            loadImage = { address -> loader?.load(ImageRef(url = address), PICTURE_LONGEST_SIDE) },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
    pending?.let { form ->
        HumanCheckDialog(
            onPassed = { token ->
                pending = null
                when (form) {
                    is Pending.SignIn -> send(AccountEvent.SignIn(form.identifier, form.password, token))
                    is Pending.SignUp -> send(AccountEvent.SignUp(form.input.copy(captchaToken = token)))
                }
            },
            onDismiss = { pending = null },
        )
    }
}
