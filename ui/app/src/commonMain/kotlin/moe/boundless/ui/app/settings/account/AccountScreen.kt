package moe.boundless.ui.app.settings.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.data.account.AccountProfile
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.feature.settings.account.AccountEvent
import moe.boundless.feature.settings.account.AccountUiState
import moe.boundless.feature.settings.account.SignedInAccount
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.account_auto_sync
import moe.boundless.ui.app.resources.account_auto_sync_note
import moe.boundless.ui.app.resources.account_create_switch
import moe.boundless.ui.app.resources.account_library_sync
import moe.boundless.ui.app.resources.account_library_sync_note
import moe.boundless.ui.app.resources.account_moderation_note
import moe.boundless.ui.app.resources.account_moderation_open
import moe.boundless.ui.app.resources.account_moderation_title
import moe.boundless.ui.app.resources.account_open_profile
import moe.boundless.ui.app.resources.account_profile_failed
import moe.boundless.ui.app.resources.account_profile_loading
import moe.boundless.ui.app.resources.account_profile_title
import moe.boundless.ui.app.resources.account_pull
import moe.boundless.ui.app.resources.account_pull_note
import moe.boundless.ui.app.resources.account_pull_replace
import moe.boundless.ui.app.resources.account_pull_replace_note
import moe.boundless.ui.app.resources.account_push
import moe.boundless.ui.app.resources.account_push_note
import moe.boundless.ui.app.resources.account_push_replace
import moe.boundless.ui.app.resources.account_push_replace_note
import moe.boundless.ui.app.resources.account_rank
import moe.boundless.ui.app.resources.account_rank_milestone
import moe.boundless.ui.app.resources.account_replace_cloud_confirm
import moe.boundless.ui.app.resources.account_replace_cloud_message
import moe.boundless.ui.app.resources.account_replace_cloud_title
import moe.boundless.ui.app.resources.account_replace_device_confirm
import moe.boundless.ui.app.resources.account_replace_device_message
import moe.boundless.ui.app.resources.account_replace_device_title
import moe.boundless.ui.app.resources.account_signed_in_as
import moe.boundless.ui.app.resources.account_sync_signed_out_note
import moe.boundless.ui.app.resources.account_sync_signed_out_title
import moe.boundless.ui.app.resources.account_sync_title
import moe.boundless.ui.app.resources.account_verified
import moe.boundless.ui.app.resources.account_wifi_only
import moe.boundless.ui.app.resources.account_wifi_only_note
import moe.boundless.ui.app.resources.settings_cancel
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Which half of the account the page shows: the library sync, or who the reader is on boundless.moe. */
public enum class AccountMode {
    Sync,
    Profile,
}

/** Test tags of the Account pages. */
public object AccountTags {
    public const val SCREEN: String = "account_list"
    public const val IDENTIFIER: String = "account_identifier"
    public const val PASSWORD: String = "account_password"
    public const val SIGN_IN: String = "account_sign_in"
    public const val ERROR: String = "account_error"
    public const val PROFILE: String = "account_profile"
    public const val RETRY_PROFILE: String = "account_retry_profile"
    public const val SIGN_OUT: String = "account_sign_out"
    public const val SIGN_OUT_CONFIRM: String = "account_sign_out_confirm"
    public const val WIFI_ONLY: String = "account_wifi_only"
    public const val AUTO_SYNC: String = "account_auto_sync"
    public const val SYNC_CONFIRM: String = "account_sync_confirm"
    public const val MODERATION: String = "account_moderation"
    public const val CREATE_SWITCH: String = "account_create_switch"
    public const val REDEEM_FIELD: String = "account_redeem_field"
    public const val REDEEM: String = "account_redeem"
    public const val DISCORD_LINK: String = "account_discord_link"
    public const val DISCORD_UNLINK: String = "account_discord_unlink"
    public const val DISCORD_CODE: String = "account_discord_code"
    public const val DELETE: String = "account_delete"

    public fun sync(action: SyncAction): String =
        when (action) {
            SyncAction.PushMerge -> "account_sync_push"
            SyncAction.PushReplace -> "account_sync_push_replace"
            SyncAction.PullMerge -> "account_sync_pull"
            SyncAction.PullReplace -> "account_sync_pull_replace"
        }
}

/**
 * The Profile and Account Sync pages in Mint. The human check and the photo picker are the platform's: [onSignIn] and [onSignUp] hand the
 * form over (the platform runs the check, then sends the event with its token), [checkFailed] says the check did not pass,
 * [onCheckCleared] clears that, [onPickPicture] opens the photo picker, and [loadImage] fetches a picture by address.
 */
