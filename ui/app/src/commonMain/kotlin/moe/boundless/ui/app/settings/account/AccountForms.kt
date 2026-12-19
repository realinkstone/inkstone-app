package moe.boundless.ui.app.settings.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import moe.boundless.data.account.AccountProfile
import moe.boundless.data.account.ProfileChanges
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterInput
import moe.boundless.feature.settings.account.AccountEvent
import moe.boundless.feature.settings.account.AccountUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.account_bio
import moe.boundless.ui.app.resources.account_captcha_failed
import moe.boundless.ui.app.resources.account_change_background
import moe.boundless.ui.app.resources.account_change_picture
import moe.boundless.ui.app.resources.account_check_email
import moe.boundless.ui.app.resources.account_confirm_password
import moe.boundless.ui.app.resources.account_create
import moe.boundless.ui.app.resources.account_create_note
import moe.boundless.ui.app.resources.account_create_title
import moe.boundless.ui.app.resources.account_creating
import moe.boundless.ui.app.resources.account_delete
import moe.boundless.ui.app.resources.account_delete_confirm
import moe.boundless.ui.app.resources.account_delete_message
import moe.boundless.ui.app.resources.account_delete_title
import moe.boundless.ui.app.resources.account_discord_code
import moe.boundless.ui.app.resources.account_discord_link
import moe.boundless.ui.app.resources.account_discord_linked
import moe.boundless.ui.app.resources.account_discord_title
import moe.boundless.ui.app.resources.account_discord_unlink
import moe.boundless.ui.app.resources.account_discord_unlink_message
import moe.boundless.ui.app.resources.account_discord_unlink_title
import moe.boundless.ui.app.resources.account_display_name
import moe.boundless.ui.app.resources.account_edit_profile
import moe.boundless.ui.app.resources.account_email
import moe.boundless.ui.app.resources.account_have_account
import moe.boundless.ui.app.resources.account_identifier
import moe.boundless.ui.app.resources.account_locked
import moe.boundless.ui.app.resources.account_notify_marketing
import moe.boundless.ui.app.resources.account_notify_releases
import moe.boundless.ui.app.resources.account_password
import moe.boundless.ui.app.resources.account_pictures_title
import moe.boundless.ui.app.resources.account_redeem
import moe.boundless.ui.app.resources.account_redeem_hint
import moe.boundless.ui.app.resources.account_remove_background
import moe.boundless.ui.app.resources.account_remove_picture
import moe.boundless.ui.app.resources.account_save_profile
import moe.boundless.ui.app.resources.account_saving_profile
import moe.boundless.ui.app.resources.account_sign_in
import moe.boundless.ui.app.resources.account_sign_in_note
import moe.boundless.ui.app.resources.account_sign_in_title
import moe.boundless.ui.app.resources.account_sign_out
import moe.boundless.ui.app.resources.account_sign_out_message
import moe.boundless.ui.app.resources.account_sign_out_title
import moe.boundless.ui.app.resources.account_signing_in
import moe.boundless.ui.app.resources.account_unlocked
import moe.boundless.ui.app.resources.account_unrestricted_note
import moe.boundless.ui.app.resources.account_unrestricted_title
import moe.boundless.ui.app.resources.account_username_field
import moe.boundless.ui.app.resources.settings_cancel
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

private const val NAME_LIMIT = 64
private const val BIO_LIMIT = 280

private val Plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)
private val EmailKeys =
    KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email)

/** The main button of a form: dim and dead until [enabled]. */
@Composable
private fun FormButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MintButton(
        text,
        { if (enabled) onClick() },
        modifier.padding(top = 18.dp).alpha(if (enabled) 1f else 0.4f).semantics { if (!enabled) disabled() },
    )
}

@Composable
private fun FieldError(text: String?) {
    if (text != null) MintBody(text, Modifier.padding(top = 2.dp), color = MintColors.ErrorInk)
}

