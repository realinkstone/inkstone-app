package moe.boundless.ui.app.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.feature.library.duplicates.MergeDuplicateGroup
import moe.boundless.feature.library.duplicates.MergeDuplicateTitle
import moe.boundless.feature.library.duplicates.MergeDuplicatesEvent
import moe.boundless.feature.library.duplicates.MergeDuplicatesPhase
import moe.boundless.feature.library.duplicates.MergeDuplicatesUiState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.merge_cancel
import moe.boundless.ui.app.resources.merge_confirm_message
import moe.boundless.ui.app.resources.merge_confirm_ok
import moe.boundless.ui.app.resources.merge_confirm_title
import moe.boundless.ui.app.resources.merge_done
import moe.boundless.ui.app.resources.merge_empty_body
import moe.boundless.ui.app.resources.merge_empty_title
import moe.boundless.ui.app.resources.merge_failed
import moe.boundless.ui.app.resources.merge_found
import moe.boundless.ui.app.resources.merge_group_off
import moe.boundless.ui.app.resources.merge_group_on
import moe.boundless.ui.app.resources.merge_intro
import moe.boundless.ui.app.resources.merge_kept
import moe.boundless.ui.app.resources.merge_local
import moe.boundless.ui.app.resources.merge_merge
import moe.boundless.ui.app.resources.merge_merge_none
import moe.boundless.ui.app.resources.merge_merging
import moe.boundless.ui.app.resources.merge_read
import moe.boundless.ui.app.resources.merge_restored
import moe.boundless.ui.app.resources.merge_retry
import moe.boundless.ui.app.resources.merge_select_all
import moe.boundless.ui.app.resources.merge_select_none
import moe.boundless.ui.app.resources.merge_title
import moe.boundless.ui.app.resources.merge_title_off
import moe.boundless.ui.app.resources.merge_title_on
import moe.boundless.ui.app.resources.merge_undo
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintCheck
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintSwitch
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Merge Duplicates page, shared by every platform's tests. */
public object MergeDuplicatesTags {
    public const val SCREEN: String = "merge_duplicates_screen"
    public const val LOADING: String = "merge_duplicates_loading"
    public const val FAILED: String = "merge_duplicates_failed"
    public const val RETRY: String = "merge_duplicates_retry"
    public const val LIST: String = "merge_duplicates_list"
    public const val MERGE: String = "merge_duplicates_merge"
    public const val CONFIRM: String = "merge_duplicates_confirm"
    public const val CANCEL: String = "merge_duplicates_cancel"
    public const val UNDO: String = "merge_duplicates_undo"
    public const val SELECT_ALL: String = "merge_duplicates_select_all"
    public const val SELECT_NONE: String = "merge_duplicates_select_none"
    public const val EMPTY: String = "merge_duplicates_empty"
    public const val RESULT: String = "merge_duplicates_result"

    public fun group(key: String): String = "merge_duplicates_group_$key"

    public fun groupSwitch(key: String): String = "merge_duplicates_group_switch_$key"

    public fun title(key: String): String = "merge_duplicates_title_$key"
}

/**
 * The Merge Duplicates page in Mint: the saved titles that are one book, each group with the title kept and the titles that would go
 * into it, a switch for the group and a tick for each title, Merge with its question, and Undo for the newest merge.
 */
@Composable
public fun MergeDuplicatesScreen(
    state: MergeDuplicatesUiState,
    onEvent: (MergeDuplicatesEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val merging = state.phase == MergeDuplicatesPhase.Merging
    Box(modifier.fillMaxSize().testTag(MergeDuplicatesTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.merge_title), onBack.takeUnless { merging }, Modifier, contentPadding, animate) {
            when {
                state.phase == MergeDuplicatesPhase.Failed -> {
                    MintBody(
                        state.error ?: stringResource(Res.string.merge_failed),
                        Modifier.testTag(MergeDuplicatesTags.FAILED),
                        MintColors.Error,
                    )
                    MintTextAction(
                        stringResource(Res.string.merge_retry),
                        { onEvent(MergeDuplicatesEvent.Rescan) },
                        Modifier.testTag(MergeDuplicatesTags.RETRY),
                        tone = MintTone.Accent,
                    )
                }

                state.phase == MergeDuplicatesPhase.Scanning && state.groups.isEmpty() -> {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 40.dp).testTag(MergeDuplicatesTags.LOADING),
                        contentAlignment = Alignment.Center,
                    ) { MintSpinner() }
                }

                else -> {
                    Header(state, onEvent)
                    Column(Modifier.testTag(MergeDuplicatesTags.LIST)) {
                        for (group in state.groups) key(group.key) { GroupBlock(group, onEvent) }
                    }
                    MergeButton(state) { confirm = true }
                }
            }
        }
        if (confirm) {
            val count = state.titlesToMerge
            MintDialog(
                pluralStringResource(Res.plurals.merge_confirm_title, count, count),
                { confirm = false },
                message = stringResource(Res.string.merge_confirm_message),
                animate = animate,
            ) {
                MintTextAction(
                    stringResource(Res.string.merge_cancel),
                    { confirm = false },
                    Modifier.testTag(MergeDuplicatesTags.CANCEL),
                    tone = MintTone.Dim,
                )
                MintTextAction(
                    stringResource(Res.string.merge_confirm_ok),
                    {
                        confirm = false
                        onEvent(MergeDuplicatesEvent.Merge)
                    },
                    Modifier.testTag(MergeDuplicatesTags.CONFIRM),
                    tone = MintTone.Accent,
                )
            }
        }
    }
}

