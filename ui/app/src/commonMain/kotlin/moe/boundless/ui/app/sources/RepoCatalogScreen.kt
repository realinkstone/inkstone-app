package moe.boundless.ui.app.sources

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.sources.MediumFilter
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.LanguageOrder
import moe.boundless.feature.sources.catalog.ListingInstallStatus
import moe.boundless.feature.sources.catalog.ListingRow
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogUiState
import moe.boundless.ui.app.browse.StateColumn
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.srcs_back
import moe.boundless.ui.app.resources.srcs_catalog_empty_repo
import moe.boundless.ui.app.resources.srcs_catalog_failed
import moe.boundless.ui.app.resources.srcs_catalog_failed_title
import moe.boundless.ui.app.resources.srcs_catalog_hidden_body
import moe.boundless.ui.app.resources.srcs_catalog_hidden_title
import moe.boundless.ui.app.resources.srcs_catalog_no_matches
import moe.boundless.ui.app.resources.srcs_catalog_order
import moe.boundless.ui.app.resources.srcs_catalog_order_az
import moe.boundless.ui.app.resources.srcs_catalog_order_count
import moe.boundless.ui.app.resources.srcs_catalog_order_off
import moe.boundless.ui.app.resources.srcs_catalog_order_title
import moe.boundless.ui.app.resources.srcs_catalog_refresh
import moe.boundless.ui.app.resources.srcs_catalog_retry
import moe.boundless.ui.app.resources.srcs_catalog_search_clear
import moe.boundless.ui.app.resources.srcs_catalog_search_hint
import moe.boundless.ui.app.resources.srcs_catalog_show_all
import moe.boundless.ui.app.resources.srcs_done
import moe.boundless.ui.app.resources.srcs_install
import moe.boundless.ui.app.resources.srcs_install_description
import moe.boundless.ui.app.resources.srcs_installed_description
import moe.boundless.ui.app.resources.srcs_installed_label
import moe.boundless.ui.app.resources.srcs_installed_other_repo
import moe.boundless.ui.app.resources.srcs_installing
import moe.boundless.ui.app.resources.srcs_language_unknown
import moe.boundless.ui.app.resources.srcs_listing_subtitle
import moe.boundless.ui.app.resources.srcs_open_settings
import moe.boundless.ui.app.resources.srcs_update
import moe.boundless.ui.app.resources.srcs_update_description
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.SweepStrip
import org.jetbrains.compose.resources.stringResource

/** Why a ready catalog has no rows to list. The three say different things and offer different ways out. */
internal enum class CatalogEmpty {
    /** The repository published nothing. */
    RepositoryEmpty,

    /** It published sources, and the content gate keeps every one of them out. */
    HiddenByGate,

    /** Some can be shown, and the search or the medium filter matches none. */
    NoMatches,
}

/** What the area under the search field shows. */
internal sealed interface CatalogBody {
    data object Loading : CatalogBody

    data object Failed : CatalogBody

    /** The list of rows. While a refresh runs the rows stay and a thin bar says so. */
    data class Listing(
        val refreshing: Boolean,
    ) : CatalogBody

    data class Empty(
        val reason: CatalogEmpty,
    ) : CatalogBody
}

/** What the catalog shows for this state. */
internal fun catalogBody(state: RepoCatalogUiState): CatalogBody =
    when {
        state.phase == CatalogPhase.Failed -> CatalogBody.Failed
        state.rows.isNotEmpty() -> CatalogBody.Listing(refreshing = state.phase == CatalogPhase.Loading)
        state.phase == CatalogPhase.Loading -> CatalogBody.Loading
        state.totalListed == 0 && state.hiddenRestricted > 0 -> CatalogBody.Empty(CatalogEmpty.HiddenByGate)
        state.totalListed == 0 -> CatalogBody.Empty(CatalogEmpty.RepositoryEmpty)
        else -> CatalogBody.Empty(CatalogEmpty.NoMatches)
    }

/** Whether the search or the medium filter is narrowing the list, which is when "no matches" has something to undo. */
internal fun RepoCatalogUiState.isNarrowed(): Boolean = query.isNotBlank() || mediumFilter != MediumFilter.All

/**
 * The event a tap on a row's status sends, or null when there is nothing to do: an installed source and one that is installing are
 * not buttons. An update is the same event as an install.
 */
internal fun ListingRow.tapEvent(): RepoCatalogEvent? =
    when (status) {
        ListingInstallStatus.NotInstalled, ListingInstallStatus.UpdateAvailable -> RepoCatalogEvent.Install(id)
        ListingInstallStatus.Installed, ListingInstallStatus.Installing -> null
    }

private val ListWidth = 680.dp

