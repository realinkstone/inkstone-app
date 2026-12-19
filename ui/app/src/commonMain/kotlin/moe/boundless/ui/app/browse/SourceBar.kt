package moe.boundless.ui.app.browse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TagFilterState
import moe.boundless.feature.browse.catalog.CatalogKind
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_back
import moe.boundless.ui.app.resources.browse_bar_filter
import moe.boundless.ui.app.resources.browse_bar_search
import moe.boundless.ui.app.resources.browse_filter_active
import moe.boundless.ui.app.resources.browse_filter_clear
import moe.boundless.ui.app.resources.browse_filter_done
import moe.boundless.ui.app.resources.browse_filter_failed
import moe.boundless.ui.app.resources.browse_filter_first_only
import moe.boundless.ui.app.resources.browse_filter_loading
import moe.boundless.ui.app.resources.browse_filter_none
import moe.boundless.ui.app.resources.browse_filter_open
import moe.boundless.ui.app.resources.browse_filter_retry
import moe.boundless.ui.app.resources.browse_filter_title
import moe.boundless.ui.app.resources.browse_kind_all
import moe.boundless.ui.app.resources.browse_kind_comics
import moe.boundless.ui.app.resources.browse_kind_novels
import moe.boundless.ui.app.resources.browse_kind_only
import moe.boundless.ui.app.resources.browse_search_clear
import moe.boundless.ui.app.resources.browse_search_close
import moe.boundless.ui.app.resources.browse_search_hint
import moe.boundless.ui.app.resources.browse_search_hint_plain
import moe.boundless.ui.app.resources.browse_search_open
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Cross
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** The padding a [MintTextAction] adds beside its words, so the last one in a bar can be pulled back to the gutter. */
internal val ActionInset = 6.dp

/** What the search part of the bar holds. The text lives in the view, so a state arriving late never costs a character. */
@Immutable
internal data class SearchBarModel(
    val open: Boolean,
    val text: String,
    /** Set for the moment after the reader opened the field, so it takes the keyboard. A restored field does not. */
    val focusOnOpen: Boolean,
)

/** What the filter action of the bar looks like: shown while the source may have tags, lit while one is chosen. */
@Immutable
internal data class FilterModel(
    val visible: Boolean,
    val active: Boolean,
)

/**
 * What the bar of a source's page holds and does: the search field, the genre action and its sheet. The text in the field and whether
 * the field and the sheet are open belong to the view, so they live here and not in the state holder.
 */
@Immutable
internal class SourceBrowseBar(
    /** Whether a source that can be browsed is shown, so the bar offers its actions. */
    val ready: Boolean,
    val search: SearchBarModel,
    val filter: FilterModel,
    val hint: String,
    val sheetOpen: Boolean,
    val onSearchOpen: () -> Unit,
    val onSearchClose: () -> Unit,
    val onSearchFocused: () -> Unit,
    val onSearchTextChange: (String) -> Unit,
    val onSearchSubmit: () -> Unit,
    val onFilterOpen: () -> Unit,
    val onSheetDismiss: () -> Unit,
)

/**
 * The bar of the source in [state], or one with nothing in it while there is none (the Boundless page). [key] resets it for another
 * source, so a search typed for one never carries over to the next.
 */
@Composable
internal fun rememberSourceBrowseBar(
    key: String?,
    state: SourceBrowseUiState?,
    onEvent: (SourceBrowseEvent) -> Unit,
): SourceBrowseBar {
    val query = state?.query.orEmpty()
    var searchOpen by rememberSaveable(key) { mutableStateOf(query.isNotEmpty()) }
    var searchText by rememberSaveable(key) { mutableStateOf(query) }
    var focusSearch by remember(key) { mutableStateOf(false) }
    var sheetOpen by rememberSaveable(key) { mutableStateOf(false) }
    val currentQuery by rememberUpdatedState(query)
    val submit: () -> Unit = remember(onEvent) { { searchEventFor(searchText, currentQuery)?.let(onEvent) } }
    val close: () -> Unit =
        remember(onEvent) {
            {
                searchOpen = false
                focusSearch = false
                searchText = ""
                if (currentQuery.isNotEmpty()) onEvent(SourceBrowseEvent.Search(""))
            }
        }
    val change: (String) -> Unit =
        remember(onEvent) {
            { text ->
                searchText = text
                // Clearing the field clears the search at once; typing waits for the search action or the end of focus.
                if (text.isEmpty()) submit()
            }
        }
    val ready = state != null && state.availability == BrowseAvailability.Ready
    return SourceBrowseBar(
        ready = ready,
        search = SearchBarModel(open = searchOpen && ready, text = searchText, focusOnOpen = focusSearch),
        filter =
            FilterModel(
                visible = ready && state.tags.showsFilterButton,
                active = state?.tags?.selectedIds?.isNotEmpty() == true,
            ),
        hint = state?.source?.name.orEmpty(),
        sheetOpen = sheetOpen && ready,
        onSearchOpen = {
            searchOpen = true
            focusSearch = true
        },
        onSearchClose = close,
        onSearchFocused = { focusSearch = false },
        onSearchTextChange = change,
        onSearchSubmit = submit,
        onFilterOpen = { sheetOpen = true },
        onSheetDismiss = { sheetOpen = false },
    )
}