@Composable
private fun Header(
    state: MergeDuplicatesUiState,
    onEvent: (MergeDuplicatesEvent) -> Unit,
) {
    MintBody(stringResource(Res.string.merge_intro), color = MintColors.Dim)
    state.merged?.let {
        MintBody(
            pluralStringResource(Res.plurals.merge_done, it.titles, it.titles),
            Modifier.testTag(MergeDuplicatesTags.RESULT),
            MintColors.Bone,
        )
    }
    state.restored?.let {
        MintBody(pluralStringResource(Res.plurals.merge_restored, it, it), Modifier.testTag(MergeDuplicatesTags.RESULT), MintColors.Bone)
    }
    state.undoable?.let { last ->
        MintTextAction(
            pluralStringResource(Res.plurals.merge_undo, last.titles, last.titles),
            { onEvent(MergeDuplicatesEvent.Undo) },
            Modifier.testTag(MergeDuplicatesTags.UNDO),
            tone = MintTone.Accent,
            enabled = !state.isBusy,
        )
    }
    if (state.groups.isEmpty()) {
        Column(Modifier.testTag(MergeDuplicatesTags.EMPTY)) {
            MintSection(stringResource(Res.string.merge_empty_title))
            MintBody(stringResource(Res.string.merge_empty_body), color = MintColors.Dim)
        }
        return
    }
    MintSection(pluralStringResource(Res.plurals.merge_found, state.groups.size, state.groups.size))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MintTextAction(
            stringResource(Res.string.merge_select_all),
            { onEvent(MergeDuplicatesEvent.SetAll(true)) },
            Modifier.testTag(MergeDuplicatesTags.SELECT_ALL),
            tone = MintTone.Accent,
        )
        MintTextAction(
            stringResource(Res.string.merge_select_none),
            { onEvent(MergeDuplicatesEvent.SetAll(false)) },
            Modifier.testTag(MergeDuplicatesTags.SELECT_NONE),
            tone = MintTone.Accent,
        )
    }
}

/** One book held more than once: the title kept with the group's switch, and each title that would go into it with its tick. */
@Composable
private fun GroupBlock(
    group: MergeDuplicateGroup,
    onEvent: (MergeDuplicatesEvent) -> Unit,
) {
    val switchLabel = stringResource(if (group.included) Res.string.merge_group_on else Res.string.merge_group_off)
    Column(Modifier.fillMaxWidth().testTag(MergeDuplicatesTags.group(group.key))) {
        Hairline()
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(group.included, role = Role.Switch) { onEvent(MergeDuplicatesEvent.ToggleGroup(group.key)) }
                .semantics { contentDescription = switchLabel }
                .testTag(MergeDuplicatesTags.groupSwitch(group.key))
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TitleRow(group.keeper, kept = true, Modifier.weight(1f))
            MintSwitch(group.included)
        }
        for (other in group.others) {
            val on = group.included && other.included
            val label = stringResource(if (on) Res.string.merge_title_on else Res.string.merge_title_off)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp)
                    .toggleable(on, enabled = group.included, role = Role.Checkbox) { onEvent(MergeDuplicatesEvent.ToggleTitle(other.key)) }
                    .semantics { contentDescription = label }
                    .testTag(MergeDuplicatesTags.title(other.key))
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TitleRow(other, kept = false, Modifier.weight(1f))
                MintCheck(on)
            }
        }
    }
}

@Composable
private fun TitleRow(
    title: MergeDuplicateTitle,
    kept: Boolean,
    modifier: Modifier,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val sourceId = seriesOfLibraryKey(title.key)?.sourceId.orEmpty()
    val ref = title.coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = title.coverHeaders) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) {
            cover(ref, false, Modifier.fillMaxSize())
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                title.title,
                style = MintType.title(fonts).copy(color = MintColors.Bone),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val source = if (title.local) stringResource(Res.string.merge_local) else title.sourceLabel
            val detail =
                buildList {
                    if (kept) add(stringResource(Res.string.merge_kept))
                    add(source)
                    if (title.readCount > 0) add(pluralStringResource(Res.plurals.merge_read, title.readCount, title.readCount))
                }.joinToString(" · ")
            MonoLabel(detail, color = if (kept) MintColors.Body else MintColors.Dim, maxLines = 2)
        }
    }
}

@Composable
private fun MergeButton(
    state: MergeDuplicatesUiState,
    onClick: () -> Unit,
) {
    val count = state.titlesToMerge
    Box(Modifier.padding(top = 18.dp).testTag(MergeDuplicatesTags.MERGE)) {
        when {
            state.phase == MergeDuplicatesPhase.Merging -> MonoLabel(stringResource(Res.string.merge_merging))
            count > 0 && !state.isBusy -> MintButton(pluralStringResource(Res.plurals.merge_merge, count, count), onClick)
            else -> MonoLabel(stringResource(Res.string.merge_merge_none))
        }
    }
}
