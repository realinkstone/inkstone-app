package moe.boundless.ui.app.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.feature.downloads.screen.DownloadsEvent
import moe.boundless.feature.downloads.screen.DownloadsPending
import moe.boundless.feature.downloads.screen.DownloadsUiState
import moe.boundless.feature.downloads.screen.DownloadsWork
import moe.boundless.feature.downloads.screen.ExportableNovel
import moe.boundless.ui.app.community.mintNote
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.dl_ahead
import moe.boundless.ui.app.resources.dl_ahead_note
import moe.boundless.ui.app.resources.dl_ahead_off
import moe.boundless.ui.app.resources.dl_ahead_value
import moe.boundless.ui.app.resources.dl_all_missing
import moe.boundless.ui.app.resources.dl_all_missing_note
import moe.boundless.ui.app.resources.dl_auto_new
import moe.boundless.ui.app.resources.dl_auto_new_off
import moe.boundless.ui.app.resources.dl_auto_new_on
import moe.boundless.ui.app.resources.dl_auto_retry
import moe.boundless.ui.app.resources.dl_auto_retry_attempts
import moe.boundless.ui.app.resources.dl_auto_retry_attempts_note
import moe.boundless.ui.app.resources.dl_auto_retry_note
import moe.boundless.ui.app.resources.dl_cellular
import moe.boundless.ui.app.resources.dl_cellular_allow
import moe.boundless.ui.app.resources.dl_cellular_ask
import moe.boundless.ui.app.resources.dl_cellular_never
import moe.boundless.ui.app.resources.dl_cellular_note
import moe.boundless.ui.app.resources.dl_chapter_count
import moe.boundless.ui.app.resources.dl_chapter_delay
import moe.boundless.ui.app.resources.dl_chapter_delay_note
import moe.boundless.ui.app.resources.dl_cleanup
import moe.boundless.ui.app.resources.dl_cleanup_note
import moe.boundless.ui.app.resources.dl_confirm_cancel
import moe.boundless.ui.app.resources.dl_confirm_delete_all_action
import moe.boundless.ui.app.resources.dl_confirm_delete_all_body
import moe.boundless.ui.app.resources.dl_confirm_delete_all_title
import moe.boundless.ui.app.resources.dl_confirm_missing_action
import moe.boundless.ui.app.resources.dl_confirm_missing_body
import moe.boundless.ui.app.resources.dl_confirm_missing_title
import moe.boundless.ui.app.resources.dl_confirm_title_action
import moe.boundless.ui.app.resources.dl_confirm_title_body
import moe.boundless.ui.app.resources.dl_confirm_title_title
import moe.boundless.ui.app.resources.dl_delete
import moe.boundless.ui.app.resources.dl_delete_all
import moe.boundless.ui.app.resources.dl_export
import moe.boundless.ui.app.resources.dl_export_novel
import moe.boundless.ui.app.resources.dl_export_novel_note
import moe.boundless.ui.app.resources.dl_export_novel_pick
import moe.boundless.ui.app.resources.dl_folder_row
import moe.boundless.ui.app.resources.dl_folder_row_summary
import moe.boundless.ui.app.resources.dl_queue
import moe.boundless.ui.app.resources.dl_queue_failed
import moe.boundless.ui.app.resources.dl_queue_paused
import moe.boundless.ui.app.resources.dl_queue_summary
import moe.boundless.ui.app.resources.dl_queue_summary_idle
import moe.boundless.ui.app.resources.dl_request_delay
import moe.boundless.ui.app.resources.dl_request_delay_note
import moe.boundless.ui.app.resources.dl_retries
import moe.boundless.ui.app.resources.dl_retries_note
import moe.boundless.ui.app.resources.dl_retry_delay
import moe.boundless.ui.app.resources.dl_retry_delay_note
import moe.boundless.ui.app.resources.dl_scope
import moe.boundless.ui.app.resources.dl_scope_all
import moe.boundless.ui.app.resources.dl_scope_downloaded
import moe.boundless.ui.app.resources.dl_scope_note_all
import moe.boundless.ui.app.resources.dl_scope_note_downloaded
import moe.boundless.ui.app.resources.dl_section_auto
import moe.boundless.ui.app.resources.dl_section_manage
import moe.boundless.ui.app.resources.dl_section_network
import moe.boundless.ui.app.resources.dl_section_speed
import moe.boundless.ui.app.resources.dl_section_titles
import moe.boundless.ui.app.resources.dl_series
import moe.boundless.ui.app.resources.dl_series_note
import moe.boundless.ui.app.resources.dl_show_folder
import moe.boundless.ui.app.resources.dl_storage
import moe.boundless.ui.app.resources.dl_storage_none
import moe.boundless.ui.app.resources.dl_threads
import moe.boundless.ui.app.resources.dl_threads_note
import moe.boundless.ui.app.resources.dl_title
import moe.boundless.ui.app.resources.dl_title_count
import moe.boundless.ui.app.resources.dl_title_delete
import moe.boundless.ui.app.resources.dl_title_detail
import moe.boundless.ui.app.resources.dl_title_export
import moe.boundless.ui.app.resources.dl_title_show_folder
import moe.boundless.ui.app.resources.dl_titles_empty
import moe.boundless.ui.app.resources.dl_titles_empty_body
import moe.boundless.ui.app.resources.dl_value_none
import moe.boundless.ui.app.resources.dl_verify
import moe.boundless.ui.app.resources.dl_verify_note
import moe.boundless.ui.app.resources.dl_wifi_only
import moe.boundless.ui.app.resources.dl_wifi_only_off
import moe.boundless.ui.app.resources.dl_wifi_only_on
import moe.boundless.ui.app.resources.dl_working
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.app.settings.SettingsSliderRow
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A title the page offers to export: the platform opens its own export sheet for it. */
public class DownloadsExport(
    public val series: SeriesRef,
    public val title: String,
    public val coverUrl: String?,
    public val isNovel: Boolean,
)