/** The sign in form: a button that hands the form over to the platform's human check. */
@Composable
internal fun SignInForm(
    state: AccountUiState,
    checkFailed: Boolean,
    onCheckCleared: () -> Unit,
    onEvent: (AccountEvent) -> Unit,
    onSignIn: (String, String) -> Unit,
) {
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ready = identifier.trim().isNotEmpty() && password.isNotEmpty() && !state.isSubmitting

    fun edited() {
        onCheckCleared()
        if (state.signInError != null) onEvent(AccountEvent.ClearError)
    }
    MintSection(stringResource(Res.string.account_sign_in_title))
    MintBody(stringResource(Res.string.account_sign_in_note), color = MintColors.Dim)
    MintTextField(
        identifier,
        {
            identifier = it
            edited()
        },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_identifier),
        keyboardOptions = EmailKeys,
        fieldModifier = Modifier.testTag(AccountTags.IDENTIFIER),
    )
    MintTextField(
        password,
        {
            password = it
            edited()
        },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_password),
        keyboardOptions = Plain.copy(keyboardType = KeyboardType.Password),
        fieldModifier = Modifier.testTag(AccountTags.PASSWORD),
        visualTransformation = PasswordVisualTransformation(),
    )
    val error = state.signInError ?: if (checkFailed) stringResource(Res.string.account_captcha_failed) else null
    if (error != null) MintBody(error, Modifier.padding(top = 10.dp).testTag(AccountTags.ERROR), color = MintColors.ErrorInk)
    FormButton(
        stringResource(if (state.isSubmitting) Res.string.account_signing_in else Res.string.account_sign_in),
        ready,
        { onSignIn(identifier, password) },
        Modifier.testTag(AccountTags.SIGN_IN),
    )
}

/** The form that makes an account; the site's message sits under the field it is about. */
@Composable
internal fun SignUpForm(
    state: AccountUiState,
    checkFailed: Boolean,
    onCheckCleared: () -> Unit,
    onEvent: (AccountEvent) -> Unit,
    onSignUp: (RegisterInput) -> Unit,
    onHaveAccount: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var releases by remember { mutableStateOf(false) }
    var marketing by remember { mutableStateOf(false) }
    val errors = state.signUpErrors
    val ready =
        email.trim().isNotEmpty() && username.trim().isNotEmpty() && password.isNotEmpty() && confirm.isNotEmpty() && !state.isMaking

    fun edited() {
        onCheckCleared()
        onEvent(AccountEvent.ClearError)
    }
    MintSection(stringResource(Res.string.account_create_title))
    MintBody(stringResource(Res.string.account_create_note), color = MintColors.Dim)
    state.pendingEmail?.let {
        MintBody(
            stringResource(Res.string.account_check_email, it),
            Modifier.padding(top = 8.dp).testTag("account_check_email"),
            color = LocalMintAccent.current,
        )
    }
    MintTextField(
        email,
        {
            email = it
            edited()
        },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_email),
        keyboardOptions = EmailKeys,
        fieldModifier = Modifier.testTag("account_sign_up_email"),
        isError = errors.email != null,
    )
    FieldError(errors.email)
    MintTextField(
        username,
        {
            username = it
            edited()
        },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_username_field),
        keyboardOptions = Plain,
        fieldModifier = Modifier.testTag("account_sign_up_username"),
        isError = errors.username != null,
    )
    FieldError(errors.username)
    MintTextField(
        password,
        {
            password = it
            edited()
        },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_password),
        keyboardOptions = Plain.copy(keyboardType = KeyboardType.Password),
        fieldModifier = Modifier.testTag("account_sign_up_password"),
        visualTransformation = PasswordVisualTransformation(),
        isError = errors.password != null,
    )
    FieldError(errors.password)
    MintTextField(
        confirm,
        {
            confirm = it
            edited()
        },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_confirm_password),
        keyboardOptions = Plain.copy(keyboardType = KeyboardType.Password),
        fieldModifier = Modifier.testTag("account_sign_up_confirm"),
        visualTransformation = PasswordVisualTransformation(),
        isError = errors.passwordConfirm != null,
    )
    FieldError(errors.passwordConfirm)
    MintToggleRow(stringResource(Res.string.account_notify_releases), releases, { releases = it }, Modifier.padding(top = 6.dp))
    MintToggleRow(stringResource(Res.string.account_notify_marketing), marketing, { marketing = it })
    val error = state.signInError ?: errors.form ?: if (checkFailed) stringResource(Res.string.account_captcha_failed) else null
    if (error != null) MintBody(error, Modifier.padding(top = 6.dp).testTag(AccountTags.ERROR), color = MintColors.ErrorInk)
    FormButton(
        stringResource(if (state.isMaking) Res.string.account_creating else Res.string.account_create),
        ready,
        { onSignUp(RegisterInput(email, username, password, confirm, "", releases, marketing)) },
        Modifier.testTag("account_sign_up"),
    )
    MintTextAction(
        stringResource(Res.string.account_have_account),
        {
            onEvent(AccountEvent.ClearError)
            onHaveAccount()
        },
        Modifier.padding(top = 10.dp).testTag("account_sign_in_switch"),
    )
}

