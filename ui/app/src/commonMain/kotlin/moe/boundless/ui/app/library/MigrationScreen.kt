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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.migration.MigrationMatching
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.MigrationStatus
import moe.boundless.feature.library.migration.MigrationEvent
import moe.boundless.feature.library.migration.MigrationPhase
import moe.boundless.feature.library.migration.MigrationRow
import moe.boundless.feature.library.migration.MigrationUiState
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.migration_cancel
import moe.boundless.ui.app.resources.migration_carry_item_cover
import moe.boundless.ui.app.resources.migration_carry_item_history
import moe.boundless.ui.app.resources.migration_carry_item_progress
import moe.boundless.ui.app.resources.migration_carry_item_trackers
import moe.boundless.ui.app.resources.migration_chapters
import moe.boundless.ui.app.resources.migration_checked_all
import moe.boundless.ui.app.resources.migration_checking
import moe.boundless.ui.app.resources.migration_confirm_carry
import moe.boundless.ui.app.resources.migration_confirm_message
import moe.boundless.ui.app.resources.migration_confirm_move
import moe.boundless.ui.app.resources.migration_confirm_needs_connection
import moe.boundless.ui.app.resources.migration_confirm_title
import moe.boundless.ui.app.resources.migration_could_not_search
import moe.boundless.ui.app.resources.migration_dismiss
import moe.boundless.ui.app.resources.migration_done_ok
import moe.boundless.ui.app.resources.migration_empty_checking
import moe.boundless.ui.app.resources.migration_empty_found
import moe.boundless.ui.app.resources.migration_empty_found_body
import moe.boundless.ui.app.resources.migration_empty_not_found
import moe.boundless.ui.app.resources.migration_empty_not_found_body
import moe.boundless.ui.app.resources.migration_empty_review
import moe.boundless.ui.app.resources.migration_empty_review_body
import moe.boundless.ui.app.resources.migration_excluded
import moe.boundless.ui.app.resources.migration_failed
import moe.boundless.ui.app.resources.migration_found_as
import moe.boundless.ui.app.resources.migration_included
import moe.boundless.ui.app.resources.migration_leave_confirm
import moe.boundless.ui.app.resources.migration_leave_message
import moe.boundless.ui.app.resources.migration_leave_title
import moe.boundless.ui.app.resources.migration_move
import moe.boundless.ui.app.resources.migration_move_none
import moe.boundless.ui.app.resources.migration_moving
import moe.boundless.ui.app.resources.migration_no_match
import moe.boundless.ui.app.resources.migration_nothing
import moe.boundless.ui.app.resources.migration_percent
import moe.boundless.ui.app.resources.migration_stop
import moe.boundless.ui.app.resources.migration_stopped
import moe.boundless.ui.app.resources.migration_tab_found
import moe.boundless.ui.app.resources.migration_tab_not_found
import moe.boundless.ui.app.resources.migration_tab_review
import moe.boundless.ui.app.resources.migration_title
import moe.boundless.ui.app.resources.migration_to
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Cross
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintCheck
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The three lists of the migration page. */
internal enum class MigrationTab { Found, Review, NotFound }

/** Test tags of the migration page, shared by every platform's tests. */
public object MigrationTags {
    public const val SCREEN: String = "migration_screen"
    public const val STOP: String = "migration_stop"
    public const val PROGRESS: String = "migration_progress"
    public const val LIST: String = "migration_list"
    public const val MOVE: String = "migration_move"
    public const val CONFIRM: String = "migration_confirm"
    public const val CONFIRM_CANCEL: String = "migration_confirm_cancel"
    public const val LEAVE_CONFIRM: String = "migration_leave_confirm"
    public const val LEAVE_CANCEL: String = "migration_leave_cancel"
    public const val DONE: String = "migration_done"
    public const val FAILED: String = "migration_failed"

    public fun tab(name: String): String = "migration_tab_$name"

    public fun row(key: String): String = "migration_row_$key"

    public fun include(key: String): String = "migration_include_$key"

    public fun dismiss(key: String): String = "migration_dismiss_$key"
}

/**
 * The migration page in Mint: it searches the target source for each chosen title, sorts the results into Found, Review and Not
 * Found, and moves the ones the reader keeps. Leaving while the search runs asks first; while titles move there is no way out.
 * [onBack] leaves the page, and the system back is asked the same through [LocalBackHandler].
 */