/** Test tags of the Downloads page. */
public object DownloadsTags {
    public const val SCREEN: String = "downloads_screen"
    public const val FOLDER: String = "downloads_folder"
    public const val QUEUE_ROW: String = "downloads_queue_row"
    public const val CELLULAR: String = "downloads_cellular"
    public const val WIFI_ONLY: String = "downloads_wifi_only"
    public const val AUTO_NEW: String = "downloads_auto_new"
    public const val AUTO_RETRY: String = "downloads_auto_retry"
    public const val SCOPE: String = "downloads_scope"
    public const val VERIFY: String = "downloads_verify"
    public const val CLEANUP: String = "downloads_cleanup"
    public const val ALL_MISSING: String = "downloads_all_missing"
    public const val EXPORT_NOVEL: String = "downloads_export_novel"
    public const val NOVEL_LIST: String = "downloads_novel_list"
    public const val DELETE_ALL: String = "downloads_delete_all"
    public const val CONFIRM: String = "downloads_confirm"
    public const val CANCEL: String = "downloads_cancel"
    public const val LOADING: String = "downloads_loading"

    public fun title(key: String): String = "downloads_title_$key"

    public fun titleFolder(key: String): String = "downloads_title_folder_$key"

    public fun titleExport(key: String): String = "downloads_title_export_$key"

    public fun titleDelete(key: String): String = "downloads_title_delete_$key"

    public fun novel(key: String): String = "downloads_novel_$key"
}

/**
 * The Downloads page in Mint: what is saved on this device and where, how the queue behaves over the network and in time, the
 * downloaded titles with their export and delete, and the sweeps. [bytes] words a size in the reader's locale. [onOpenFolder] opens
 * the Download Location page and is null where there is none; [onExport] opens the platform's export sheet for a title. [onShowFolder] opens a title's folder from its row and is null where
 * there is none.
 */
