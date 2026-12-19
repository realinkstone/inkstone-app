package moe.boundless.kmp.settings.account

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.launch
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterInput
import moe.boundless.feature.settings.account.AccountEvent
import moe.boundless.feature.settings.account.AccountViewModel
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.account.AccountMode
import moe.boundless.ui.app.settings.account.AccountScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * Which half of the account a page shows. The Profile page is who the reader is on boundless.moe: the sign in form, the profile,
 * the code and Discord. The Account Sync page is only the syncing of the library with that account.
 */
internal enum class AccountPageMode {
    Profile,
    Sync,
}

/** The form the human check is shown for: its token goes out with it. */
private sealed interface Pending {
    data class SignIn(
        val identifier: String,
        val password: String,
    ) : Pending

    data class SignUp(
        val input: RegisterInput,
    ) : Pending
}

/**
 * The Profile and Account Sync pages over the shared Mint [AccountScreen]. Android keeps the human check (hCaptcha in a sheet, shown
 * when a form is sent), the photo picker and the picture loader. [onBack] leaves the page, [onOpenProfile] takes the sync page's
 * reader to the sign in.
 */
@Composable
internal fun AccountSyncRoute(
    mode: AccountPageMode,
    onBack: () -> Unit,
    onOpenModeration: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
) {
    val viewModel = koinViewModel<AccountViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pending?>(null) }
    var checkFailed by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(ProfileImageKind.Avatar) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val kind = choosing
            scope.launch {
                val picture = ProfilePicture.prepare(context, uri, kind)
                if (picture == null) {
                    viewModel.onEvent(AccountEvent.ProfileImageUnreadable)
                } else {
                    viewModel.onEvent(AccountEvent.SetProfileImage(kind, picture.bytes, picture.mime))
                }
            }
        }
    MintPage { padding, animate ->
        AccountScreen(
            state = state,
            mode = if (mode == AccountPageMode.Profile) AccountMode.Profile else AccountMode.Sync,
            onEvent = viewModel::onEvent,
            checkFailed = checkFailed,
            onCheckCleared = { checkFailed = false },
            onSignIn = { identifier, password ->
                checkFailed = false
                pending = Pending.SignIn(identifier, password)
            },
            onSignUp = { input ->
                checkFailed = false
                pending = Pending.SignUp(input)
            },
            onPickPicture = { kind ->
                choosing = kind
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onOpenProfile = onOpenProfile,
            onOpenModeration = onOpenModeration,
            loadImage = { address -> loadPicture(context, address) },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
    pending?.let { form ->
        HcaptchaSheet(
            onToken = { token ->
                pending = null
                when (form) {
                    is Pending.SignIn -> viewModel.onEvent(AccountEvent.SignIn(form.identifier, form.password, token))
                    is Pending.SignUp -> viewModel.onEvent(AccountEvent.SignUp(form.input.copy(captchaToken = token)))
                }
            },
            onFailed = {
                pending = null
                checkFailed = true
            },
            onDismiss = { pending = null },
        )
    }
}

/** A picture by address through the app's image loader; null when it cannot be read. */
private suspend fun loadPicture(
    context: Context,
    address: String,
): ImageBitmap? {
    val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(address).build())
    return (result as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
}
