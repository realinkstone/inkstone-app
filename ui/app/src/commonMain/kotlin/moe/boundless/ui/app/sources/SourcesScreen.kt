package moe.boundless.ui.app.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.home.InstalledSourceItem
import moe.boundless.feature.sources.home.LaunchReportItem
import moe.boundless.feature.sources.home.MoveDirection
import moe.boundless.feature.sources.home.PendingRepoItem
import moe.boundless.feature.sources.home.RepoItem
import moe.boundless.feature.sources.home.RepoTerms
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeUiState
import moe.boundless.feature.sources.home.UpdateCheckStatus
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.srcs_add_repo_button
import moe.boundless.ui.app.resources.srcs_add_repo_hint
import moe.boundless.ui.app.resources.srcs_add_repo_label
import moe.boundless.ui.app.resources.srcs_back
import moe.boundless.ui.app.resources.srcs_cancel
import moe.boundless.ui.app.resources.srcs_check_updates
import moe.boundless.ui.app.resources.srcs_checking_updates
import moe.boundless.ui.app.resources.srcs_disabled
import moe.boundless.ui.app.resources.srcs_done
import moe.boundless.ui.app.resources.srcs_empty_comics_title
import moe.boundless.ui.app.resources.srcs_empty_filtered_action
import moe.boundless.ui.app.resources.srcs_empty_filtered_body
import moe.boundless.ui.app.resources.srcs_empty_none_action
import moe.boundless.ui.app.resources.srcs_empty_none_body
import moe.boundless.ui.app.resources.srcs_empty_none_title
import moe.boundless.ui.app.resources.srcs_empty_novels_title
import moe.boundless.ui.app.resources.srcs_language_unknown
import moe.boundless.ui.app.resources.srcs_launch_dismiss
import moe.boundless.ui.app.resources.srcs_launch_hosts
import moe.boundless.ui.app.resources.srcs_launch_updated
import moe.boundless.ui.app.resources.srcs_menu_check_update
import moe.boundless.ui.app.resources.srcs_menu_move_down
import moe.boundless.ui.app.resources.srcs_menu_move_up
import moe.boundless.ui.app.resources.srcs_menu_pin
import moe.boundless.ui.app.resources.srcs_menu_remove
import moe.boundless.ui.app.resources.srcs_menu_settings
import moe.boundless.ui.app.resources.srcs_menu_unpin
import moe.boundless.ui.app.resources.srcs_more_actions
import moe.boundless.ui.app.resources.srcs_notice
import moe.boundless.ui.app.resources.srcs_notice_info
import moe.boundless.ui.app.resources.srcs_pinned
import moe.boundless.ui.app.resources.srcs_remove_confirm
import moe.boundless.ui.app.resources.srcs_remove_message
import moe.boundless.ui.app.resources.srcs_remove_title
import moe.boundless.ui.app.resources.srcs_repo_remove
import moe.boundless.ui.app.resources.srcs_row_subtitle
import moe.boundless.ui.app.resources.srcs_section_installed
import moe.boundless.ui.app.resources.srcs_section_repositories
import moe.boundless.ui.app.resources.srcs_terms_intro
import moe.boundless.ui.app.resources.srcs_terms_progress
import moe.boundless.ui.app.resources.srcs_terms_title
import moe.boundless.ui.app.resources.srcs_title
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintSwipeAction
import moe.boundless.ui.mint.MintSwipeRow
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val ListWidth = 680.dp

/**
 * The Sources page in the Mint look: the installed sources, the update check, the saved repositories with the field that adds one,
 * and the notice. Stateless: it shows [state] and sends [onEvent]. Opening a catalog or a source's settings comes back through the
 * holder's navigation request, which the host performs. Adding a repository asks the reader to accept the terms first.
 */