@Composable
public fun DownloadsScreen(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
    onBack: () -> Unit,
    bytes: (Long) -> String,
    onOpenFolder: (() -> Unit)?,
    onExport: (DownloadsExport) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    onShowFolder: ((SeriesRef) -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().testTag(DownloadsTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.dl_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp).testTag(DownloadsTags.LOADING), contentAlignment = Alignment.Center) {
                    MintSpinner()
                }
                return@MintSettingsPage
            }
            Storage(state, onEvent, bytes, onOpenFolder)
            Network(state.settings, onEvent)
            Automatic(state.settings, onEvent)
            Speed(state.settings, onEvent)
            Titles(state, onEvent, bytes, onExport, onShowFolder)
            Manage(state, onEvent)
        }
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(DownloadsEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = message?.isError == true,
        )
    }
    state.pending?.let { Pending(it, onEvent, animate) }
    state.novelPicker?.let { novels ->
        NovelPicker(
            novels,
            onPick = { novel ->
                onEvent(DownloadsEvent.DismissNovelPicker)
                onExport(DownloadsExport(novel.series, novel.title, novel.coverUrl, isNovel = true))
            },
            onDismiss = { onEvent(DownloadsEvent.DismissNovelPicker) },
            animate = animate,
        )
    }
}

@Composable
private fun Storage(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
    bytes: (Long) -> String,
    onOpenFolder: (() -> Unit)?,
) {
    val chapters = state.titles.sumOf { it.chapters }
    MintSection(stringResource(Res.string.dl_storage))
    if (onOpenFolder != null) {
        MintActionRow(
            stringResource(Res.string.dl_folder_row),
            onOpenFolder,
            Modifier.testTag(DownloadsTags.FOLDER),
            note = stringResource(Res.string.dl_folder_row_summary),
        )
    }
    if (chapters == 0) {
        MintLineRow(stringResource(Res.string.dl_storage_none))
    } else {
        MintLineRow(
            bytes(state.totalBytes),
            note =
                stringResource(
                    Res.string.dl_title_detail,
                    pluralStringResource(Res.plurals.dl_chapter_count, chapters, chapters),
                    pluralStringResource(Res.plurals.dl_title_count, state.titles.size, state.titles.size),
                ),
        )
    }
    val idle = stringResource(Res.string.dl_queue_summary_idle)
    val waiting =
        if (state.queueCount ==
            0
        ) {
            idle
        } else {
            pluralStringResource(Res.plurals.dl_queue_summary, state.queueCount, state.queueCount)
        }
    val failed =
        if (state.failedCount > 0) pluralStringResource(Res.plurals.dl_queue_failed, state.failedCount, state.failedCount) else ""
    val paused = if (state.isPaused) ", " + stringResource(Res.string.dl_queue_paused) else ""
    MintActionRow(
        stringResource(Res.string.dl_queue),
        { onEvent(DownloadsEvent.OpenQueue) },
        Modifier.testTag(DownloadsTags.QUEUE_ROW),
        note = waiting + failed + paused,
    )
}

@Composable
private fun Network(
    settings: DownloadSettings,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val names =
        mapOf(
            MeteredPolicy.Allow to stringResource(Res.string.dl_cellular_allow),
            MeteredPolicy.Ask to stringResource(Res.string.dl_cellular_ask),
            MeteredPolicy.Never to stringResource(Res.string.dl_cellular_never),
        )
    MintSection(stringResource(Res.string.dl_section_network))
    // A desktop has no mobile data to hold downloads back from.
    if (!LocalMintDesktop.current) {
        MintLineRow(stringResource(Res.string.dl_cellular), note = stringResource(Res.string.dl_cellular_note))
        MintChoices(
            MeteredPolicy.entries,
            settings.meteredPolicy,
            { names.getValue(it) },
            { onEvent(DownloadsEvent.SetMeteredPolicy(it)) },
            Modifier.testTag(DownloadsTags.CELLULAR),
        )
        MintToggleRow(
            stringResource(Res.string.dl_wifi_only),
            settings.wifiOnlyForAutoDownloads,
            { onEvent(DownloadsEvent.SetWifiOnlyForAutoDownloads(it)) },
            Modifier.testTag(DownloadsTags.WIFI_ONLY),
            note = stringResource(if (settings.wifiOnlyForAutoDownloads) Res.string.dl_wifi_only_on else Res.string.dl_wifi_only_off),
        )
    }
    Slider(
        stringResource(Res.string.dl_series),
        stringResource(Res.string.dl_series_note),
        settings.maxActiveSeries,
        1,
        DownloadSettings.MAX_ACTIVE_SERIES,
        1,
        { "$it" },
    ) { onEvent(DownloadsEvent.SetMaxActiveSeries(it)) }
}