/**
 * The bar of Browse and of a source's own page: the title in mono, shown once the headline of the page has scrolled away
 * ([titleShown]), or the search field when it is open, then Search and Filter as quiet text actions for a source. With [onBack] an
 * arrow leads the bar. While the field is open the arrow at its start closes and clears it, and Filter stays, since a search is
 * narrowed by it.
 */
@Composable
internal fun BrowseBar(
    title: String,
    bar: SourceBrowseBar?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    titleShown: Boolean = true,
    kind: CatalogKind? = null,
    onKind: (CatalogKind) -> Unit = {},
    kindAllowsAll: Boolean = true,
) {
    val searching = bar?.search?.open == true
    Row(
        modifier
            .fillMaxWidth()
            .height(MintMetrics.BarHeight)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching) {
            SearchField(bar, Modifier.weight(1f))
        } else {
            if (onBack != null) {
                MintMarkButton(
                    stringResource(Res.string.browse_back),
                    onBack,
                    Modifier.testTag(BrowseTags.BACK),
                    contentAlignment = Alignment.CenterStart,
                ) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
            }
            BarTitle(title, titleShown, Modifier.weight(1f))
            if (kind != null) KindToggle(kind, onKind, kindAllowsAll)
            if (bar != null && bar.ready) {
                MintTextAction(
                    stringResource(Res.string.browse_bar_search),
                    bar.onSearchOpen,
                    Modifier.testTag(BrowseTags.SEARCH_TOGGLE),
                    description = stringResource(Res.string.browse_search_open),
                )
            }
        }
        if (bar != null && bar.filter.visible) {
            MintTextAction(
                stringResource(Res.string.browse_bar_filter),
                bar.onFilterOpen,
                Modifier.testTag(BrowseTags.FILTER_BUTTON),
                dot = bar.filter.active,
                description = stringResource(if (bar.filter.active) Res.string.browse_filter_active else Res.string.browse_filter_open),
            )
        }
    }
}

/**
 * Comics and Novels: one chosen shows only that kind in the accent. On a catalogue of many sources ([allowsAll]) chosen again shows
 * both; a source of both kinds is always one or the other.
 */
@Composable
private fun KindToggle(
    kind: CatalogKind,
    onKind: (CatalogKind) -> Unit,
    allowsAll: Boolean,
) {
    for ((option, words) in listOf(
        CatalogKind.Comics to Res.string.browse_kind_comics,
        CatalogKind.Novels to Res.string.browse_kind_novels,
    )) {
        val name = stringResource(words)
        val on = kind == option
        MintTextAction(
            name,
            {
                when {
                    !on -> onKind(option)
                    allowsAll -> onKind(CatalogKind.All)
                }
            },
            Modifier.testTag(BrowseTags.kind(option.name)),
            tone =
                when {
                    on -> MintTone.Accent
                    kind == CatalogKind.All -> MintTone.Bone
                    else -> MintTone.Dim
                },
            description =
                when {
                    on && allowsAll -> stringResource(Res.string.browse_kind_all)
                    on -> name
                    else -> stringResource(Res.string.browse_kind_only, name)
                },
        )
    }
}

@Composable
internal fun BarTitle(
    title: String,
    shown: Boolean,
    modifier: Modifier,
) {
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(TITLE_FADE_MS), label = "browseBarTitle")
    Column(
        modifier
            .graphicsLayer { alpha = fade }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
    ) {
        MonoLabel(title, Modifier.semantics { heading() }, MintColors.Bone)
    }
}

private const val TITLE_FADE_MS = 180

/** The search field of a source's page in place of its title: its text, its hint and its actions are the bar's. */
@Composable
private fun SearchField(
    bar: SourceBrowseBar,
    modifier: Modifier,
) {
    val named = stringResource(Res.string.browse_search_hint, bar.hint)
    val placeholder = if (bar.hint.isEmpty()) stringResource(Res.string.browse_search_hint_plain) else named
    BarSearchField(
        text = bar.search.text,
        placeholder = placeholder,
        focusOnOpen = bar.search.focusOnOpen,
        onFocused = bar.onSearchFocused,
        onTextChange = bar.onSearchTextChange,
        onSubmit = bar.onSearchSubmit,
        onClose = bar.onSearchClose,
        modifier = modifier,
    )
}

