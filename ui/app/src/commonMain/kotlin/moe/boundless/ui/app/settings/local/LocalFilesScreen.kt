package moe.boundless.ui.app.settings.local

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.feature.settings.local.ImportPhase
import moe.boundless.feature.settings.local.LocalFilesEvent
import moe.boundless.feature.settings.local.LocalFilesUiState
import moe.boundless.feature.settings.local.LocalTitleRow
import moe.boundless.feature.settings.local.folders.FolderHealth
import moe.boundless.feature.settings.local.folders.FolderPick
import moe.boundless.feature.settings.local.folders.FolderRow
import moe.boundless.feature.settings.local.folders.FolderScanStep
import moe.boundless.feature.settings.local.folders.FolderScanUi
import moe.boundless.feature.settings.local.folders.LibraryFoldersEvent
import moe.boundless.feature.settings.local.folders.LibraryFoldersUiState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.localfiles_add_to
import moe.boundless.ui.app.resources.localfiles_auto_scan
import moe.boundless.ui.app.resources.localfiles_auto_scan_note
import moe.boundless.ui.app.resources.localfiles_banner_failed
import moe.boundless.ui.app.resources.localfiles_banner_missing
import moe.boundless.ui.app.resources.localfiles_banner_reauth
import moe.boundless.ui.app.resources.localfiles_banner_unreadable
import moe.boundless.ui.app.resources.localfiles_chapters
import moe.boundless.ui.app.resources.localfiles_choice_existing
import moe.boundless.ui.app.resources.localfiles_choice_files
import moe.boundless.ui.app.resources.localfiles_choice_folder
import moe.boundless.ui.app.resources.localfiles_choice_import
import moe.boundless.ui.app.resources.localfiles_choice_more
import moe.boundless.ui.app.resources.localfiles_choice_name
import moe.boundless.ui.app.resources.localfiles_choice_new
import moe.boundless.ui.app.resources.localfiles_choice_separate
import moe.boundless.ui.app.resources.localfiles_days_ago
import moe.boundless.ui.app.resources.localfiles_delete_body
import moe.boundless.ui.app.resources.localfiles_delete_title
import moe.boundless.ui.app.resources.localfiles_detail
import moe.boundless.ui.app.resources.localfiles_details
import moe.boundless.ui.app.resources.localfiles_finishing
import moe.boundless.ui.app.resources.localfiles_folder_pick_failed
import moe.boundless.ui.app.resources.localfiles_folders
import moe.boundless.ui.app.resources.localfiles_folders_add
import moe.boundless.ui.app.resources.localfiles_folders_add_note
import moe.boundless.ui.app.resources.localfiles_folders_empty
import moe.boundless.ui.app.resources.localfiles_hours_ago
import moe.boundless.ui.app.resources.localfiles_import
import moe.boundless.ui.app.resources.localfiles_import_files
import moe.boundless.ui.app.resources.localfiles_import_files_note
import moe.boundless.ui.app.resources.localfiles_import_folder
import moe.boundless.ui.app.resources.localfiles_import_folder_note
import moe.boundless.ui.app.resources.localfiles_import_note
import moe.boundless.ui.app.resources.localfiles_imported
import moe.boundless.ui.app.resources.localfiles_importing
import moe.boundless.ui.app.resources.localfiles_just_now
import moe.boundless.ui.app.resources.localfiles_kind_comic
import moe.boundless.ui.app.resources.localfiles_kind_novel
import moe.boundless.ui.app.resources.localfiles_last_scan
import moe.boundless.ui.app.resources.localfiles_link_body
import moe.boundless.ui.app.resources.localfiles_link_confirm
import moe.boundless.ui.app.resources.localfiles_link_title
import moe.boundless.ui.app.resources.localfiles_listing
import moe.boundless.ui.app.resources.localfiles_locate
import moe.boundless.ui.app.resources.localfiles_minutes_ago
import moe.boundless.ui.app.resources.localfiles_missing
import moe.boundless.ui.app.resources.localfiles_no_space
import moe.boundless.ui.app.resources.localfiles_not_scanned
import moe.boundless.ui.app.resources.localfiles_opening
import moe.boundless.ui.app.resources.localfiles_pick_failed
import moe.boundless.ui.app.resources.localfiles_preparing
import moe.boundless.ui.app.resources.localfiles_reconnect
import moe.boundless.ui.app.resources.localfiles_remove
import moe.boundless.ui.app.resources.localfiles_remove_body
import moe.boundless.ui.app.resources.localfiles_remove_delete
import moe.boundless.ui.app.resources.localfiles_remove_keep
import moe.boundless.ui.app.resources.localfiles_remove_missing
import moe.boundless.ui.app.resources.localfiles_remove_missing_body
import moe.boundless.ui.app.resources.localfiles_remove_missing_title
import moe.boundless.ui.app.resources.localfiles_remove_title
import moe.boundless.ui.app.resources.localfiles_rename
import moe.boundless.ui.app.resources.localfiles_rename_title
import moe.boundless.ui.app.resources.localfiles_report
import moe.boundless.ui.app.resources.localfiles_rescan
import moe.boundless.ui.app.resources.localfiles_rescan_all
import moe.boundless.ui.app.resources.localfiles_restore_ignored
import moe.boundless.ui.app.resources.localfiles_result_failed_title
import moe.boundless.ui.app.resources.localfiles_result_open
import moe.boundless.ui.app.resources.localfiles_result_skipped
import moe.boundless.ui.app.resources.localfiles_result_title
import moe.boundless.ui.app.resources.localfiles_retry
import moe.boundless.ui.app.resources.localfiles_running
import moe.boundless.ui.app.resources.localfiles_scanned
import moe.boundless.ui.app.resources.localfiles_scanning_all
import moe.boundless.ui.app.resources.localfiles_storage
import moe.boundless.ui.app.resources.localfiles_storage_none
import moe.boundless.ui.app.resources.localfiles_storage_used
import moe.boundless.ui.app.resources.localfiles_title
import moe.boundless.ui.app.resources.localfiles_title_count
import moe.boundless.ui.app.resources.localfiles_titles
import moe.boundless.ui.app.resources.localfiles_titles_added
import moe.boundless.ui.app.resources.localfiles_titles_empty
import moe.boundless.ui.app.resources.localfiles_titles_empty_body
import moe.boundless.ui.app.resources.settings_cancel
import moe.boundless.ui.app.resources.settings_delete
import moe.boundless.ui.app.resources.settings_done
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** Test tags of the Local Files page. */
public object LocalFilesTags {
    public const val SCREEN: String = "localfiles_list"
    public const val IMPORT_FILES: String = "localfiles_import"
    public const val IMPORT_FOLDER: String = "localfiles_import_folder"
    public const val STORAGE: String = "localfiles_storage"