@Composable
private fun Automatic(
    settings: DownloadSettings,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val scopes =
        mapOf(
            AutoDownloadScope.AllLibrary to stringResource(Res.string.dl_scope_all),
            AutoDownloadScope.OnlyTitlesWithDownloads to stringResource(Res.string.dl_scope_downloaded),
        )
    val off = stringResource(Res.string.dl_ahead_off)
    val ahead =
        (0..DownloadSettings.MAX_AHEAD).map { count ->
            if (count ==
                0
            ) {
                off
            } else {
                pluralStringResource(Res.plurals.dl_ahead_value, count, count)
            }
        }
    MintSection(stringResource(Res.string.dl_section_auto))
    MintToggleRow(
        stringResource(Res.string.dl_auto_new),
        settings.autoDownloadNewChapters,
        { onEvent(DownloadsEvent.SetAutoDownloadNewChapters(it)) },
        Modifier.testTag(DownloadsTags.AUTO_NEW),
        note = stringResource(if (settings.autoDownloadNewChapters) Res.string.dl_auto_new_on else Res.string.dl_auto_new_off),
    )
    MintLineRow(
        stringResource(Res.string.dl_scope),
        note =
            stringResource(
                if (settings.autoDownloadScope == AutoDownloadScope.AllLibrary) {
                    Res.string.dl_scope_note_all
                } else {
                    Res.string.dl_scope_note_downloaded
                },
            ),
    )
    MintChoices(
        AutoDownloadScope.entries,
        settings.autoDownloadScope,
        { scopes.getValue(it) },
        { onEvent(DownloadsEvent.SetAutoDownloadScope(it)) },
        Modifier.testTag(DownloadsTags.SCOPE),
    )
    Slider(
        stringResource(Res.string.dl_ahead),
        stringResource(Res.string.dl_ahead_note),
        settings.downloadAhead,
        0,
        DownloadSettings.MAX_AHEAD,
        1,
        { ahead.getOrElse(it) { "$it" } },
    ) { onEvent(DownloadsEvent.SetDownloadAhead(it)) }
}

@Composable
private fun Speed(
    settings: DownloadSettings,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val none = stringResource(Res.string.dl_value_none)
    MintSection(stringResource(Res.string.dl_section_speed))
    Slider(
        stringResource(Res.string.dl_threads),
        stringResource(Res.string.dl_threads_note),
        settings.pageThreads,
        1,
        DownloadSettings.MAX_THREADS,
        1,
        { "$it" },
    ) { onEvent(DownloadsEvent.SetPageThreads(it)) }
    Slider(
        stringResource(Res.string.dl_request_delay),
        stringResource(Res.string.dl_request_delay_note),
        settings.requestDelayMs,
        0,
        DownloadSettings.MAX_REQUEST_DELAY_MS,
        DownloadSettings.REQUEST_DELAY_STEP,
        { if (it == 0) none else "$it ms" },
    ) { onEvent(DownloadsEvent.SetRequestDelay(it)) }
    Slider(
        stringResource(Res.string.dl_retries),
        stringResource(Res.string.dl_retries_note),
        settings.retryCount,
        0,
        DownloadSettings.MAX_RETRIES,
        1,
        { if (it == 0) none else "$it" },
    ) { onEvent(DownloadsEvent.SetRetryCount(it)) }
    Slider(
        stringResource(Res.string.dl_retry_delay),
        stringResource(Res.string.dl_retry_delay_note),
        settings.retryDelayMs,
        DownloadSettings.MIN_RETRY_DELAY_MS,
        DownloadSettings.MAX_RETRY_DELAY_MS,
        DownloadSettings.RETRY_DELAY_STEP,
        { "$it ms" },
    ) { onEvent(DownloadsEvent.SetRetryDelay(it)) }
    MintToggleRow(
        stringResource(Res.string.dl_auto_retry),
        settings.autoRetryFailed,
        { onEvent(DownloadsEvent.SetAutoRetryFailed(it)) },
        Modifier.testTag(DownloadsTags.AUTO_RETRY),
        note = stringResource(Res.string.dl_auto_retry_note),
    )
    if (settings.autoRetryFailed) {
        Slider(
            stringResource(Res.string.dl_auto_retry_attempts),
            stringResource(Res.string.dl_auto_retry_attempts_note),
            settings.autoRetryAttempts,
            DownloadSettings.MIN_AUTO_RETRY_ATTEMPTS,
            DownloadSettings.MAX_AUTO_RETRY_ATTEMPTS,
            1,
            { "$it" },
        ) { onEvent(DownloadsEvent.SetAutoRetryAttempts(it)) }
    }
    Slider(
        stringResource(Res.string.dl_chapter_delay),
        stringResource(Res.string.dl_chapter_delay_note),
        settings.chapterDelaySeconds,
        0,
        DownloadSettings.MAX_CHAPTER_DELAY_SECONDS,
        1,
        { if (it == 0) none else "$it s" },
    ) { onEvent(DownloadsEvent.SetChapterDelay(it)) }
}