/** The profile picture and the background: choose a photo, or take either down. */
@Composable
internal fun PicturesBlock(
    profile: AccountProfile,
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
    onPick: (ProfileImageKind) -> Unit,
    loadImage: suspend (String) -> ImageBitmap?,
) {
    val busy = state.savingImage != null
    MintSection(stringResource(Res.string.account_pictures_title))
    Banner(profile.bannerUrl, 120.dp, loadImage, Modifier.padding(vertical = 8.dp)) {
        Box(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Avatar(profile.avatarUrl, profile.displayName.take(1).uppercase(), 64.dp, loadImage)
        }
        if (busy) Box(Modifier.align(Alignment.Center)) { MintSpinner() }
    }
    MintActionRow(
        stringResource(Res.string.account_change_picture),
        { onPick(ProfileImageKind.Avatar) },
        Modifier.testTag("account_change_avatar"),
        enabled = !busy,
    )
    MintActionRow(
        stringResource(Res.string.account_change_background),
        { onPick(ProfileImageKind.Banner) },
        Modifier.testTag("account_change_banner"),
        enabled = !busy,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MintTextAction(
            stringResource(Res.string.account_remove_picture),
            { onEvent(AccountEvent.RemoveProfileImage(ProfileImageKind.Avatar)) },
            Modifier.testTag("account_remove_avatar"),
            tone = MintTone.Error,
            enabled = !busy && profile.avatarUrl.contains("/profile-avatars/"),
        )
        MintTextAction(
            stringResource(Res.string.account_remove_background),
            { onEvent(AccountEvent.RemoveProfileImage(ProfileImageKind.Banner)) },
            Modifier.testTag("account_remove_banner"),
            tone = MintTone.Error,
            enabled = !busy && profile.bannerUrl != null,
        )
    }
}

/** The display name and bio, saved to the account. Only what changed is sent. */
@Composable
internal fun EditProfileBlock(
    profile: AccountProfile,
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
) {
    var name by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var bio by remember(profile.bio) { mutableStateOf(profile.bio) }
    val changed = name != profile.displayName || bio != profile.bio
    val trimmed = name.trim()
    MintSection(stringResource(Res.string.account_edit_profile))
    MintTextField(
        name,
        { name = it.take(NAME_LIMIT) },
        label = stringResource(Res.string.account_display_name),
        fieldModifier = Modifier.testTag("account_edit_display_name"),
    )
    MintTextField(
        bio,
        { bio = it.take(BIO_LIMIT) },
        Modifier.padding(top = 12.dp),
        label = stringResource(Res.string.account_bio),
        singleLine = false,
        fieldModifier = Modifier.testTag("account_edit_bio"),
    )
    FormButton(
        stringResource(if (state.isSavingProfile) Res.string.account_saving_profile else Res.string.account_save_profile),
        changed && trimmed.isNotEmpty() && !state.isSavingProfile,
        {
            onEvent(
                AccountEvent.SaveProfile(
                    ProfileChanges(
                        displayName = if (trimmed != profile.displayName && trimmed.isNotEmpty()) trimmed else null,
                        bio = if (bio != profile.bio) bio else null,
                        accent = null,
                    ),
                ),
            )
        },
        Modifier.testTag("account_save_profile"),
    )
}

/** Whether this account has unlocked restricted content, and until it has, a field for the code from the Discord bot. */
@Composable
internal fun UnrestrictedBlock(
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    val unlocked = state.account?.profile?.advancedContentUnlocked == true
    MintSection(stringResource(Res.string.account_unrestricted_title))
    MonoLabel(
        stringResource(if (unlocked) Res.string.account_unlocked else Res.string.account_locked),
        color = if (unlocked) LocalMintAccent.current else MintColors.Dim,
    )
    MintBody(stringResource(Res.string.account_unrestricted_note), Modifier.padding(top = 4.dp), color = MintColors.Dim)
    if (!unlocked) {
        MintTextField(
            code,
            {
                code = it
                if (state.redeemError != null) onEvent(AccountEvent.ClearError)
            },
            Modifier.padding(top = 12.dp),
            placeholder = stringResource(Res.string.account_redeem_hint),
            keyboardOptions = Plain,
            fieldModifier = Modifier.testTag(AccountTags.REDEEM_FIELD),
            isError = state.redeemError != null,
        )
        FieldError(state.redeemError)
        FormButton(
            stringResource(Res.string.account_redeem),
            code.trim().isNotEmpty() && !state.isRedeeming,
            { onEvent(AccountEvent.RedeemCode(code)) },
            Modifier.testTag(AccountTags.REDEEM),
        )
    }
}