    public fun title(id: String): String = "localfiles_title_$id"
}

/** What the platform could not do with a pick: shown as a short notice the reader closes. */
public enum class LocalFilesNotice {
    PickFailed,
    NoSpace,
    FolderFailed,
}

/** A library folder the platform picker returned; [reconnectId] names the folder it replaces, or is null for a new one. */
public class LibraryFolderPick(
    public val pick: FolderPick,
    public val reconnectId: String?,
)

private val CoverShape = RoundedCornerShape(4.dp)

/**
 * The Local Files page in Mint: the import actions, the watched library folders, the imported titles with rename and delete, and
 * what they take on the device. The platform keeps its pickers: [onPickFiles], [onPickFolder] and [onPickLibraryFolder] ask for them
 * and the copies come back through the events; [preparing] covers the copy, [notice] says what a pick could not do,
 * [libraryPick] is a library folder the platform picked, and [onOpenSeries] and [onOpenStorage] push other pages.
 */
@Composable
public fun LocalFilesScreen(
    state: LocalFilesUiState,
    folders: LibraryFoldersUiState,
    onEvent: (LocalFilesEvent) -> Unit,
    onFolderEvent: (LibraryFoldersEvent) -> Unit,
    preparing: Boolean,
    notice: LocalFilesNotice?,
    onNoticeShown: () -> Unit,
    libraryPick: LibraryFolderPick?,
    onLibraryPickHandled: () -> Unit,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onPickLibraryFolder: (reconnectId: String?) -> Unit,
    onOpenSeries: (sourceId: String, mangaId: String) -> Unit,
    onOpenStorage: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var details by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    var deletingMissing by remember { mutableStateOf<String?>(null) }
    var linking by remember { mutableStateOf<LibraryFolderPick?>(null) }

    val nav = state.navRequest
    LaunchedEffect(nav?.id) {
        if (nav != null) {
            onOpenSeries(nav.destination.sourceId, nav.destination.mangaId)
            onEvent(LocalFilesEvent.NavHandled(nav.id))
        }
    }
    LaunchedEffect(libraryPick) {
        val picked = libraryPick ?: return@LaunchedEffect
        val target = picked.reconnectId
        when {
            target == null -> onFolderEvent(LibraryFoldersEvent.Add(picked.pick))
            folders.folders.firstOrNull { it.id == target }?.let { it.identityKey != picked.pick.identityKey } == true -> linking = picked
            else -> onFolderEvent(LibraryFoldersEvent.Reconnect(target, picked.pick))
        }
        onLibraryPickHandled()
    }

    // Nothing new is picked while an import runs or picked files are still being copied in.
    val idle = state.phase !is ImportPhase.Running && !preparing
    Box(modifier.fillMaxSize().testTag(LocalFilesTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.localfiles_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintSection(stringResource(Res.string.localfiles_import))
            MintActionRow(
                stringResource(Res.string.localfiles_import_files),
                { if (idle) onPickFiles() },
                Modifier.testTag(LocalFilesTags.IMPORT_FILES),
                trailing = "+",
                note = stringResource(Res.string.localfiles_import_files_note),
            )
            MintActionRow(
                stringResource(Res.string.localfiles_import_folder),
                { if (idle) onPickFolder() },
                Modifier.testTag(LocalFilesTags.IMPORT_FOLDER),
                trailing = "+",
                note = stringResource(Res.string.localfiles_import_folder_note),
            )
            MintBody(stringResource(Res.string.localfiles_import_note), Modifier.padding(top = 6.dp), color = MintColors.Dim)

            if (folders.supported) {
                LibraryFolders(folders, onFolderEvent, onPickLibraryFolder, { details = it })
            }

            MintSection(stringResource(Res.string.localfiles_titles))
            if (state.titles.isEmpty()) {
                MintBody(stringResource(Res.string.localfiles_titles_empty), color = MintColors.Bone)
                MintBody(stringResource(Res.string.localfiles_titles_empty_body), color = MintColors.Dim)
            } else {
                for (row in state.titles) {
                    TitleRow(row, onOpen = {
                        onEvent(LocalFilesEvent.Open(row.id))
                    }, onRename = { onEvent(LocalFilesEvent.AskRename(row.id)) }, onDelete = { onEvent(LocalFilesEvent.AskDelete(row.id)) })
                }
            }

            MintSection(stringResource(Res.string.localfiles_storage))
            MintActionRow(
                stringResource(Res.string.localfiles_storage_used),
                onOpenStorage,
                Modifier.testTag(LocalFilesTags.STORAGE),
                trailing = "→",
                note =
                    if (state.totalBytes == 0L) {
                        stringResource(Res.string.localfiles_storage_none)
                    } else {
                        PageTransfer.size(state.totalBytes)
                    },
            )
        }
        val folderMessage = folders.message
        val message = state.message ?: folderMessage
        MintToast(
            message?.id,
            message?.text,
            {
                val own = state.message
                if (own != null) {
                    onEvent(LocalFilesEvent.MessageShown(own.id))
                } else if (folderMessage != null) {
                    onFolderEvent(LibraryFoldersEvent.MessageShown(folderMessage.id))
                }
            },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = message?.isError == true,
        )
    }

    val phase = state.phase
    if (phase is ImportPhase.Choosing) ChoiceSheet(phase, onEvent, animate)
    if (phase is ImportPhase.Running) {
        MintDialog(
            stringResource(Res.string.localfiles_running, phase.done, phase.total),
            {},
            animate = animate,
            content = {
                MintProgressBar(
                    if (phase.total == 0) 0f else phase.done.toFloat() / phase.total,
                    Modifier.padding(top = 4.dp, bottom = 8.dp).testTag("localfiles_progress"),
                )
            },
            actions = {},
        )
    } else if (preparing) {
        MintDialog(
            stringResource(Res.string.localfiles_preparing),
            {},
            animate = animate,
            content = { Box(Modifier.padding(vertical = 8.dp)) { MintSpinner() } },
            actions = {},
        )
    }
    if (phase is ImportPhase.Finished) ResultDialog(phase, onEvent, animate)

    state.deleting?.let { row ->
        MintDialog(
            stringResource(Res.string.localfiles_delete_title, row.title),
            { onEvent(LocalFilesEvent.DismissDelete) },
            message = stringResource(Res.string.localfiles_delete_body),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { onEvent(LocalFilesEvent.DismissDelete) })
            MintTextAction(stringResource(Res.string.settings_delete), { onEvent(LocalFilesEvent.ConfirmDelete) }, tone = MintTone.Error)
        }
    }
    state.renaming?.let { row -> RenameDialog(row, onEvent, animate) }

    details?.let { id ->
        val row = folders.folders.firstOrNull { it.id == id }
        if (row == null) {
            details = null
        } else {
            FolderDetails(
                row,
                onFolderEvent,
                onClose = { details = null },
                onRemove = {
                    details = null
                    removing = id
                },
                onRemoveMissing = {
                    details = null
                    deletingMissing = id
                },
                animate = animate,
            )
        }
    }
    removing?.let { id ->
        val row = folders.folders.firstOrNull { it.id == id }
        if (row == null) {
            removing = null
        } else {
            MintSheet({ removing = null }, title = stringResource(Res.string.localfiles_remove), animate = animate, headerActions = {
                MintTextAction(stringResource(Res.string.settings_cancel), { removing = null })
            }) {
                MintBody(
                    stringResource(Res.string.localfiles_remove_title, row.name),
                    Modifier.padding(top = 12.dp),
                    color = MintColors.Bone,
                )
                MintBody(
                    stringResource(
                        Res.string.localfiles_remove_body,
                        pluralStringResource(Res.plurals.localfiles_title_count, row.titles, row.titles),
                    ),
                    color = MintColors.Dim,
                )
                MintActionRow(
                    stringResource(Res.string.localfiles_remove_keep),
                    {
                        onFolderEvent(LibraryFoldersEvent.Remove(row.id, deleteCopies = false))
                        removing = null
                    },
                )
                MintTextAction(
                    stringResource(Res.string.localfiles_remove_delete),
                    {
                        onFolderEvent(LibraryFoldersEvent.Remove(row.id, deleteCopies = true))
                        removing = null
                    },
                    tone = MintTone.Error,
                )
            }
        }
    }
    deletingMissing?.let { id ->
        MintDialog(
            stringResource(Res.string.localfiles_remove_missing_title),
            { deletingMissing = null },
            message = stringResource(Res.string.localfiles_remove_missing_body),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { deletingMissing = null })
            MintTextAction(
                stringResource(Res.string.settings_delete),
                {
                    onFolderEvent(LibraryFoldersEvent.RemoveMissing(id))
                    deletingMissing = null
                },
                tone = MintTone.Error,
            )
        }
    }
    linking?.let { link ->
        val name =
            folders.folders
                .firstOrNull { it.id == link.reconnectId }
                ?.name
                .orEmpty()
        MintDialog(
            stringResource(Res.string.localfiles_link_title),
            { linking = null },
            message = stringResource(Res.string.localfiles_link_body, name),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { linking = null })
            MintTextAction(
                stringResource(Res.string.localfiles_link_confirm),
                {
                    link.reconnectId?.let { onFolderEvent(LibraryFoldersEvent.Reconnect(it, link.pick)) }
                    linking = null
                },
                tone = MintTone.Accent,
            )
        }
    }
    notice?.let {
        MintDialog(
            stringResource(
                when (it) {
                    LocalFilesNotice.PickFailed -> Res.string.localfiles_pick_failed
                    LocalFilesNotice.NoSpace -> Res.string.localfiles_no_space
                    LocalFilesNotice.FolderFailed -> Res.string.localfiles_folder_pick_failed
                },
            ),
            onNoticeShown,
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_done), onNoticeShown, tone = MintTone.Accent)
        }
    }
}

