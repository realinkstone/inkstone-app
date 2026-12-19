package moe.boundless.ui.app.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.library.LibraryUpdatesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_tab_uncategorized
import moe.boundless.ui.app.resources.libupd_auto
import moe.boundless.ui.app.resources.libupd_auto_off
import moe.boundless.ui.app.resources.libupd_auto_on
import moe.boundless.ui.app.resources.libupd_by_source
import moe.boundless.ui.app.resources.libupd_cancel
import moe.boundless.ui.app.resources.libupd_checked
import moe.boundless.ui.app.resources.libupd_checking
import moe.boundless.ui.app.resources.libupd_duration_min
import moe.boundless.ui.app.resources.libupd_duration_ms
import moe.boundless.ui.app.resources.libupd_duration_s
import moe.boundless.ui.app.resources.libupd_failed
import moe.boundless.ui.app.resources.libupd_footnote
import moe.boundless.ui.app.resources.libupd_hide_content
import moe.boundless.ui.app.resources.libupd_hide_content_off
import moe.boundless.ui.app.resources.libupd_hide_content_on
import moe.boundless.ui.app.resources.libupd_interval
import moe.boundless.ui.app.resources.libupd_interval_caption
import moe.boundless.ui.app.resources.libupd_interval_hours
import moe.boundless.ui.app.resources.libupd_last_check
import moe.boundless.ui.app.resources.libupd_never_checked
import moe.boundless.ui.app.resources.libupd_notice
import moe.boundless.ui.app.resources.libupd_notice_settings
import moe.boundless.ui.app.resources.libupd_notify
import moe.boundless.ui.app.resources.libupd_per_title
import moe.boundless.ui.app.resources.libupd_per_title_off
import moe.boundless.ui.app.resources.libupd_per_title_on
import moe.boundless.ui.app.resources.libupd_section_checks
import moe.boundless.ui.app.resources.libupd_section_notifications
import moe.boundless.ui.app.resources.libupd_section_skip
import moe.boundless.ui.app.resources.libupd_shelves
import moe.boundless.ui.app.resources.libupd_shelves_all
import moe.boundless.ui.app.resources.libupd_shelves_help
import moe.boundless.ui.app.resources.libupd_shelves_note
import moe.boundless.ui.app.resources.libupd_shelves_some
import moe.boundless.ui.app.resources.libupd_skip_completed
import moe.boundless.ui.app.resources.libupd_skip_completed_off
import moe.boundless.ui.app.resources.libupd_skip_completed_on
import moe.boundless.ui.app.resources.libupd_skip_disabled
import moe.boundless.ui.app.resources.libupd_skip_missing
import moe.boundless.ui.app.resources.libupd_skip_unreachable
import moe.boundless.ui.app.resources.libupd_skip_unread
import moe.boundless.ui.app.resources.libupd_skip_unread_off
import moe.boundless.ui.app.resources.libupd_skip_unread_on
import moe.boundless.ui.app.resources.libupd_skipped
import moe.boundless.ui.app.resources.libupd_smart_skip
import moe.boundless.ui.app.resources.libupd_smart_skip_off
import moe.boundless.ui.app.resources.libupd_smart_skip_on
import moe.boundless.ui.app.resources.libupd_source_failed
import moe.boundless.ui.app.resources.libupd_source_stopped
import moe.boundless.ui.app.resources.libupd_source_titles
import moe.boundless.ui.app.resources.libupd_started_by
import moe.boundless.ui.app.resources.libupd_title
import moe.boundless.ui.app.resources.libupd_took
import moe.boundless.ui.app.resources.libupd_unmetered_only
import moe.boundless.ui.app.resources.libupd_unmetered_only_off
import moe.boundless.ui.app.resources.libupd_unmetered_only_on
import moe.boundless.ui.app.resources.libupd_update_all
import moe.boundless.ui.app.resources.libupd_update_all_hint
import moe.boundless.ui.app.resources.libupd_updated
import moe.boundless.ui.app.resources.libupd_when
import moe.boundless.ui.app.resources.libupd_wifi_only
import moe.boundless.ui.app.resources.libupd_wifi_only_off
import moe.boundless.ui.app.resources.libupd_wifi_only_on
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Library Updates page, shared by every platform's tests. */
public object LibraryUpdatesTags {
    public const val SCREEN: String = "library_updates_screen"
    public const val LOADING: String = "library_updates_loading"
    public const val UPDATE_ALL: String = "library_updates_update_all"
    public const val PROGRESS: String = "library_updates_progress"
    public const val AUTO: String = "library_updates_auto"
    public const val INTERVAL: String = "library_updates_interval"
    public const val NOTIFY: String = "library_updates_notify"
    public const val PER_TITLE: String = "library_updates_per_title"
    public const val NOTICE: String = "library_updates_notice"
    public const val NOTICE_SETTINGS: String = "library_updates_notice_settings"
    public const val SKIP_COMPLETED: String = "library_updates_skip_completed"
    public const val SKIP_UNREAD: String = "library_updates_skip_unread"
    public const val SHELVES: String = "library_updates_shelves"
    public const val SHELVES_SHEET: String = "library_updates_shelves_sheet"
    public const val UNCATEGORIZED: String = "library_updates_uncategorized"
    public const val WIFI_ONLY: String = "library_updates_wifi_only"
    public const val UNMETERED_ONLY: String = "library_updates_unmetered_only"
    public const val SMART_SKIP: String = "library_updates_smart_skip"
    public const val HIDE_CONTENT: String = "library_updates_hide_content"
    public const val LAST_CHECK: String = "library_updates_last_check"
    public const val NEVER_CHECKED: String = "library_updates_never_checked"
    public const val SOURCES: String = "library_updates_sources"
    public const val FOOTNOTE: String = "library_updates_footnote"

