package moe.boundless.ui.app.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_bar_filter
import moe.boundless.ui.app.resources.library_bar_more
import moe.boundless.ui.app.resources.library_bar_move
import moe.boundless.ui.app.resources.library_bar_remove
import moe.boundless.ui.app.resources.library_bar_search
import moe.boundless.ui.app.resources.library_bar_sort
import moe.boundless.ui.app.resources.library_filters_active
import moe.boundless.ui.app.resources.library_filters_open
import moe.boundless.ui.app.resources.library_header_checking
import moe.boundless.ui.app.resources.library_header_narrowed
import moe.boundless.ui.app.resources.library_header_titles
import moe.boundless.ui.app.resources.library_more_open
import moe.boundless.ui.app.resources.library_search_clear
import moe.boundless.ui.app.resources.library_search_close
import moe.boundless.ui.app.resources.library_search_hint
import moe.boundless.ui.app.resources.library_search_open
import moe.boundless.ui.app.resources.library_selection_cancel
import moe.boundless.ui.app.resources.library_selection_count
import moe.boundless.ui.app.resources.library_sort_open
import moe.boundless.ui.app.resources.library_title
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Cross
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The padding a [MintTextAction] adds beside its words, so the last one in a bar can be pulled back to the gutter. */
private val ActionInset = 6.dp

/** What the search part of the bar holds. The text lives in the view, so a state arriving late never costs a character. */
@Immutable
internal data class LibrarySearchModel(
    val open: Boolean,
    val text: String,
    /** Set for the moment after the reader opened the field, so it takes the keyboard. A restored field does not. */
    val focusOnOpen: Boolean,
)

/** The callbacks of the bar. Built once per `onEvent`, so the bar skips when nothing it shows changed. */
@Immutable
internal class LibraryBarActions(
    val onSearchOpen: () -> Unit,
    val onSearchClose: () -> Unit,
    /** The field took the keyboard the reader asked for, so a later fresh composition of it must not ask again. */
    val onSearchFocused: () -> Unit,
    /** The field took or lost the keyboard focus: while it has it, the keys type and are not the Library's. */
    val onSearchFocusChange: (Boolean) -> Unit,
    val onSearchTextChange: (String) -> Unit,
    val onSearchSubmit: () -> Unit,
    val onSortOpen: () -> Unit,
    val onFiltersOpen: () -> Unit,
    val onMoreOpen: () -> Unit,
)

/**
 * The bar of the Library: its name in mono with the count line under it once the headline of the page has scrolled away (the
 * [titleShown] says so), or the search field when it is open, then Search, Sort, Filter and More as quiet text actions. While the
 * field is open the arrow at its start closes and clears it, and Sort and Filter stay, since a search is narrowed by them.
 */
@Composable
internal fun LibraryBar(
    header: HeaderText?,
    search: LibrarySearchModel,
    filtersActive: Boolean,
    actions: LibraryBarActions,
    modifier: Modifier = Modifier,
    titleShown: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(MintMetrics.BarHeight)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (search.open) {
            SearchField(search, actions, Modifier.weight(1f))
        } else {
            LibraryTitle(header, titleShown, Modifier.weight(1f))
            MintTextAction(
                stringResource(Res.string.library_bar_search),
                actions.onSearchOpen,
                Modifier.testTag(LibraryTags.SEARCH_TOGGLE),
                description = stringResource(Res.string.library_search_open),
            )
        }
        MintTextAction(
            stringResource(Res.string.library_bar_sort),
            actions.onSortOpen,
            Modifier.testTag(LibraryTags.SORT_BUTTON),
            description = stringResource(Res.string.library_sort_open),
        )
        MintTextAction(
            stringResource(Res.string.library_bar_filter),
            actions.onFiltersOpen,
            Modifier.testTag(LibraryTags.FILTER_BUTTON),
            dot = filtersActive,
            description =
                stringResource(if (filtersActive) Res.string.library_filters_active else Res.string.library_filters_open),
        )
        if (!search.open) {
            MintTextAction(
                stringResource(Res.string.library_bar_more),
                actions.onMoreOpen,
                Modifier.testTag(LibraryTags.MORE_BUTTON),
                description = stringResource(Res.string.library_more_open),
            )
        }
    }
}

@Composable
private fun LibraryTitle(
    header: HeaderText?,
    shown: Boolean,
    modifier: Modifier,
) {
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(TITLE_FADE_MS), label = "libraryBarTitle")
    Column(
        modifier
            .graphicsLayer { alpha = fade }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
    ) {
        MonoLabel(stringResource(Res.string.library_title), Modifier.semantics { heading() }, MintColors.Bone)
        if (header != null) MonoLabel(headerText(header))
    }
}