@Composable
private fun TitleRow(
    row: LocalTitleRow,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val kind = stringResource(if (row.isNovel) Res.string.localfiles_kind_novel else Res.string.localfiles_kind_comic)
    val detail =
        stringResource(
            Res.string.localfiles_detail,
            pluralStringResource(Res.plurals.localfiles_chapters, row.chapterCount, row.chapterCount),
            kind,
        )
    Column(Modifier.fillMaxWidth().testTag(LocalFilesTags.title(row.id))) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(row.coverUrl?.let { ImageRef(url = it, sourceId = "local") }, false, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(
                    row.title,
                    style = MintType.title(fonts).copy(color = MintColors.Bone),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val author = row.author
                if (!author.isNullOrEmpty()) {
                    BasicText(
                        author,
                        style = MintType.label(fonts),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicText(detail, style = MintType.label(fonts))
            }
        }
        Row(Modifier.padding(start = 70.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MintTextAction(
                stringResource(Res.string.localfiles_rename),
                onRename,
                Modifier.testTag("localfiles_rename_${row.id}"),
                tone = MintTone.Dim,
            )
            MintTextAction(
                stringResource(Res.string.settings_delete),
                onDelete,
                Modifier.testTag("localfiles_delete_${row.id}"),
                tone = MintTone.Error,
            )
        }
        Hairline()
    }
}

@Composable
private fun LibraryFolders(
    folders: LibraryFoldersUiState,
    onEvent: (LibraryFoldersEvent) -> Unit,
    onPick: (String?) -> Unit,
    onDetails: (String) -> Unit,
) {
    MintSection(stringResource(Res.string.localfiles_folders))
    for (folder in folders.folders) {
        MintActionRow(
            folder.name,
            { onDetails(folder.id) },
            Modifier.testTag("folders_row_${folder.id}"),
            trailing = "→",
            note = summary(folder),
        )
        val scan = folder.scan
        if (scan != null) {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val fraction = scan.fraction
                if (fraction != null) MintProgressBar(fraction) else MintSpinner()
                MonoLabel(progressText(scan), color = MintColors.Dim)
            }
        } else {
            val banner = banner(folder)
            if (banner != null) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    MintBody(banner, color = if (folder.health == FolderHealth.Unreadable) MintColors.ErrorInk else MintColors.Body)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        when (folder.health) {
                            FolderHealth.NeedsReauth -> {
                                MintTextAction(
                                    stringResource(Res.string.localfiles_reconnect),
                                    { onPick(folder.id) },
                                    tone = MintTone.Accent,
                                )
                            }

                            FolderHealth.Missing -> {
                                MintTextAction(
                                    stringResource(Res.string.localfiles_retry),
                                    { onEvent(LibraryFoldersEvent.Rescan(folder.id)) },
                                    tone = MintTone.Accent,
                                )
                                MintTextAction(stringResource(Res.string.localfiles_locate), { onPick(folder.id) }, tone = MintTone.Accent)
                            }

                            FolderHealth.Unreadable -> {
                                MintTextAction(
                                    stringResource(Res.string.localfiles_retry),
                                    { onEvent(LibraryFoldersEvent.Rescan(folder.id)) },
                                    tone = MintTone.Accent,
                                )
                            }

                            FolderHealth.Ok -> {}
                        }
                    }
                }
            }
        }
    }
    MintActionRow(
        stringResource(Res.string.localfiles_folders_add),
        { onPick(null) },
        Modifier.testTag("folders_add"),
        trailing = "+",
        note = stringResource(Res.string.localfiles_folders_add_note),
    )
    if (folders.folders.isEmpty()) {
        MintBody(stringResource(Res.string.localfiles_folders_empty), color = MintColors.Dim)
    } else {
        MintTextAction(
            stringResource(if (folders.scanningAny) Res.string.localfiles_scanning_all else Res.string.localfiles_rescan_all),
            { onEvent(LibraryFoldersEvent.RescanAll) },
            Modifier.testTag("folders_rescan_all"),
            enabled = !folders.scanningAny,
        )
    }
}