/** A row with a slider on whole numbers: the value follows the finger and is sent where it is let go. */
@Composable
private fun Slider(
    title: String,
    note: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    words: (Int) -> String,
    onCommit: (Int) -> Unit,
) {
    SettingsSliderRow(
        title,
        value.toDouble(),
        min.toDouble(),
        max.toDouble(),
        step.toDouble(),
        { words(DownloadsRules.snapped(it, min, max, step)) },
        { onCommit(DownloadsRules.snapped(it, min, max, step)) },
        note = note,
    )
}

@Composable
private fun Titles(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
    bytes: (Long) -> String,
    onExport: (DownloadsExport) -> Unit,
    onShowFolder: ((SeriesRef) -> Unit)?,
) {
    val fonts = LocalMintFonts.current
    MintSection(stringResource(Res.string.dl_section_titles))
    if (state.titles.isEmpty()) {
        MintLineRow(stringResource(Res.string.dl_titles_empty), note = stringResource(Res.string.dl_titles_empty_body))
        return
    }
    for (title in state.titles) {
        val key = title.series.sourceId + ":" + title.series.mangaId
        Row(
            Modifier.fillMaxWidth().testTag(DownloadsTags.title(key)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onEvent(DownloadsEvent.OpenSeries(title.series)) }
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BasicText(title.title, style = MintType.title(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
                BasicText(
                    stringResource(
                        Res.string.dl_title_detail,
                        pluralStringResource(Res.plurals.dl_chapter_count, title.chapters, title.chapters),
                        bytes(title.bytes),
                    ),
                    style = mintNote(fonts),
                )
            }
            if (onShowFolder != null) {
                MintTextAction(
                    stringResource(Res.string.dl_show_folder),
                    { onShowFolder(title.series) },
                    Modifier.testTag(DownloadsTags.titleFolder(key)),
                    tone = MintTone.Dim,
                    description = stringResource(Res.string.dl_title_show_folder, title.title),
                )
            }
            MintTextAction(
                stringResource(Res.string.dl_export),
                { onExport(DownloadsExport(title.series, title.title, title.coverUrl, isNovel = false)) },
                Modifier.testTag(DownloadsTags.titleExport(key)),
                tone = MintTone.Dim,
                description = stringResource(Res.string.dl_title_export, title.title),
            )
            MintTextAction(
                stringResource(Res.string.dl_delete),
                { onEvent(DownloadsEvent.AskDeleteTitle(title.series)) },
                Modifier.testTag(DownloadsTags.titleDelete(key)),
                tone = MintTone.Error,
                description = stringResource(Res.string.dl_title_delete),
            )
        }
    }
}

@Composable
private fun Manage(
    state: DownloadsUiState,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val busy = state.working != null
    val working = stringResource(Res.string.dl_working)
    MintSection(stringResource(Res.string.dl_section_manage))
    MintActionRow(
        stringResource(Res.string.dl_verify),
        { if (!busy) onEvent(DownloadsEvent.Verify) },
        Modifier.testTag(DownloadsTags.VERIFY),
        trailing = if (state.working == DownloadsWork.Verifying) working else null,
        note = stringResource(Res.string.dl_verify_note),
    )
    MintActionRow(
        stringResource(Res.string.dl_cleanup),
        { if (!busy) onEvent(DownloadsEvent.CleanUp) },
        Modifier.testTag(DownloadsTags.CLEANUP),
        trailing = if (state.working == DownloadsWork.CleaningUp) working else null,
        note = stringResource(Res.string.dl_cleanup_note),
    )
    MintActionRow(
        stringResource(Res.string.dl_all_missing),
        { if (!busy) onEvent(DownloadsEvent.AskDownloadAllMissing) },
        Modifier.testTag(DownloadsTags.ALL_MISSING),
        trailing = if (state.working == DownloadsWork.QueueingAll) working else null,
        note = stringResource(Res.string.dl_all_missing_note),
    )
    MintActionRow(
        stringResource(Res.string.dl_export_novel),
        { if (!busy) onEvent(DownloadsEvent.AskExportNovel) },
        Modifier.testTag(DownloadsTags.EXPORT_NOVEL),
        trailing = if (state.working == DownloadsWork.LoadingNovels) working else null,
        note = stringResource(Res.string.dl_export_novel_note),
    )
    MintActionRow(
        stringResource(Res.string.dl_delete_all),
        { onEvent(DownloadsEvent.AskDeleteAll) },
        Modifier.testTag(DownloadsTags.DELETE_ALL),
    )
}

/** What the page asks the reader to confirm: the words of [pending], and the action red when it destroys. */
@Composable
private fun Pending(
    pending: DownloadsPending,
    onEvent: (DownloadsEvent) -> Unit,
    animate: Boolean,
) {
    val title: String
    val body: String
    val action: String
    when (pending) {
        DownloadsPending.DeleteAll -> {
            title = stringResource(Res.string.dl_confirm_delete_all_title)
            body = stringResource(Res.string.dl_confirm_delete_all_body)
            action = stringResource(Res.string.dl_confirm_delete_all_action)
        }

        is DownloadsPending.DownloadAllMissing -> {
            title = stringResource(Res.string.dl_confirm_missing_title)
            body = pluralStringResource(Res.plurals.dl_confirm_missing_body, pending.titles, pending.titles)
            action = stringResource(Res.string.dl_confirm_missing_action)
        }

        is DownloadsPending.DeleteTitle -> {
            title = stringResource(Res.string.dl_confirm_title_title)
            body = pluralStringResource(Res.plurals.dl_confirm_title_body, pending.chapters, pending.chapters, pending.title)
            action = stringResource(Res.string.dl_confirm_title_action)
        }
    }
    MintDialog(title, { onEvent(DownloadsEvent.DismissPending) }, message = body, animate = animate) {
        MintTextAction(
            stringResource(Res.string.dl_confirm_cancel),
            { onEvent(DownloadsEvent.DismissPending) },
            Modifier.testTag(DownloadsTags.CANCEL),
            tone = MintTone.Dim,
        )
        MintTextAction(
            action,
            { onEvent(DownloadsEvent.ConfirmPending) },
            Modifier.testTag(DownloadsTags.CONFIRM),
            tone = if (pending is DownloadsPending.DownloadAllMissing) MintTone.Accent else MintTone.Error,
        )
    }
}

/** The library novels Export a Novel offers: a tap on one opens its export sheet. */
@Composable
private fun NovelPicker(
    novels: List<ExportableNovel>,
    onPick: (ExportableNovel) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(onDismiss, title = stringResource(Res.string.dl_export_novel_pick), animate = animate, scrolls = false) {
        LazyColumn(Modifier.heightIn(max = 420.dp).testTag(DownloadsTags.NOVEL_LIST)) {
            items(novels, key = { it.series.sourceId + ":" + it.series.mangaId }) { novel ->
                MintActionRow(
                    novel.title,
                    { onPick(novel) },
                    Modifier.testTag(DownloadsTags.novel(novel.series.sourceId + ":" + novel.series.mangaId)),
                )
            }
        }
    }
}