private const val TITLE_FADE_MS = 180

/** The words of a header: "12 titles", "5+ of 40" or "Checking 3 of 20". */
@Composable
internal fun headerText(header: HeaderText): String =
    when (header) {
        is HeaderText.Titles -> pluralStringResource(Res.plurals.library_header_titles, header.count, header.count)
        is HeaderText.Narrowed -> stringResource(Res.string.library_header_narrowed, header.shownText, header.total)
        is HeaderText.Checking -> stringResource(Res.string.library_header_checking, header.done, header.total)
    }

/**
 * The search field in place of the title. The text is the view's and is sent when it settles or on the keyboard's search action:
 * [LibraryBarActions.onSearchTextChange] only moves the text, and the screen sends the event. Escape closes it.
 */
@Composable
private fun SearchField(
    search: LibrarySearchModel,
    actions: LibraryBarActions,
    modifier: Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val currentSubmit by rememberUpdatedState(actions.onSearchSubmit)
    val currentClose by rememberUpdatedState(actions.onSearchClose)
    val clear = stringResource(Res.string.library_search_clear)
    LaunchedEffect(search.focusOnOpen) {
        if (search.focusOnOpen) {
            focusRequester.requestFocus()
            actions.onSearchFocused()
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        MintMarkButton(
            stringResource(Res.string.library_search_close),
            actions.onSearchClose,
            Modifier.testTag(LibraryTags.SEARCH_CLOSE),
            contentAlignment = Alignment.CenterStart,
        ) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
        MintTextField(
            value = search.text,
            onValueChange = actions.onSearchTextChange,
            modifier =
                Modifier.weight(1f).onPreviewKeyEvent { event ->
                    val escape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
                    if (escape) currentClose()
                    escape
                },
            placeholder = stringResource(Res.string.library_search_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
                KeyboardActions(
                    onSearch = {
                        currentSubmit()
                        focusManager.clearFocus()
                    },
                ),
            fieldModifier =
                Modifier
                    .focusRequester(focusRequester)
                    .onFocusChanged { actions.onSearchFocusChange(it.isFocused) }
                    .testTag(LibraryTags.SEARCH),
            trailing =
                if (search.text.isEmpty()) {
                    null
                } else {
                    {
                        MintMarkButton(clear, { actions.onSearchTextChange("") }, Modifier.testTag(LibraryTags.SEARCH_CLEAR)) {
                            Cross(MintColors.Dim, Modifier.size(11.dp))
                        }
                    }
                },
        )
    }
}

/** The callbacks of the selection bar. [onRemove] only asks the reader first, so it sends no event itself. */
@Immutable
internal class SelectionBarActions(
    val onClose: () -> Unit,
    val onMoveToCategory: () -> Unit,
    val onRemove: () -> Unit,
    val onMore: () -> Unit,
)

/**
 * The bar of selection mode: a cross at its start that cancels the selection, the count, then Move, Remove and More, which opens
 * the rest of the actions in a sheet. While a bulk action runs, [enabled] turns them all off but the cross.
 */
@Composable
internal fun LibrarySelectionBar(
    count: Int,
    enabled: SelectionActions,
    actions: SelectionBarActions,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(MintMetrics.BarHeight)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset)
            .testTag(LibraryTags.SELECTION_BAR),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MintMarkButton(
            stringResource(Res.string.library_selection_cancel),
            actions.onClose,
            Modifier.testTag(LibraryTags.SELECTION_CLOSE),
            contentAlignment = Alignment.CenterStart,
        ) { Cross(MintColors.Bone, Modifier.size(14.dp)) }
        MonoLabel(
            pluralStringResource(Res.plurals.library_selection_count, count, count),
            Modifier.weight(1f).testTag(LibraryTags.SELECTION_COUNT),
            MintColors.Bone,
        )
        MintTextAction(
            stringResource(Res.string.library_bar_move),
            actions.onMoveToCategory,
            Modifier.testTag(LibraryTags.SELECTION_MOVE),
            enabled = enabled.moveToCategory,
        )
        MintTextAction(
            stringResource(Res.string.library_bar_remove),
            actions.onRemove,
            Modifier.testTag(LibraryTags.SELECTION_REMOVE),
            enabled = enabled.remove,
        )
        MintTextAction(
            stringResource(Res.string.library_bar_more),
            actions.onMore,
            Modifier.testTag(LibraryTags.SELECTION_MORE),
            description = stringResource(Res.string.library_more_open),
        )
    }
}