    public fun interval(hours: Int): String = "library_updates_interval_$hours"

    public fun shelf(id: String): String = "library_updates_shelf_$id"

    public fun source(id: String): String = "library_updates_source_$id"
}

/**
 * The Library Updates page in Mint: Update All, Auto-Check with its interval and notifications, what a check skips and the categories
 * it includes, the last check, and the footnote. [notificationsOn] says whether the system will show a notification, and the page
 * tells the reader when it will not; [onOpenSystemSettings] opens the system's notification settings. [stamp] writes the time of the
 * last check in the reader's clock and locale.
 */
@Composable
public fun LibraryUpdatesScreen(
    state: LibraryUpdatesUiState,
    notificationsOn: Boolean,
    onEvent: (LibraryUpdatesEvent) -> Unit,
    onBack: (() -> Unit)?,
    onOpenSystemSettings: () -> Unit,
    stamp: (Long) -> String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var shelvesOpen by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxSize().testTag(LibraryUpdatesTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.libupd_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp).testTag(LibraryUpdatesTags.LOADING), contentAlignment = Alignment.Center) {
                    MintSpinner()
                }
                return@MintSettingsPage
            }
            UpdateAll(state, onEvent)
            Checks(state, notificationsOn, onEvent, onOpenSystemSettings)
            Skips(state, onEvent) { shelvesOpen = true }
            // No update notifications and no metered network on the desktop.
            if (!LocalMintDesktop.current) {
                MintSection(stringResource(Res.string.libupd_section_notifications))
                val hide = state.settings.hideNotificationContent
                MintToggleRow(
                    stringResource(Res.string.libupd_hide_content),
                    hide,
                    { onEvent(LibraryUpdatesEvent.SetHideNotificationContent(it)) },
                    Modifier.testTag(LibraryUpdatesTags.HIDE_CONTENT),
                    note = caption(hide, Res.string.libupd_hide_content_on, Res.string.libupd_hide_content_off),
                )
            }
            LastCheck(state.lastCheck, stamp)
            MintBody(
                stringResource(Res.string.libupd_footnote),
                Modifier.padding(top = 18.dp).testTag(LibraryUpdatesTags.FOOTNOTE),
                MintColors.Dim,
            )
        }
        if (shelvesOpen) ShelvesSheet(state, onEvent, { shelvesOpen = false }, animate)
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(LibraryUpdatesEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

/** The caption under a switch: one sentence for on and one for off. */
@Composable
private fun caption(
    on: Boolean,
    onText: StringResource,
    offText: StringResource,
): String = stringResource(if (on) onText else offText)

/** Update All: a manual check of every title, which carries on if the reader leaves the page. */
@Composable
private fun UpdateAll(
    state: LibraryUpdatesUiState,
    onEvent: (LibraryUpdatesEvent) -> Unit,
) {
    val progress = state.progress
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag(LibraryUpdatesTags.UPDATE_ALL)) {
        MintActionRow(
            stringResource(Res.string.libupd_update_all),
            { onEvent(LibraryUpdatesEvent.UpdateNow) },
            enabled = LibraryUpdatesRules.updateAllEnabled(progress),
            note =
                if (LibraryUpdatesRules.showsProgress(progress)) {
                    stringResource(Res.string.libupd_checking, progress.done, progress.total)
                } else {
                    stringResource(Res.string.libupd_update_all_hint)
                },
            trailing = if (progress.running) null else "→",
        )
        if (LibraryUpdatesRules.showsProgress(progress)) {
            MintProgressBar(LibraryUpdatesRules.progressFraction(progress), Modifier.testTag(LibraryUpdatesTags.PROGRESS))
        }
    }
}