/**
 * The search field in place of the title, with the arrow that closes it at its start. The text is the view's and is sent on the
 * keyboard's search action or when it is emptied: [onTextChange] only moves the text. Escape closes it. [focusOnOpen] is set for the
 * moment after the reader opened the field, so it takes the keyboard, and [onFocused] says it did.
 */
@Composable
internal fun BarSearchField(
    text: String,
    placeholder: String,
    focusOnOpen: Boolean,
    onFocused: () -> Unit,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val currentSubmit by rememberUpdatedState(onSubmit)
    val currentClose by rememberUpdatedState(onClose)
    val clear = stringResource(Res.string.browse_search_clear)
    LaunchedEffect(focusOnOpen) {
        if (focusOnOpen) {
            focusRequester.requestFocus()
            onFocused()
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        MintMarkButton(
            stringResource(Res.string.browse_search_close),
            onClose,
            Modifier.testTag(BrowseTags.SEARCH_CLOSE),
            contentAlignment = Alignment.CenterStart,
        ) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
        MintTextField(
            value = text,
            onValueChange = onTextChange,
            modifier =
                Modifier.weight(1f).onPreviewKeyEvent { event ->
                    val escape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
                    if (escape) currentClose()
                    escape
                },
            placeholder = placeholder,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
                KeyboardActions(
                    onSearch = {
                        currentSubmit()
                        focusManager.clearFocus()
                    },
                ),
            fieldModifier = Modifier.focusRequester(focusRequester).testTag(BrowseTags.SEARCH),
            trailing =
                if (text.isEmpty()) {
                    null
                } else {
                    {
                        MintMarkButton(clear, { onTextChange("") }, Modifier.testTag(BrowseTags.SEARCH_CLEAR)) {
                            Cross(MintColors.Dim, Modifier.size(11.dp))
                        }
                    }
                },
        )
    }
}

/** The genre sheet of [bar], asking the holder for the tags as it opens. The holder ignores it while they are loaded or loading. */
@Composable
internal fun SourceBrowseSheet(
    bar: SourceBrowseBar,
    state: SourceBrowseUiState,
    onEvent: (SourceBrowseEvent) -> Unit,
    animate: Boolean,
) {
    LaunchedEffect(bar.sheetOpen) { if (bar.sheetOpen) onEvent(SourceBrowseEvent.LoadTags) }
    if (bar.sheetOpen) TagFilterSheet(tags = state.tags, onEvent = onEvent, onDismiss = bar.onSheetDismiss, animate = animate)
}

/** The genres of a source as rows with a square to tick: what the source declares, and what the reader chose. */
@Composable
internal fun TagFilterSheet(
    tags: TagFilterState,
    onEvent: (SourceBrowseEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    val body = tagSheetBody(tags)
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(BrowseTags.TAG_SHEET),
        title = stringResource(Res.string.browse_filter_title),
        animate = animate,
        headerActions = {
            if (tags.selectedIds.isNotEmpty()) {
                MintTextAction(
                    stringResource(Res.string.browse_filter_clear),
                    { onEvent(SourceBrowseEvent.ClearTags) },
                    Modifier.testTag(BrowseTags.TAG_CLEAR),
                )
            }
            MintTextAction(stringResource(Res.string.browse_filter_done), onDismiss, tone = MintTone.Accent)
        },
    ) {
        when (body) {
            TagSheetBody.Loading -> {
                SheetNote(stringResource(Res.string.browse_filter_loading))
            }

            TagSheetBody.NoFilters -> {
                SheetNote(stringResource(Res.string.browse_filter_none))
            }

            TagSheetBody.Failed -> {
                SheetNote(stringResource(Res.string.browse_filter_failed))
                MintTextAction(
                    stringResource(Res.string.browse_filter_retry),
                    { onEvent(SourceBrowseEvent.LoadTags) },
                    Modifier.testTag(BrowseTags.TAG_RETRY),
                )
            }

            is TagSheetBody.Choices -> {
                if (body.firstOnlyNote) SheetNote(stringResource(Res.string.browse_filter_first_only))
                tags.available.forEach { tag ->
                    MintCheckRow(
                        text = tag.label,
                        checked = tag.id in tags.selectedIds,
                        onChange = { onEvent(SourceBrowseEvent.ToggleTag(tag.id)) },
                        modifier = Modifier.testTag(BrowseTags.tag(tag.id)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetNote(text: String) {
    BasicText(
        text,
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 18.sp),
    )
}