/**
 * One repository's catalog in the Mint look: its name, a search field, then its sources with the status of each. Stateless: it shows
 * [state], sends [onEvent], and asks the host to go [onBack] or to [onOpenSettings] (a screen cannot switch tabs by itself). The search
 * text lives here and is sent as it changes, so the state arriving late never costs a character.
 */
@Composable
public fun RepoCatalogScreen(
    state: RepoCatalogUiState,
    onEvent: (RepoCatalogEvent) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    searchFocus: FocusRequester? = null,
) {
    var queryText by rememberSaveable { mutableStateOf(state.query) }
    var ordering by remember { mutableStateOf(false) }
    // A restored screen can come back with the old text while the holder was made again, so the holder is told once.
    LaunchedEffect(Unit) {
        if (queryText != state.query) onEvent(RepoCatalogEvent.QueryChanged(queryText))
    }
    val setQuery: (String) -> Unit = { text ->
        queryText = text
        onEvent(RepoCatalogEvent.QueryChanged(text))
    }
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(SourcesTags.CATALOG_PAGE)) {
        Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
            MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.srcs_back)) {
                MintTextAction(
                    stringResource(Res.string.srcs_catalog_order),
                    { ordering = true },
                    dot = state.languageOrder != LanguageOrder.Off,
                )
                MintTextAction(stringResource(Res.string.srcs_catalog_refresh), { onEvent(RepoCatalogEvent.Refresh) })
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = ListWidth).fillMaxSize()) {
                    FittedHeadline(
                        state.repoName,
                        Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 4.dp, bottom = 8.dp),
                        largest = 48.sp,
                        animate = animate,
                    )
                    SearchField(queryText, setQuery, searchFocus)
                    MediumFilterRow(
                        state.mediumFilter,
                        CATALOG_FILTER,
                        Modifier.padding(horizontal = MintMetrics.Gutter),
                    ) { onEvent(RepoCatalogEvent.MediumFilterChanged(it)) }
                    Content(
                        state,
                        onEvent,
                        animate,
                        contentPadding.calculateBottomPadding(),
                        onClearSearch = { setQuery("") },
                        onOpenSettings = onOpenSettings,
                    )
                }
            }
        }
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(RepoCatalogEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding()),
            isError = message?.isError == true,
        )
    }
    if (ordering) {
        OrderSheet(state.languageOrder, { ordering = false }, onEvent, animate)
    }
}

@Composable
private fun SearchField(
    text: String,
    onTextChange: (String) -> Unit,
    focus: FocusRequester?,
) {
    val clear = stringResource(Res.string.srcs_catalog_search_clear)
    MintTextField(
        value = text,
        onValueChange = onTextChange,
        modifier = Modifier.padding(horizontal = MintMetrics.Gutter),
        placeholder = stringResource(Res.string.srcs_catalog_search_hint),
        fieldModifier = Modifier.testTag(SourcesTags.CATALOG_SEARCH).let { if (focus != null) it.focusRequester(focus) else it },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { }),
        trailing = {
            if (text.isNotEmpty()) {
                MintTextAction(clear, { onTextChange("") }, Modifier.semantics { contentDescription = clear }, tone = MintTone.Dim)
            }
        },
    )
}