/** Auto-Check and what hangs on it: the interval, the notifications and, when the system will not show them, a note that says so. */
@Composable
private fun Checks(
    state: LibraryUpdatesUiState,
    notificationsOn: Boolean,
    onEvent: (LibraryUpdatesEvent) -> Unit,
    onOpenSystemSettings: () -> Unit,
) {
    val settings = state.settings
    MintSection(stringResource(Res.string.libupd_section_checks))
    MintToggleRow(
        stringResource(Res.string.libupd_auto),
        settings.autoCheckEnabled,
        { onEvent(LibraryUpdatesEvent.SetAutoCheck(it)) },
        Modifier.testTag(LibraryUpdatesTags.AUTO),
        note = caption(settings.autoCheckEnabled, Res.string.libupd_auto_on, Res.string.libupd_auto_off),
    )
    if (!settings.autoCheckEnabled) return
    MintLineRow(
        stringResource(Res.string.libupd_interval),
        note = pluralStringResource(Res.plurals.libupd_interval_caption, settings.checkIntervalHours, settings.checkIntervalHours),
    )
    val hours = state.intervalChoices.associateWith { stringResource(Res.string.libupd_interval_hours, it) }
    MintChoices(
        state.intervalChoices,
        settings.checkIntervalHours,
        label = { hours.getValue(it) },
        onSelect = { onEvent(LibraryUpdatesEvent.SetInterval(it)) },
        modifier = Modifier.padding(bottom = 6.dp).testTag(LibraryUpdatesTags.INTERVAL),
        optionModifier = { Modifier.testTag(LibraryUpdatesTags.interval(it)) },
    )
    if (LocalMintDesktop.current) return
    MintToggleRow(
        stringResource(Res.string.libupd_notify),
        settings.notifyOnNewChapters,
        { onEvent(LibraryUpdatesEvent.SetNotify(it)) },
        Modifier.testTag(LibraryUpdatesTags.NOTIFY),
    )
    if (settings.notifyOnNewChapters) {
        MintToggleRow(
            stringResource(Res.string.libupd_per_title),
            settings.perTitleNotifications,
            { onEvent(LibraryUpdatesEvent.SetPerTitleNotifications(it)) },
            Modifier.testTag(LibraryUpdatesTags.PER_TITLE),
            note = caption(settings.perTitleNotifications, Res.string.libupd_per_title_on, Res.string.libupd_per_title_off),
        )
    }
    if (LibraryUpdatesRules.noticeVisible(settings, notificationsOn)) {
        Column(Modifier.testTag(LibraryUpdatesTags.NOTICE)) {
            MintBody(stringResource(Res.string.libupd_notice), color = MintColors.Error)
            MintTextAction(
                stringResource(Res.string.libupd_notice_settings),
                onOpenSystemSettings,
                Modifier.testTag(LibraryUpdatesTags.NOTICE_SETTINGS),
                tone = MintTone.Accent,
            )
        }
    }
}