@Composable
private fun summary(folder: FolderRow): String {
    val parts = mutableListOf(folder.displayPath)
    parts += pluralStringResource(Res.plurals.localfiles_title_count, folder.titles, folder.titles)
    parts += pluralStringResource(Res.plurals.localfiles_chapters, folder.chapters, folder.chapters)
    if (folder.missingChapters > 0) parts += stringResource(Res.string.localfiles_missing, folder.missingChapters)
    val last = folder.lastScanAtEpochMillis
    parts +=
        if (last !=
            null
        ) {
            stringResource(Res.string.localfiles_scanned, relative(last))
        } else {
            stringResource(Res.string.localfiles_not_scanned)
        }
    return parts.joinToString(" · ")
}

@Composable
private fun progressText(scan: FolderScanUi): String =
    when (scan.step) {
        FolderScanStep.Opening -> stringResource(Res.string.localfiles_opening)
        FolderScanStep.Listing -> stringResource(Res.string.localfiles_listing)
        FolderScanStep.Importing -> stringResource(Res.string.localfiles_importing, scan.done, scan.total)
        FolderScanStep.Finishing -> stringResource(Res.string.localfiles_finishing)
    }

@Composable
private fun banner(folder: FolderRow): String? =
    when (folder.health) {
        FolderHealth.NeedsReauth -> stringResource(Res.string.localfiles_banner_reauth)
        FolderHealth.Missing -> stringResource(Res.string.localfiles_banner_missing)
        FolderHealth.Unreadable -> folder.lastError ?: stringResource(Res.string.localfiles_banner_unreadable)
        FolderHealth.Ok -> if (folder.failedFiles > 0) stringResource(Res.string.localfiles_banner_failed, folder.failedFiles) else null
    }