@Composable
private fun Content(
    state: RepoCatalogUiState,
    onEvent: (RepoCatalogEvent) -> Unit,
    animate: Boolean,
    bottomInset: Dp,
    onClearSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val onInstall: (ListingRow) -> Unit = remember(onEvent) { { row -> row.tapEvent()?.let(onEvent) } }
    when (val body = catalogBody(state)) {
        CatalogBody.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MintSpinner(size = 24.dp) }
        }

        CatalogBody.Failed -> {
            val error = state.error ?: ScreenError(stringResource(Res.string.srcs_catalog_failed), ErrorKind.Network)
            StateColumn(
                headline = stringResource(Res.string.srcs_catalog_failed_title),
                note = error.message.ifBlank { stringResource(Res.string.srcs_catalog_failed) },
            ) { MintButton(stringResource(Res.string.srcs_catalog_retry), { onEvent(RepoCatalogEvent.Refresh) }) }
        }

        is CatalogBody.Empty -> {
            EmptyState(body.reason, state, onEvent, onClearSearch, onOpenSettings)
        }

        is CatalogBody.Listing -> {
            Column(Modifier.fillMaxSize()) {
                if (body.refreshing) SweepStrip(animate, Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter, vertical = 8.dp))
                LazyColumn(
                    Modifier.fillMaxSize().testTag(SourcesTags.CATALOG_LIST),
                    contentPadding =
                        PaddingValues(start = MintMetrics.Gutter, end = MintMetrics.Gutter, bottom = bottomInset + 48.dp),
                ) {
                    items(state.rows, key = { it.id }) { row ->
                        Column {
                            row.groupTitle?.let { LanguageHead(it, row.groupCount) }
                            ListingItem(row, onInstall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(
    reason: CatalogEmpty,
    state: RepoCatalogUiState,
    onEvent: (RepoCatalogEvent) -> Unit,
    onClearSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    when (reason) {
        CatalogEmpty.RepositoryEmpty -> {
            StateColumn(headline = stringResource(Res.string.srcs_catalog_empty_repo))
        }

        CatalogEmpty.HiddenByGate -> {
            StateColumn(
                headline = stringResource(Res.string.srcs_catalog_hidden_title),
                note = stringResource(Res.string.srcs_catalog_hidden_body),
            ) { MintButton(stringResource(Res.string.srcs_open_settings), onOpenSettings) }
        }

        CatalogEmpty.NoMatches -> {
            // A search is undone by clearing it; with only the medium filter narrowing, by showing all kinds.
            val searching = state.query.isNotBlank()
            StateColumn(headline = stringResource(Res.string.srcs_catalog_no_matches)) {
                if (state.isNarrowed()) {
                    MintButton(
                        stringResource(if (searching) Res.string.srcs_catalog_search_clear else Res.string.srcs_catalog_show_all),
                        { if (searching) onClearSearch() else onEvent(RepoCatalogEvent.MediumFilterChanged(MediumFilter.All)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageHead(
    title: String,
    count: Int,
) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        MonoLabel("$title  $count", Modifier.padding(bottom = 6.dp))
        Hairline()
    }
}

/** One source a repository lists: its icon, name with the rating, kind, language and version, a description, and its status. */
@Composable
private fun ListingItem(
    row: ListingRow,
    onInstall: (ListingRow) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val unknown = stringResource(Res.string.srcs_language_unknown)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(vertical = 12.dp)
            .testTag("srcs_catalog_${row.id}"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SourceIcon(row.icon, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    row.name,
                    Modifier.weight(1f, fill = false),
                    style = MintType.title(fonts),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                RatingTag(row.rating)
            }
            BasicText(
                stringResource(
                    Res.string.srcs_listing_subtitle,
                    stringResource(row.medium.labelRes()),
                    row.language ?: unknown,
                    row.version,
                ),
                style = MintType.note(fonts),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val description = row.description
            if (!description.isNullOrEmpty()) {
                BasicText(description, style = MintType.note(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (row.installedFromOtherRepo) {
                BasicText(stringResource(Res.string.srcs_installed_other_repo), style = MintType.note(fonts))
            }
        }
        Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.CenterEnd) { Status(row, onInstall) }
    }
    Hairline()
}

@Composable
private fun Status(
    row: ListingRow,
    onInstall: (ListingRow) -> Unit,
) {
    val tag = Modifier.testTag(SourcesTags.install(row.id))
    when (row.status) {
        ListingInstallStatus.NotInstalled -> {
            MintTextAction(
                stringResource(Res.string.srcs_install),
                { onInstall(row) },
                tag,
                tone = MintTone.Accent,
                description = stringResource(Res.string.srcs_install_description, row.name),
            )
        }

        ListingInstallStatus.UpdateAvailable -> {
            MintTextAction(
                stringResource(Res.string.srcs_update),
                { onInstall(row) },
                tag,
                tone = MintTone.Accent,
                dot = true,
                description = stringResource(Res.string.srcs_update_description, row.name, row.installedVersion.orEmpty()),
            )
        }

        ListingInstallStatus.Installed -> {
            val description = stringResource(Res.string.srcs_installed_description, row.installedVersion ?: row.version)
            MonoLabel(stringResource(Res.string.srcs_installed_label), tag.semantics { contentDescription = description })
        }

        ListingInstallStatus.Installing -> {
            val description = stringResource(Res.string.srcs_installing)
            MintSpinner(tag.semantics { contentDescription = description }, size = 20.dp)
        }
    }
}

@Composable
private fun OrderSheet(
    selected: LanguageOrder,
    onDismiss: () -> Unit,
    onEvent: (RepoCatalogEvent) -> Unit,
    animate: Boolean,
) {
    val words =
        mapOf(
            LanguageOrder.Off to stringResource(Res.string.srcs_catalog_order_off),
            LanguageOrder.Alphabetical to stringResource(Res.string.srcs_catalog_order_az),
            LanguageOrder.ByCount to stringResource(Res.string.srcs_catalog_order_count),
        )
    MintSheet(
        onDismiss,
        title = stringResource(Res.string.srcs_catalog_order_title),
        doneLabel = stringResource(Res.string.srcs_done),
        animate = animate,
    ) {
        LanguageOrder.entries.forEach { order ->
            MintOptionRow(
                words[order].orEmpty(),
                order == selected,
                {
                    onDismiss()
                    onEvent(RepoCatalogEvent.LanguageOrderChanged(order))
                },
            )
        }
    }
}