/** The rules that keep a title out of a background check: completed, never opened, the categories, the network and the cadence. */
@Composable
private fun Skips(
    state: LibraryUpdatesUiState,
    onEvent: (LibraryUpdatesEvent) -> Unit,
    onOpenShelves: () -> Unit,
) {
    val settings = state.settings
    MintSection(stringResource(Res.string.libupd_section_skip))
    MintToggleRow(
        stringResource(Res.string.libupd_skip_completed),
        settings.skipCompletedTitles,
        { onEvent(LibraryUpdatesEvent.SetSkipCompleted(it)) },
        Modifier.testTag(LibraryUpdatesTags.SKIP_COMPLETED),
        note = caption(settings.skipCompletedTitles, Res.string.libupd_skip_completed_on, Res.string.libupd_skip_completed_off),
    )
    MintToggleRow(
        stringResource(Res.string.libupd_skip_unread),
        settings.skipUnreadTitles,
        { onEvent(LibraryUpdatesEvent.SetSkipUnread(it)) },
        Modifier.testTag(LibraryUpdatesTags.SKIP_UNREAD),
        note = caption(settings.skipUnreadTitles, Res.string.libupd_skip_unread_on, Res.string.libupd_skip_unread_off),
    )
    val summary =
        when (val shelves = LibraryUpdatesRules.shelvesSummary(state)) {
            ShelvesSummary.All -> stringResource(Res.string.libupd_shelves_all)
            is ShelvesSummary.Some -> stringResource(Res.string.libupd_shelves_some, shelves.on, shelves.total)
        }
    MintActionRow(
        stringResource(Res.string.libupd_shelves),
        onOpenShelves,
        Modifier.testTag(LibraryUpdatesTags.SHELVES),
        trailing = summary,
        note = stringResource(Res.string.libupd_shelves_note),
    )
    if (!LocalMintDesktop.current) {
        MintToggleRow(
            stringResource(Res.string.libupd_wifi_only),
            settings.wifiOnly,
            { onEvent(LibraryUpdatesEvent.SetWifiOnly(it)) },
            Modifier.testTag(LibraryUpdatesTags.WIFI_ONLY),
            note = caption(settings.wifiOnly, Res.string.libupd_wifi_only_on, Res.string.libupd_wifi_only_off),
        )
        MintToggleRow(
            stringResource(Res.string.libupd_unmetered_only),
            settings.unmeteredOnly,
            { onEvent(LibraryUpdatesEvent.SetUnmeteredOnly(it)) },
            Modifier.testTag(LibraryUpdatesTags.UNMETERED_ONLY),
            note = caption(settings.unmeteredOnly, Res.string.libupd_unmetered_only_on, Res.string.libupd_unmetered_only_off),
        )
    }
    MintToggleRow(
        stringResource(Res.string.libupd_smart_skip),
        settings.smartSkip,
        { onEvent(LibraryUpdatesEvent.SetSmartSkip(it)) },
        Modifier.testTag(LibraryUpdatesTags.SMART_SKIP),
        note = caption(settings.smartSkip, Res.string.libupd_smart_skip_on, Res.string.libupd_smart_skip_off),
    )
}