/** How long ago [millis] was, in words. */
@Composable
private fun relative(millis: Long): String {
    val minutes = ((Clock.System.now().toEpochMilliseconds() - millis) / 60_000L).coerceAtLeast(0L).toInt()
    return when {
        minutes < 1 -> stringResource(Res.string.localfiles_just_now)
        minutes < 60 -> pluralStringResource(Res.plurals.localfiles_minutes_ago, minutes, minutes)
        minutes < 60 * 24 -> (minutes / 60).let { pluralStringResource(Res.plurals.localfiles_hours_ago, it, it) }
        else -> (minutes / (60 * 24)).let { pluralStringResource(Res.plurals.localfiles_days_ago, it, it) }
    }
}

/** A folder's details: where it is, whether it scans by itself, what the last scan did and what can be cleaned up. */
@Composable
private fun FolderDetails(
    row: FolderRow,
    onEvent: (LibraryFoldersEvent) -> Unit,
    onClose: () -> Unit,
    onRemove: () -> Unit,
    onRemoveMissing: () -> Unit,
    animate: Boolean,
) {
    MintSheet(onClose, title = row.name, doneLabel = stringResource(Res.string.settings_done), animate = animate) {
        MintBody(row.displayPath, Modifier.padding(top = 12.dp), color = MintColors.Dim)
        MintToggleRow(
            stringResource(Res.string.localfiles_auto_scan),
            row.autoScan,
            { onEvent(LibraryFoldersEvent.SetAutoScan(row.id, it)) },
            Modifier.testTag("folders_auto_scan"),
            note = stringResource(Res.string.localfiles_auto_scan_note),
        )
        val report = row.report
        if (report != null) {
            MintBody(stringResource(Res.string.localfiles_last_scan, relative(report.atEpochMillis)), color = MintColors.Bone)
            MintBody(
                stringResource(Res.string.localfiles_report, report.added, report.updated, report.missing, report.restored, report.failed),
                color = MintColors.Dim,
            )
            for (message in report.messages) MintBody(message, color = MintColors.ErrorInk)
        } else {
            MintBody(stringResource(Res.string.localfiles_not_scanned), color = MintColors.Dim)
        }
        MintActionRow(
            stringResource(Res.string.localfiles_rescan),
            { onEvent(LibraryFoldersEvent.Rescan(row.id)) },
            enabled = row.scan == null,
        )
        if (row.missingChapters > 0) MintActionRow(stringResource(Res.string.localfiles_remove_missing), onRemoveMissing)
        if (row.ignoredTitles > 0) {
            MintActionRow(
                stringResource(Res.string.localfiles_restore_ignored),
                {
                    onEvent(LibraryFoldersEvent.RestoreIgnored(row.id))
                    onClose()
                },
            )
        }
        MintTextAction(stringResource(Res.string.localfiles_remove), onRemove, tone = MintTone.Error)
    }
}