@Composable
public fun SourcesScreen(
    state: SourcesHomeUiState,
    onEvent: (SourcesHomeEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var menuFor by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<InstalledSourceItem?>(null) }
    var focusAdd by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val addIndex = addRepoIndex(state)
    // The empty state's action: bring the add field into the list, then it takes the focus when it composes.
    LaunchedEffect(focusAdd, addIndex) {
        if (focusAdd) listState.animateScrollToItem(addIndex)
    }
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(SourcesTags.PAGE)) {
        Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
            MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.srcs_back))
            if (!state.isLoaded) {
                // The lists are read once each; until then "nothing installed" would be a lie.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MintSpinner(size = 24.dp) }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        Modifier.widthIn(max = ListWidth).fillMaxSize().testTag(SourcesTags.LIST),
                        state = listState,
                        contentPadding =
                            PaddingValues(
                                start = MintMetrics.Gutter,
                                end = MintMetrics.Gutter,
                                bottom = contentPadding.calculateBottomPadding() + 48.dp,
                            ),
                    ) {
                        sourcesItems(
                            state,
                            onEvent,
                            animate,
                            onMenu = { menuFor = it },
                            onRemove = { removing = it },
                            focusAdd = focusAdd,
                            onFocusAdd = { focusAdd = true },
                            onFocusHandled = { focusAdd = false },
                        )
                    }
                }
            }
        }
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(SourcesHomeEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding()),
            isError = message?.isError == true,
        )
    }
    state.pendingRepo?.let { pending ->
        RepoTermsSheet(
            pending = pending,
            onConfirm = { onEvent(SourcesHomeEvent.ConfirmAddRepo) },
            onCancel = { onEvent(SourcesHomeEvent.CancelAddRepo) },
            animate = animate,
        )
    }
    menuFor?.let { id ->
        val item = state.installed.firstOrNull { it.id == id }
        if (item == null) {
            menuFor = null
        } else {
            SourceMenu(
                item = item,
                onDismiss = { menuFor = null },
                onRemove = { removing = item },
                onEvent = onEvent,
                animate = animate,
            )
        }
    }
    removing?.let { item ->
        MintDialog(
            title = stringResource(Res.string.srcs_remove_title),
            onDismiss = { removing = null },
            message = stringResource(Res.string.srcs_remove_message, item.name),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.srcs_cancel), { removing = null }, tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.srcs_remove_confirm),
                {
                    removing = null
                    onEvent(SourcesHomeEvent.RemoveSource(item.id))
                },
                tone = MintTone.Error,
            )
        }
    }
}

/** Where the add field sits in the list of [sourcesItems], so the empty state can scroll to it. */
internal fun addRepoIndex(state: SourcesHomeUiState): Int {
    var index = 1
    if (state.launchReport != null) index++
    index++
    index++
    index += if (state.installed.isEmpty()) 1 else state.installed.size
    index++
    index++
    index += state.repos.size
    return index
}

private fun androidx.compose.foundation.lazy.LazyListScope.sourcesItems(
    state: SourcesHomeUiState,
    onEvent: (SourcesHomeEvent) -> Unit,
    animate: Boolean,
    onMenu: (String) -> Unit,
    onRemove: (InstalledSourceItem) -> Unit,
    focusAdd: Boolean,
    onFocusAdd: () -> Unit,
    onFocusHandled: () -> Unit,
) {
    item(key = "headline") {
        FittedHeadline(
            stringResource(Res.string.srcs_title),
            Modifier.padding(top = 4.dp, bottom = 8.dp),
            largest = 72.sp,
            animate = animate,
        )
    }
    state.launchReport?.let { report -> item(key = "launch_report") { LaunchReport(report, onEvent) } }
    item(key = "filter") { MediumFilterRow(state.mediumFilter) { onEvent(SourcesHomeEvent.MediumFilterChanged(it)) } }
    item(key = "head_installed") { SourcesHead(stringResource(Res.string.srcs_section_installed)) }
    if (state.installed.isEmpty()) {
        item(key = "empty_installed") {
            if (state.installedCount > 0 && state.mediumFilter != MediumFilter.All) {
                EmptyFiltered(state.mediumFilter) { onEvent(SourcesHomeEvent.MediumFilterChanged(MediumFilter.All)) }
            } else {
                EmptyInstalled(onFocusAdd)
            }
        }
    } else {
        items(state.installed, key = { "source:${it.id}" }) { item -> InstalledRow(item, onMenu, onRemove, onEvent) }
    }
    item(key = "check_updates") { CheckUpdatesRow(state.updateCheck, onEvent) }
    item(key = "head_repos") { SourcesHead(stringResource(Res.string.srcs_section_repositories)) }
    items(state.repos, key = { "repo:${it.url}" }) { repo -> RepoRow(repo, onEvent) }
    item(key = "add_repo") { AddRepoRow(state.addRepoUrl, state.addRepoError, focusAdd, onFocusHandled, onEvent) }
    item(key = "notice") { Notice() }
}

@Composable
private fun EmptyInstalled(onAdd: () -> Unit) {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(stringResource(Res.string.srcs_empty_none_title), style = MintType.title(fonts))
        BasicText(stringResource(Res.string.srcs_empty_none_body), style = MintType.note(fonts))
        Row(Modifier.padding(top = 8.dp)) {
            MintTextAction(stringResource(Res.string.srcs_empty_none_action), onAdd, tone = MintTone.Accent)
        }
    }
    Hairline()
}

@Composable
private fun EmptyFiltered(
    filter: MediumFilter,
    onShowAll: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val title = if (filter == MediumFilter.Novels) Res.string.srcs_empty_novels_title else Res.string.srcs_empty_comics_title
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(stringResource(title), style = MintType.title(fonts))
        BasicText(stringResource(Res.string.srcs_empty_filtered_body), style = MintType.note(fonts))
        Row(Modifier.padding(top = 8.dp)) {
            MintTextAction(stringResource(Res.string.srcs_empty_filtered_action), onShowAll, tone = MintTone.Accent)
        }
    }
    Hairline()
}