@Composable
public fun AccountScreen(
    state: AccountUiState,
    mode: AccountMode,
    onEvent: (AccountEvent) -> Unit,
    checkFailed: Boolean,
    onCheckCleared: () -> Unit,
    onSignIn: (identifier: String, password: String) -> Unit,
    onSignUp: (RegisterInput) -> Unit,
    onPickPicture: (ProfileImageKind) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenModeration: () -> Unit,
    loadImage: suspend (String) -> ImageBitmap?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val title = stringResource(if (mode == AccountMode.Profile) Res.string.account_profile_title else Res.string.account_sync_title)
    var creating by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize().testTag(AccountTags.SCREEN)) {
        MintSettingsPage(title, onBack, Modifier, contentPadding, animate) {
            val account = state.account
            when {
                !state.isLoaded -> {
                    Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                }

                mode == AccountMode.Sync && account != null -> {
                    SyncBody(state, account, onEvent)
                }

                mode == AccountMode.Sync -> {
                    MintSection(stringResource(Res.string.account_sync_signed_out_title))
                    MintBody(stringResource(Res.string.account_sync_signed_out_note), color = MintColors.Dim)
                    MintButton(stringResource(Res.string.account_open_profile), onOpenProfile, Modifier.padding(top = 14.dp))
                }

                account != null -> {
                    ProfileBody(state, account, onEvent, onPickPicture, onOpenModeration, loadImage, animate)
                }

                creating -> {
                    SignUpForm(state, checkFailed, onCheckCleared, onEvent, onSignUp) {
                        onCheckCleared()
                        creating = false
                    }
                }

                else -> {
                    SignInForm(state, checkFailed, onCheckCleared, onEvent, onSignIn)
                    MintTextAction(
                        stringResource(Res.string.account_create_switch),
                        {
                            onEvent(AccountEvent.ClearError)
                            onCheckCleared()
                            creating = true
                        },
                        Modifier.padding(top = 10.dp).testTag(AccountTags.CREATE_SWITCH),
                    )
                }
            }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(AccountEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

@Composable
private fun SyncBody(
    state: AccountUiState,
    account: SignedInAccount,
    onEvent: (AccountEvent) -> Unit,
) {
    var confirming by remember { mutableStateOf<SyncAction?>(null) }
    MintBody(stringResource(Res.string.account_signed_in_as, account.email), color = MintColors.Dim)
    MintSection(stringResource(Res.string.account_library_sync))
    for (action in SyncAction.entries) {
        val running = state.syncing == action
        val idle = state.syncing == null
        MintLineRow(
            syncTitle(action),
            Modifier
                .alpha(if (idle || running) 1f else 0.45f)
                .clickable(enabled = idle, role = Role.Button) {
                    if (action == SyncAction.PushReplace || action == SyncAction.PullReplace) {
                        confirming = action
                    } else {
                        onEvent(AccountEvent.Sync(action))
                    }
                }.testTag(AccountTags.sync(action)),
            note = syncNote(action),
        ) { if (running) MintSpinner() }
    }
    MintBody(stringResource(Res.string.account_library_sync_note), color = MintColors.Dim)
    MintSection(stringResource(Res.string.account_sync_title))
    MintToggleRow(
        stringResource(Res.string.account_auto_sync),
        state.autoSync,
        { onEvent(AccountEvent.SetAutoSync(it)) },
        Modifier.testTag(AccountTags.AUTO_SYNC),
        note = stringResource(Res.string.account_auto_sync_note),
    )
    if (!LocalMintDesktop.current) {
        MintToggleRow(
            stringResource(Res.string.account_wifi_only),
            state.syncWifiOnly,
            { onEvent(AccountEvent.SetSyncWifiOnly(it)) },
            Modifier.testTag(AccountTags.WIFI_ONLY),
            note = stringResource(Res.string.account_wifi_only_note),
        )
    }
    val ask = confirming
    if (ask != null) {
        val cloud = ask == SyncAction.PushReplace
        MintDialog(
            stringResource(if (cloud) Res.string.account_replace_cloud_title else Res.string.account_replace_device_title),
            { confirming = null },
            message = stringResource(if (cloud) Res.string.account_replace_cloud_message else Res.string.account_replace_device_message),
            actions = {
                MintTextAction(stringResource(Res.string.settings_cancel), { confirming = null })
                MintTextAction(
                    stringResource(if (cloud) Res.string.account_replace_cloud_confirm else Res.string.account_replace_device_confirm),
                    {
                        confirming = null
                        onEvent(AccountEvent.Sync(ask))
                    },
                    Modifier.testTag(AccountTags.SYNC_CONFIRM),
                    tone = MintTone.Error,
                )
            },
        )
    }
}

@Composable
private fun syncTitle(action: SyncAction): String =
    stringResource(
        when (action) {
            SyncAction.PushMerge -> Res.string.account_push
            SyncAction.PushReplace -> Res.string.account_push_replace
            SyncAction.PullMerge -> Res.string.account_pull
            SyncAction.PullReplace -> Res.string.account_pull_replace
        },
    )

@Composable
private fun syncNote(action: SyncAction): String =
    stringResource(
        when (action) {
            SyncAction.PushMerge -> Res.string.account_push_note
            SyncAction.PushReplace -> Res.string.account_push_replace_note
            SyncAction.PullMerge -> Res.string.account_pull_note
            SyncAction.PullReplace -> Res.string.account_pull_replace_note
        },
    )

@Composable
private fun ProfileBody(
    state: AccountUiState,
    account: SignedInAccount,
    onEvent: (AccountEvent) -> Unit,
    onPickPicture: (ProfileImageKind) -> Unit,
    onOpenModeration: () -> Unit,
    loadImage: suspend (String) -> ImageBitmap?,
    animate: Boolean,
) {
    val profile = account.profile
    ProfileHeader(account, profile, state.isLoadingProfile, onEvent, loadImage)
    if (profile != null) {
        PicturesBlock(profile, state, onEvent, onPickPicture, loadImage)
        EditProfileBlock(profile, state, onEvent)
    }
    if (profile?.role?.key == "creator") {
        MintSection(stringResource(Res.string.account_moderation_title))
        MintBody(stringResource(Res.string.account_moderation_note), color = MintColors.Dim)
        MintActionRow(
            stringResource(Res.string.account_moderation_open),
            onOpenModeration,
            Modifier.testTag(AccountTags.MODERATION),
            trailing = "->",
        )
    }
    UnrestrictedBlock(state, onEvent)
    DiscordBlock(state, onEvent, animate)
    AccountEndBlock(state, onEvent, animate)
}

@Composable
private fun ProfileHeader(
    account: SignedInAccount,
    profile: AccountProfile?,
    isLoadingProfile: Boolean,
    onEvent: (AccountEvent) -> Unit,
    loadImage: suspend (String) -> ImageBitmap?,
) {
    val fonts = LocalMintFonts.current
    val name = profile?.displayName?.ifEmpty { null } ?: account.email
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).testTag(AccountTags.PROFILE),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(profile?.avatarUrl.orEmpty(), name.take(1).uppercase(), 64.dp, loadImage)
        Box(Modifier.weight(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(name, style = MintType.title(fonts).copy(color = MintColors.Bone, fontSize = 20.sp), maxLines = 2)
                MintBody(
                    if (profile != null) "@" + profile.username else stringResource(Res.string.account_signed_in_as, account.email),
                    color = MintColors.Dim,
                )
            }
        }
    }
    if (profile != null) {
        val verified = stringResource(Res.string.account_verified)
        val badges = listOfNotNull(profile.role?.label, if (profile.verified) verified else null)
        if (badges.isNotEmpty()) {
            MonoLabel(badges.joinToString(" · "), Modifier.padding(top = 10.dp), LocalMintAccent.current)
        }
        if (profile.tags.isNotEmpty()) MonoLabel(profile.tags.joinToString(" · ") { it.label }, Modifier.padding(top = 4.dp))
        if (profile.bio.isNotEmpty()) MintBody(profile.bio, Modifier.padding(top = 6.dp))
        profile.rank?.let { rank ->
            val milestone = rank.milestoneName
            MintBody(
                if (milestone != null) {
                    stringResource(Res.string.account_rank_milestone, rank.level, milestone, rank.xp)
                } else {
                    stringResource(Res.string.account_rank, rank.level, rank.xp)
                },
                color = MintColors.Dim,
            )
        }
        MintBody(profile.email, color = MintColors.Dim)
    } else if (isLoadingProfile) {
        Row(
            Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MintSpinner()
            MintBody(stringResource(Res.string.account_profile_loading), color = MintColors.Dim)
        }
    } else {
        MintTextAction(
            stringResource(Res.string.account_profile_failed),
            { onEvent(AccountEvent.RefreshProfile) },
            Modifier.padding(top = 6.dp).testTag(AccountTags.RETRY_PROFILE),
        )
    }
}

/** A round picture, or the first letter while it loads or when there is none. */
@Composable
internal fun Avatar(
    url: String,
    initial: String,
    size: Dp,
    loadImage: suspend (String) -> ImageBitmap?,
) {
    val image by produceState<ImageBitmap?>(null, url) { value = if (url.isEmpty()) null else loadImage(url) }
    Box(
        Modifier.size(size).clip(CircleShape).background(LocalMintAccent.current.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        val picture = image
        if (picture != null) {
            Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            BasicText(
                initial,
                style = MintType.title(LocalMintFonts.current).copy(color = MintColors.Bone, fontSize = (size.value * 0.4f).sp),
            )
        }
    }
}

/** The wide picture of a profile behind its avatar. */
@Composable
internal fun Banner(
    url: String?,
    height: Dp,
    loadImage: suspend (String) -> ImageBitmap?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val image by produceState<ImageBitmap?>(null, url) { value = if (url.isNullOrEmpty()) null else loadImage(url) }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(4.dp))
            .background(MintColors.Raised),
    ) {
        val picture = image
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        content()
    }
}