/** The categories a check includes: a switch for each and one for Uncategorized. */
@Composable
private fun ShelvesSheet(
    state: LibraryUpdatesUiState,
    onEvent: (LibraryUpdatesEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(
        onDismiss,
        Modifier.testTag(LibraryUpdatesTags.SHELVES_SHEET),
        title = stringResource(Res.string.libupd_shelves),
        doneLabel = stringResource(Res.string.libupd_cancel),
        animate = animate,
    ) {
        MintBody(stringResource(Res.string.libupd_shelves_help), color = MintColors.Dim)
        Column(Modifier.padding(top = 10.dp)) {
            MintToggleRow(
                stringResource(Res.string.library_tab_uncategorized),
                !state.settings.excludeUncategorized,
                { on -> onEvent(LibraryUpdatesEvent.SetExcludeUncategorized(!on)) },
                Modifier.testTag(LibraryUpdatesTags.UNCATEGORIZED),
            )
            for (shelf in state.categories) {
                key(shelf.id) {
                    MintToggleRow(
                        shelf.name,
                        shelf.tracked,
                        { onEvent(LibraryUpdatesEvent.SetCategoryTracked(shelf.id, it)) },
                        Modifier.testTag(LibraryUpdatesTags.shelf(shelf.id)),
                    )
                }
            }
        }
    }
}

/** The last check on this device: when, what started it, how many titles it checked, left out, found new chapters in or failed. */
@Composable
private fun LastCheck(
    status: LibraryUpdateStatus?,
    stamp: (Long) -> String,
) {
    Column(Modifier.fillMaxWidth().testTag(LibraryUpdatesTags.LAST_CHECK)) {
        MintSection(stringResource(Res.string.libupd_last_check))
        if (status == null) {
            MintBody(stringResource(Res.string.libupd_never_checked), Modifier.testTag(LibraryUpdatesTags.NEVER_CHECKED), MintColors.Dim)
            return
        }
        val duration = status.durationMs
        val lines =
            buildList {
                add(stringResource(Res.string.libupd_when) to stamp(status.atEpochMillis))
                add(stringResource(Res.string.libupd_started_by) to stringResource(LibraryUpdatesRules.triggerRes(status.trigger)))
                add(stringResource(Res.string.libupd_checked) to status.checked.toString())
                add(stringResource(Res.string.libupd_skipped) to status.skipped.toString())
                add(stringResource(Res.string.libupd_updated) to status.updated.toString())
                add(stringResource(Res.string.libupd_failed) to status.failed.toString())
                if (duration != null) add(stringResource(Res.string.libupd_took) to durationText(LibraryUpdatesRules.durationOf(duration)))
            }
        for ((label, value) in lines) {
            MintLineRow(label) { MonoLabel(value, color = MintColors.Body) }
        }
        for (note in LibraryUpdatesRules.skipNotes(status)) MintBody(skipNoteText(note), color = MintColors.Dim)
        val sources = LibraryUpdatesRules.sourceLines(status.sources)
        if (sources.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().testTag(LibraryUpdatesTags.SOURCES)) {
                MintSection(stringResource(Res.string.libupd_by_source))
                for (line in sources) {
                    MintLineRow(line.sourceId, Modifier.testTag(LibraryUpdatesTags.source(line.sourceId)), note = sourceSummary(line))
                }
            }
        }
    }
}

/** "12 titles, 1.5 s, 2 failed, stopped early": the parts that apply, in that order. */
@Composable
private fun sourceSummary(line: SourceLine): String {
    val parts = ArrayList<String>(4)
    parts.add(pluralStringResource(Res.plurals.libupd_source_titles, line.checked, line.checked))
    parts.add(durationText(line.duration))
    if (line.failed > 0) parts.add(stringResource(Res.string.libupd_source_failed, line.failed))
    if (line.tripped) parts.add(stringResource(Res.string.libupd_source_stopped))
    return parts.joinToString(", ")
}

@Composable
private fun durationText(duration: DurationText): String =
    when (duration) {
        is DurationText.Millis -> stringResource(Res.string.libupd_duration_ms, duration.millis.toInt())
        is DurationText.Seconds -> stringResource(Res.string.libupd_duration_s, LibraryUpdatesRules.seconds(duration.seconds))
        is DurationText.Minutes -> stringResource(Res.string.libupd_duration_min, duration.minutes.toInt(), duration.seconds.toInt())
    }

@Composable
private fun skipNoteText(note: SkipNote): String =
    when (note.kind) {
        SkipKind.Missing -> pluralStringResource(Res.plurals.libupd_skip_missing, note.count, note.count)
        SkipKind.Disabled -> pluralStringResource(Res.plurals.libupd_skip_disabled, note.count, note.count)
        SkipKind.Unreachable -> pluralStringResource(Res.plurals.libupd_skip_unreachable, note.count, note.count)
    }