@Composable
private fun LaunchReport(
    report: LaunchReportItem,
    onEvent: (SourcesHomeEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(4.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .border(MintMetrics.Hairline, MintColors.Line, shape)
            .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (report.updated > 0) {
            BasicText(pluralStringResource(Res.plurals.srcs_launch_updated, report.updated, report.updated), style = MintType.title(fonts))
        }
        // Two sources can share a name, so a line is keyed by the id.
        for (item in report.widened) {
            BasicText(
                stringResource(Res.string.srcs_launch_hosts, item.sourceName, hostsLine(item.hosts)),
                style = MintType.note(fonts),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            MintTextAction(stringResource(Res.string.srcs_launch_dismiss), { onEvent(SourcesHomeEvent.DismissLaunchReport) })
        }
    }
}

@Composable
private fun InstalledRow(
    item: InstalledSourceItem,
    onMenu: (String) -> Unit,
    onRemove: (InstalledSourceItem) -> Unit,
    onEvent: (SourcesHomeEvent) -> Unit,
) {
    val unknown = stringResource(Res.string.srcs_language_unknown)
    val subtitle =
        listOfNotNull(
            stringResource(Res.string.srcs_row_subtitle, item.version, item.language ?: unknown),
            stringResource(Res.string.srcs_disabled).takeIf { !item.enabled },
        ).joinToString("  ")
    val more = stringResource(Res.string.srcs_more_actions, item.name)
    val swipe =
        listOf(
            MintSwipeAction(stringResource(if (item.pinned) Res.string.srcs_menu_unpin else Res.string.srcs_menu_pin)) {
                onEvent(SourcesHomeEvent.TogglePinned(item.id))
            },
            MintSwipeAction(stringResource(Res.string.srcs_menu_remove), danger = true) { onRemove(item) },
        )
    MintSwipeRow(swipe) { InstalledRowBody(item, subtitle, more, onMenu, onEvent) }
    Hairline()
}

@Composable
private fun InstalledRowBody(
    item: InstalledSourceItem,
    subtitle: String,
    more: String,
    onMenu: (String) -> Unit,
    onEvent: (SourcesHomeEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(SourcesTags.source(item.id))
            .clickable(role = Role.Button) { onEvent(SourcesHomeEvent.OpenSettings(item.id)) }
            .heightIn(min = 64.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SourceIcon(item.icon, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    item.name,
                    Modifier.weight(1f, fill = false),
                    style = MintType.title(fonts),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                RatingTag(item.rating)
                if (item.pinned) MonoLabel(stringResource(Res.string.srcs_pinned), color = MintColors.Dim)
            }
            BasicText(subtitle, style = MintType.note(fonts), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.checkingUpdate) MintSpinner(Modifier.testTag("srcs_checking_${item.id}"), size = 16.dp)
        MintMarkButton(more, { onMenu(item.id) }) { MoreDots() }
    }
}

@Composable
private fun SourceMenu(
    item: InstalledSourceItem,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onEvent: (SourcesHomeEvent) -> Unit,
    animate: Boolean,
) {
    val run = { event: SourcesHomeEvent ->
        onDismiss()
        onEvent(event)
    }
    MintSheet(onDismiss, title = item.name, doneLabel = stringResource(Res.string.srcs_done), animate = animate) {
        MintActionRow(
            stringResource(if (item.pinned) Res.string.srcs_menu_unpin else Res.string.srcs_menu_pin),
            { run(SourcesHomeEvent.TogglePinned(item.id)) },
        )
        MintActionRow(
            stringResource(Res.string.srcs_menu_move_up),
            { run(SourcesHomeEvent.Move(item.id, MoveDirection.Up)) },
            enabled = item.canMoveUp,
        )
        MintActionRow(
            stringResource(Res.string.srcs_menu_move_down),
            { run(SourcesHomeEvent.Move(item.id, MoveDirection.Down)) },
            enabled = item.canMoveDown,
        )
        MintActionRow(
            stringResource(Res.string.srcs_menu_check_update),
            { run(SourcesHomeEvent.CheckForUpdate(item.id)) },
            enabled = !item.checkingUpdate,
        )
        MintActionRow(stringResource(Res.string.srcs_menu_settings), { run(SourcesHomeEvent.OpenSettings(item.id)) })
        MintActionRow(
            stringResource(Res.string.srcs_menu_remove),
            {
                onDismiss()
                onRemove()
            },
        )
    }
}

@Composable
private fun CheckUpdatesRow(
    status: UpdateCheckStatus,
    onEvent: (SourcesHomeEvent) -> Unit,
) {
    if (status == UpdateCheckStatus.Checking) {
        MintLineRow(
            stringResource(Res.string.srcs_checking_updates),
            Modifier.testTag(SourcesTags.CHECK_UPDATES),
        ) { MintSpinner(size = 18.dp) }
    } else {
        MintActionRow(
            stringResource(Res.string.srcs_check_updates),
            { onEvent(SourcesHomeEvent.CheckForUpdates) },
            Modifier.testTag(SourcesTags.CHECK_UPDATES),
        )
    }
    Hairline()
}

@Composable
private fun RepoRow(
    repo: RepoItem,
    onEvent: (SourcesHomeEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(SourcesTags.repo(repo.url))
            .clickable(role = Role.Button) { onEvent(SourcesHomeEvent.OpenRepo(repo.url)) }
            .heightIn(min = 56.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(repo.name, style = MintType.title(fonts), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(repo.url, style = MintType.note(fonts), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MintTextAction(
            stringResource(Res.string.srcs_repo_remove),
            { onEvent(SourcesHomeEvent.RemoveRepo(repo.url)) },
            tone = MintTone.Dim,
        )
    }
    Hairline()
}

/**
 * The address field and its Add action. The field keeps its own text ([addFieldEvents], [addFieldAfterEcho]); [echoed] is what the
 * holder heard last and [error] why it refused. With [requestFocus] set the field takes the focus once and calls [onFocusHandled].
 */
@Composable
private fun AddRepoRow(
    echoed: String,
    error: String?,
    requestFocus: Boolean,
    onFocusHandled: () -> Unit,
    onEvent: (SourcesHomeEvent) -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf(echoed) }
    var submitted by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val handled by rememberUpdatedState(onFocusHandled)
    val send = { submit: Boolean -> addFieldEvents(typed, submit).forEach(onEvent) }
    LaunchedEffect(echoed) { typed = addFieldAfterEcho(typed, submitted, echoed) }
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focus.requestFocus()
            handled()
        }
    }
    val submit = {
        submitted = typed
        send(true)
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        MintTextField(
            value = typed,
            onValueChange = {
                typed = it
                submitted = null
                send(false)
            },
            label = stringResource(Res.string.srcs_add_repo_label),
            placeholder = stringResource(Res.string.srcs_add_repo_hint),
            fieldModifier = Modifier.focusRequester(focus).testTag(SourcesTags.ADD_FIELD),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            trailing = {
                MintTextAction(
                    stringResource(Res.string.srcs_add_repo_button),
                    { submit() },
                    Modifier.testTag(SourcesTags.ADD_BUTTON),
                    tone = MintTone.Accent,
                )
            },
        )
        if (error != null) MintBody(error, Modifier.padding(top = 6.dp), color = MintColors.ErrorInk)
    }
}

@Composable
private fun Notice() {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxWidth().padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(stringResource(Res.string.srcs_notice), style = MintType.body(fonts).copy(color = MintColors.Bone))
        BasicText(stringResource(Res.string.srcs_notice_info), style = MintType.note(fonts))
    }
}

/**
 * The terms a repository is added under: the repository, one check row per statement, how far the reader is, and Add, which stays
 * locked until every statement is ticked. Boundless hosts and reviews nothing, so this is where the reader says they know that.
 */
@Composable
private fun RepoTermsSheet(
    pending: PendingRepoItem,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    animate: Boolean,
) {
    var mask by rememberSaveable(pending.url) { mutableIntStateOf(0) }
    val count = pending.terms.size
    val ready = RepoTermsChecks.allTicked(mask, count)
    val ticked = RepoTermsChecks.tickedCount(mask, count)
    val fonts = LocalMintFonts.current
    MintSheet(
        onCancel,
        title = stringResource(Res.string.srcs_terms_title),
        doneLabel = stringResource(Res.string.srcs_cancel),
        animate = animate,
    ) {
        MintBody(stringResource(Res.string.srcs_terms_intro), Modifier.padding(top = 12.dp))
        Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(pending.name, style = MintType.title(fonts), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(pending.url, style = MintType.note(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Hairline()
        pending.terms.forEachIndexed { index, statement ->
            MintCheckRow(
                statement,
                RepoTermsChecks.isTicked(mask, index),
                { mask = RepoTermsChecks.toggled(mask, index) },
                Modifier.testTag(SourcesTags.terms(index)),
            )
        }
        MonoLabel(stringResource(Res.string.srcs_terms_progress, ticked, count), Modifier.padding(top = 12.dp, bottom = 12.dp))
        if (ready) {
            MintButton(RepoTerms.ADD_LABEL, onConfirm, Modifier.testTag(SourcesTags.TERMS_CONFIRM))
        } else {
            MintTextAction(RepoTerms.ADD_LABEL, {}, Modifier.testTag(SourcesTags.TERMS_CONFIRM), tone = MintTone.Dim, enabled = false)
        }
    }
}