/** Link this account with a code the reader runs in Discord, or unlink it once linked. */
@Composable
internal fun DiscordBlock(
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
    animate: Boolean,
) {
    var confirming by remember { mutableStateOf(false) }
    val linked = state.account?.profile?.discordLinked == true
    MintSection(stringResource(Res.string.account_discord_title))
    when {
        linked -> {
            MonoLabel(stringResource(Res.string.account_discord_linked), color = LocalMintAccent.current)
            MintTextAction(
                stringResource(Res.string.account_discord_unlink),
                { confirming = true },
                Modifier.padding(top = 4.dp).testTag(AccountTags.DISCORD_UNLINK),
                tone = MintTone.Error,
                enabled = !state.isUnlinkingDiscord,
            )
        }

        state.discordCode != null -> {
            MintBody(stringResource(Res.string.account_discord_code, state.discordCode!!.code), Modifier.testTag(AccountTags.DISCORD_CODE))
        }

        else -> {
            MintActionRow(
                stringResource(Res.string.account_discord_link),
                { onEvent(AccountEvent.LinkDiscord) },
                Modifier.testTag(AccountTags.DISCORD_LINK),
                enabled = !state.isRequestingDiscordCode,
            )
        }
    }
    if (confirming) {
        MintDialog(
            stringResource(Res.string.account_discord_unlink_title),
            { confirming = false },
            message = stringResource(Res.string.account_discord_unlink_message),
            animate = animate,
            actions = {
                MintTextAction(stringResource(Res.string.settings_cancel), { confirming = false })
                MintTextAction(
                    stringResource(Res.string.account_discord_unlink),
                    {
                        confirming = false
                        onEvent(AccountEvent.UnlinkDiscord)
                    },
                    tone = MintTone.Error,
                )
            },
        )
    }
}

/** Sign out, then delete account, last on the page: both ask first, the delete for the password again. */
@Composable
internal fun AccountEndBlock(
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
    animate: Boolean,
) {
    var signingOut by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    MintSection(stringResource(Res.string.account_sign_out))
    MintActionRow(stringResource(Res.string.account_sign_out), { signingOut = true }, Modifier.testTag(AccountTags.SIGN_OUT))
    MintTextAction(
        stringResource(Res.string.account_delete),
        {
            password = ""
            onEvent(AccountEvent.ClearError)
            deleting = true
        },
        Modifier.padding(top = 6.dp).testTag(AccountTags.DELETE),
        tone = MintTone.Error,
    )
    // The account is gone, so the page returns to the sign in form: the dialog has nothing left to ask.
    LaunchedEffect(state.account == null) { if (state.account == null) deleting = false }
    if (signingOut) {
        MintDialog(
            stringResource(Res.string.account_sign_out_title),
            { signingOut = false },
            message = stringResource(Res.string.account_sign_out_message),
            animate = animate,
            actions = {
                MintTextAction(stringResource(Res.string.settings_cancel), { signingOut = false })
                MintTextAction(
                    stringResource(Res.string.account_sign_out),
                    {
                        signingOut = false
                        onEvent(AccountEvent.SignOut)
                    },
                    Modifier.testTag(AccountTags.SIGN_OUT_CONFIRM),
                    tone = MintTone.Error,
                )
            },
        )
    }
    if (deleting) {
        MintDialog(
            stringResource(Res.string.account_delete_title),
            { if (!state.isDeleting) deleting = false },
            message = stringResource(Res.string.account_delete_message),
            animate = animate,
            content = {
                MintTextField(
                    password,
                    {
                        if (!state.isDeleting) {
                            password = it
                            if (state.deleteError != null) onEvent(AccountEvent.ClearError)
                        }
                    },
                    Modifier.padding(top = 8.dp),
                    placeholder = stringResource(Res.string.account_password),
                    keyboardOptions = Plain.copy(keyboardType = KeyboardType.Password),
                    fieldModifier = Modifier.testTag("account_delete_password"),
                    visualTransformation = PasswordVisualTransformation(),
                    isError = state.deleteError != null,
                )
                FieldError(state.deleteError)
            },
            actions = {
                MintTextAction(stringResource(Res.string.settings_cancel), { deleting = false }, enabled = !state.isDeleting)
                MintTextAction(
                    stringResource(Res.string.account_delete_confirm),
                    { onEvent(AccountEvent.DeleteAccount(password)) },
                    Modifier.testTag("account_delete_confirm"),
                    tone = MintTone.Error,
                    enabled = password.isNotEmpty() && !state.isDeleting,
                )
            },
        )
    }
}