/** Where the picked files go: a new title, named here, or a title the reader has. */
@Composable
private fun ChoiceSheet(
    phase: ImportPhase.Choosing,
    onEvent: (LocalFilesEvent) -> Unit,
    animate: Boolean,
) {
    var name by remember(phase.suggestedTitle) { mutableStateOf(phase.suggestedTitle) }
    val count = phase.fileNames.size
    val canImport = phase.separateBooks || name.isNotBlank()
    MintSheet(
        { onEvent(LocalFilesEvent.DismissChoice) },
        title =
            if (phase.isFolder) {
                stringResource(
                    Res.string.localfiles_choice_folder,
                    count,
                )
            } else {
                stringResource(Res.string.localfiles_choice_files, count)
            },
        animate = animate,
        headerActions = { MintTextAction(stringResource(Res.string.settings_cancel), { onEvent(LocalFilesEvent.DismissChoice) }) },
    ) {
        Column(Modifier.padding(top = 12.dp).testTag("localfiles_choice")) {
            for (file in phase.fileNames.take(5)) MintBody(file, color = MintColors.Dim)
            if (count > 5) MintBody(stringResource(Res.string.localfiles_choice_more, count - 5), color = MintColors.Dim)
        }
        if (phase.separateBooks) {
            // Each book is a title named by the book, so there is nothing to type.
            MintBody(stringResource(Res.string.localfiles_choice_separate), Modifier.padding(top = 12.dp).testTag("localfiles_separate"))
        } else {
            MintTextField(
                name,
                { name = it },
                Modifier.padding(top = 12.dp),
                label = stringResource(Res.string.localfiles_choice_name),
                fieldModifier = Modifier.testTag("localfiles_name"),
            )
        }
        Spacer(Modifier.height(14.dp))
        val importLabel = stringResource(if (phase.separateBooks) Res.string.localfiles_choice_import else Res.string.localfiles_choice_new)
        if (canImport) {
            MintButton(importLabel, { onEvent(LocalFilesEvent.ImportAsNew(name)) }, Modifier.testTag("localfiles_import_new"))
        } else {
            MintActionRow(importLabel, {}, enabled = false)
        }
        if (phase.existing.isNotEmpty()) {
            MintSection(stringResource(Res.string.localfiles_choice_existing))
            for (row in phase.existing) {
                MintActionRow(
                    stringResource(Res.string.localfiles_add_to, row.title),
                    { onEvent(LocalFilesEvent.ImportInto(row.id)) },
                    Modifier.testTag("localfiles_into_${row.id}"),
                )
            }
        }
    }
}