@Composable
public fun MigrationScreen(
    state: MigrationUiState,
    onEvent: (MigrationEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var tab by rememberSaveable { mutableStateOf(MigrationTab.Found) }
    var confirmMove by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val searching = state.phase == MigrationPhase.Searching
    val leave: () -> Unit = { if (searching) confirmLeave = true else onBack?.invoke() }
    LocalBackHandler.current(state.isBusy) { if (searching) confirmLeave = true }
    Box(modifier.fillMaxSize().testTag(MigrationTags.SCREEN)) {
        MintSettingsPage(
            stringResource(Res.string.migration_title),
            if (state.phase == MigrationPhase.Committing) null else leave,
            Modifier,
            contentPadding,
            animate,
        ) {
            Header(state, onEvent)
            if (state.phase == MigrationPhase.Failed) {
                MintBody(
                    state.error ?: stringResource(Res.string.migration_failed),
                    Modifier.testTag(MigrationTags.FAILED),
                    MintColors.Error,
                )
            } else {
                Tabs(state, tab) { tab = it }
                RowList(state, tab, onEvent)
            }
            MoveButton(state) { confirmMove = true }
        }
        if (confirmMove) {
            ConfirmMove(
                state.includedCount,
                state.targetName,
                state.options,
                animate,
                onConfirm = {
                    confirmMove = false
                    onEvent(MigrationEvent.Move)
                },
                onDismiss = { confirmMove = false },
            )
        }
        if (confirmLeave) {
            MintDialog(
                stringResource(Res.string.migration_leave_title),
                { confirmLeave = false },
                message = stringResource(Res.string.migration_leave_message),
                animate = animate,
            ) {
                MintTextAction(
                    stringResource(Res.string.migration_cancel),
                    { confirmLeave = false },
                    Modifier.testTag(MigrationTags.LEAVE_CANCEL),
                    tone = MintTone.Dim,
                )
                MintTextAction(
                    stringResource(Res.string.migration_leave_confirm),
                    {
                        confirmLeave = false
                        onEvent(MigrationEvent.Stop)
                        onBack?.invoke()
                    },
                    Modifier.testTag(MigrationTags.LEAVE_CONFIRM),
                    tone = MintTone.Error,
                )
            }
        }
        if (state.phase == MigrationPhase.Done) {
            MintDialog(
                stringResource(Res.string.migration_title),
                { onBack?.invoke() },
                message = state.summary.orEmpty(),
                animate = animate,
            ) {
                MintTextAction(
                    stringResource(Res.string.migration_done_ok),
                    { onBack?.invoke() },
                    Modifier.testTag(MigrationTags.DONE),
                    tone = MintTone.Accent,
                )
            }
        }
    }
}

@Composable
private fun Header(
    state: MigrationUiState,
    onEvent: (MigrationEvent) -> Unit,
) {
    MintBody(stringResource(Res.string.migration_to, state.targetName), color = MintColors.Dim)
    MintProgressBar(
        if (state.total == 0) 0f else state.processed.toFloat() / state.total,
        Modifier.padding(vertical = 8.dp).testTag(MigrationTags.PROGRESS),
    )
    MintBody(
        when {
            state.total == 0 -> stringResource(Res.string.migration_nothing)
            state.phase == MigrationPhase.Searching -> stringResource(Res.string.migration_checking, state.processed, state.total)
            state.phase == MigrationPhase.Stopped -> stringResource(Res.string.migration_stopped, state.processed, state.total)
            else -> pluralStringResource(Res.plurals.migration_checked_all, state.total, state.total)
        },
        color = MintColors.Dim,
    )
    if (state.phase == MigrationPhase.Searching) {
        MintTextAction(
            stringResource(Res.string.migration_stop),
            { onEvent(MigrationEvent.Stop) },
            Modifier.testTag(MigrationTags.STOP),
            tone = MintTone.Error,
        )
    }
}

@Composable
private fun Tabs(
    state: MigrationUiState,
    tab: MigrationTab,
    onSelect: (MigrationTab) -> Unit,
) {
    val found = stringResource(Res.string.migration_tab_found, state.found.size)
    val review = stringResource(Res.string.migration_tab_review, state.review.size)
    val notFound = stringResource(Res.string.migration_tab_not_found, state.notFound.size)
    MonoTabs(
        MigrationTab.entries,
        tab,
        label = {
            when (it) {
                MigrationTab.Found -> found
                MigrationTab.Review -> review
                MigrationTab.NotFound -> notFound
            }
        },
        onSelect = onSelect,
        modifier = Modifier.padding(top = 14.dp),
        scrollable = true,
        tabModifier = {
            Modifier.testTag(
                MigrationTags.tab(
                    when (it) {
                        MigrationTab.Found -> "found"
                        MigrationTab.Review -> "review"
                        MigrationTab.NotFound -> "not_found"
                    },
                ),
            )
        },
    )
}

@Composable
private fun RowList(
    state: MigrationUiState,
    tab: MigrationTab,
    onEvent: (MigrationEvent) -> Unit,
) {
    val rows =
        when (tab) {
            MigrationTab.Found -> state.found
            MigrationTab.Review -> state.review
            MigrationTab.NotFound -> state.notFound
        }
    if (rows.isEmpty()) {
        val (title, body) =
            when (tab) {
                MigrationTab.Found -> Res.string.migration_empty_found to Res.string.migration_empty_found_body
                MigrationTab.Review -> Res.string.migration_empty_review to Res.string.migration_empty_review_body
                MigrationTab.NotFound -> Res.string.migration_empty_not_found to Res.string.migration_empty_not_found_body
            }
        MintSection(stringResource(if (state.phase == MigrationPhase.Searching) Res.string.migration_empty_checking else title))
        MintBody(stringResource(body, state.targetName), color = MintColors.Dim)
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag(MigrationTags.LIST)) {
        for (row in rows) key(row.key) { RowItem(row, onEvent) }
    }
}

@Composable
private fun RowItem(
    row: MigrationRow,
    onEvent: (MigrationEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val tone =
        when (row.status) {
            MigrationStatus.Found -> MintColors.Bone
            MigrationStatus.Review -> MintColors.Body
            MigrationStatus.NotFound -> MintColors.Error
            MigrationStatus.Searching -> MintColors.Dim
        }
    val canInclude = row.status != MigrationStatus.NotFound && row.matchTitle != null
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(MigrationTags.row(row.key)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Cover(row.coverUrl, row.series.sourceId, row.coverHeaders)
        Arrow(MintColors.Dim, Modifier.size(14.dp))
        Cover(row.matchCoverUrl, row.series.sourceId, row.matchCoverHeaders)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                row.title,
                style = MintType.label(fonts).copy(color = MintColors.Dim, textDecoration = TextDecoration.LineThrough),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                row.matchTitle ?: stringResource(Res.string.migration_no_match),
                style = MintType.title(fonts).copy(color = MintColors.Bone),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            detailOf(row)?.let { MonoLabel(it, color = tone, maxLines = 2) }
            if (row.failed) MonoLabel(stringResource(Res.string.migration_could_not_search), color = MintColors.Error)
        }
        if (canInclude) {
            MintMarkButton(
                stringResource(if (row.included) Res.string.migration_included else Res.string.migration_excluded),
                { onEvent(MigrationEvent.Toggle(row.key)) },
                Modifier.testTag(MigrationTags.include(row.key)),
            ) { MintCheck(row.included) }
        }
        MintMarkButton(
            stringResource(Res.string.migration_dismiss),
            { onEvent(MigrationEvent.Dismiss(row.key)) },
            Modifier.testTag(MigrationTags.dismiss(row.key)),
        ) { Cross(MintColors.Dim, Modifier.size(14.dp)) }
    }
}

@Composable
private fun detailOf(row: MigrationRow): String? {
    if (row.matchTitle == null) return null
    val parts = ArrayList<String>(3)
    parts += stringResource(Res.string.migration_percent, MigrationMatching.percent(row.score))
    row.matchChapters?.let { parts += pluralStringResource(Res.plurals.migration_chapters, it, it) }
    row.deepQuery?.let { parts += stringResource(Res.string.migration_found_as, it) }
    return parts.joinToString(" · ")
}

@Composable
private fun Cover(
    url: String?,
    sourceId: String,
    headers: Map<String, String>?,
) {
    val cover = LocalCover.current
    val ref = url?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) }
    Box(Modifier.width(40.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { cover(ref, false, Modifier.fillMaxSize()) }
}

@Composable
private fun MoveButton(
    state: MigrationUiState,
    onClick: () -> Unit,
) {
    val committing = state.phase == MigrationPhase.Committing
    val count = state.includedCount
    val enabled = count > 0 && !committing && state.phase != MigrationPhase.Failed && state.phase != MigrationPhase.Done
    Box(Modifier.padding(top = 18.dp).testTag(MigrationTags.MOVE)) {
        when {
            committing -> MonoLabel(stringResource(Res.string.migration_moving, state.committed, count))
            enabled -> MintButton(pluralStringResource(Res.plurals.migration_move, count, count), onClick)
            else -> MonoLabel(stringResource(Res.string.migration_move_none))
        }
    }
}

@Composable
private fun ConfirmMove(
    count: Int,
    targetName: String,
    options: MigrationOptions,
    animate: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val carried =
        listOfNotNull(
            stringResource(Res.string.migration_carry_item_progress).takeIf { options.carryReadProgress },
            stringResource(Res.string.migration_carry_item_history).takeIf { options.carryHistory },
            stringResource(Res.string.migration_carry_item_trackers).takeIf { options.carryTrackerLinks },
            stringResource(Res.string.migration_carry_item_cover).takeIf { options.carryCustomCover },
        )
    val message =
        buildString {
            append(stringResource(Res.string.migration_confirm_message, targetName))
            if (carried.isNotEmpty()) append(' ').append(stringResource(Res.string.migration_confirm_carry, joinList(carried)))
            if (options.needsNewChapters) append(' ').append(stringResource(Res.string.migration_confirm_needs_connection))
        }
    MintDialog(pluralStringResource(Res.plurals.migration_confirm_title, count, count), onDismiss, message = message, animate = animate) {
        MintTextAction(
            stringResource(Res.string.migration_cancel),
            onDismiss,
            Modifier.testTag(MigrationTags.CONFIRM_CANCEL),
            tone = MintTone.Dim,
        )
        MintTextAction(
            stringResource(Res.string.migration_confirm_move),
            onConfirm,
            Modifier.testTag(MigrationTags.CONFIRM),
            tone = MintTone.Accent,
        )
    }
}

/** "a, b and c". */
internal fun joinList(items: List<String>): String =
    if (items.size < 2) items.joinToString("") else "${items.dropLast(1).joinToString(", ")} and ${items.last()}"