@Composable
private fun ResultDialog(
    finished: ImportPhase.Finished,
    onEvent: (LocalFilesEvent) -> Unit,
    animate: Boolean,
) {
    val failure = finished.failure
    val lines = mutableListOf<String>()
    if (failure != null) {
        lines += failure
    } else {
        lines += stringResource(Res.string.localfiles_imported, finished.imported)
        if (finished.titles > 1) lines += stringResource(Res.string.localfiles_titles_added, finished.titles)
        if (finished.skipped.isNotEmpty()) {
            lines += ""
            lines += stringResource(Res.string.localfiles_result_skipped)
            for (skipped in finished.skipped) lines += "${skipped.name}: ${skipped.reason}"
        }
    }
    val seriesId = finished.seriesId
    MintDialog(
        stringResource(if (failure == null) Res.string.localfiles_result_title else Res.string.localfiles_result_failed_title),
        { onEvent(LocalFilesEvent.DismissResult) },
        message = lines.joinToString("\n"),
        animate = animate,
    ) {
        if (seriesId != null) {
            MintTextAction(
                stringResource(Res.string.localfiles_result_open),
                {
                    onEvent(LocalFilesEvent.Open(seriesId))
                    onEvent(LocalFilesEvent.DismissResult)
                },
            )
        }
        MintTextAction(stringResource(Res.string.settings_done), { onEvent(LocalFilesEvent.DismissResult) }, tone = MintTone.Accent)
    }
}

@Composable
private fun RenameDialog(
    row: LocalTitleRow,
    onEvent: (LocalFilesEvent) -> Unit,
    animate: Boolean,
) {
    var name by remember(row.id) { mutableStateOf(row.title) }
    MintDialog(
        stringResource(Res.string.localfiles_rename_title),
        { onEvent(LocalFilesEvent.DismissRename) },
        animate = animate,
        content = {
            MintTextField(
                name,
                { name = it },
                label = stringResource(Res.string.localfiles_choice_name),
                fieldModifier = Modifier.testTag("localfiles_rename_field"),
            )
        },
    ) {
        MintTextAction(stringResource(Res.string.settings_cancel), { onEvent(LocalFilesEvent.DismissRename) })
        MintTextAction(
            stringResource(Res.string.localfiles_rename),
            { onEvent(LocalFilesEvent.Rename(name)) },
            Modifier.testTag("localfiles_rename_confirm"),
            tone = MintTone.Accent,
            enabled = name.isNotBlank(),
        )
    }
}
