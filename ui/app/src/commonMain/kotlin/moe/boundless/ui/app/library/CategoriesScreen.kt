package moe.boundless.ui.app.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoriesUiState
import moe.boundless.feature.library.CategoryRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.categories_add_hint
import moe.boundless.ui.app.resources.categories_all_tab
import moe.boundless.ui.app.resources.categories_all_tab_note
import moe.boundless.ui.app.resources.categories_ascending
import moe.boundless.ui.app.resources.categories_cancel
import moe.boundless.ui.app.resources.categories_collapse
import moe.boundless.ui.app.resources.categories_create
import moe.boundless.ui.app.resources.categories_create_description
import moe.boundless.ui.app.resources.categories_delete
import moe.boundless.ui.app.resources.categories_delete_message
import moe.boundless.ui.app.resources.categories_delete_title
import moe.boundless.ui.app.resources.categories_descending
import moe.boundless.ui.app.resources.categories_done
import moe.boundless.ui.app.resources.categories_empty
import moe.boundless.ui.app.resources.categories_expand
import moe.boundless.ui.app.resources.categories_hidden
import moe.boundless.ui.app.resources.categories_move_down
import moe.boundless.ui.app.resources.categories_move_up
import moe.boundless.ui.app.resources.categories_name_label
import moe.boundless.ui.app.resources.categories_not_checked
import moe.boundless.ui.app.resources.categories_rename
import moe.boundless.ui.app.resources.categories_rename_title
import moe.boundless.ui.app.resources.categories_section_new
import moe.boundless.ui.app.resources.categories_section_shelves
import moe.boundless.ui.app.resources.categories_show
import moe.boundless.ui.app.resources.categories_sort
import moe.boundless.ui.app.resources.categories_sort_title
import moe.boundless.ui.app.resources.categories_sort_value
import moe.boundless.ui.app.resources.categories_title
import moe.boundless.ui.app.resources.categories_title_count
import moe.boundless.ui.app.resources.categories_track
import moe.boundless.ui.app.resources.categories_uncategorized_note
import moe.boundless.ui.app.resources.library_sort_descending
import moe.boundless.ui.app.resources.library_tab_uncategorized
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of Manage Categories, shared by every platform's tests. */
public object CategoriesTags {
    public const val SCREEN: String = "categories_screen"
    public const val LOADING: String = "categories_loading"
    public const val ERROR: String = "categories_error"
    public const val EMPTY: String = "categories_empty"
    public const val ADD_FIELD: String = "categories_add_field"
    public const val ADD_BUTTON: String = "categories_add_button"
    public const val INPUT_ERROR: String = "categories_input_error"
    public const val ALL_TAB: String = "categories_all_tab"
    public const val UNCATEGORIZED: String = "categories_uncategorized"
    public const val RENAME_FIELD: String = "categories_rename_field"
    public const val RENAME_CONFIRM: String = "categories_rename_confirm"
    public const val RENAME_CANCEL: String = "categories_rename_cancel"
    public const val DELETE_CONFIRM: String = "categories_delete_confirm"
    public const val DELETE_CANCEL: String = "categories_delete_cancel"
    public const val SORT_SHEET: String = "categories_sort_sheet"
    public const val SORT_DESCENDING: String = "categories_sort_descending"

    public fun row(id: String): String = "categories_row_$id"

    public fun toggle(id: String): String = "categories_toggle_$id"

    public fun track(id: String): String = "categories_track_$id"

    public fun show(id: String): String = "categories_show_$id"

    public fun sort(id: String): String = "categories_sort_$id"

    public fun rename(id: String): String = "categories_rename_$id"

    public fun moveUp(id: String): String = "categories_move_up_$id"

    public fun moveDown(id: String): String = "categories_move_down_$id"

    public fun delete(id: String): String = "categories_delete_$id"

    public fun sortMode(mode: CategorySortMode): String = "categories_sort_mode_${mode.name}"
}

/**
 * Manage Categories in Mint: the field that adds a category, the All tab switch, each category with its options (check for updates,
 * show in the Library, its own sort) and its Rename, Move up, Move down and Delete, and Uncategorized with its count. It keeps which
 * row is open and which dialog is up; the holder keeps the rest.
 */
@Composable
public fun CategoriesScreen(
    state: CategoriesUiState,
    onEvent: (CategoriesEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var sortingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameSent by rememberSaveable { mutableStateOf<String?>(null) }
    val rows = state.categories
    val ids = remember(rows) { rows.map { it.id } }
    val renaming = rows.firstOrNull { it.id == renamingId }
    val deleting = rows.firstOrNull { it.id == deletingId }
    val sorting = rows.firstOrNull { it.id == sortingId }
    // A shelf that went away takes its dialog with it, and a rename that went through closes its own.
    LaunchedEffect(renamingId, renaming == null) {
        if (renamingId != null && renaming == null) {
            renamingId = null
            renameSent = null
        }
    }
    LaunchedEffect(deletingId, deleting == null) { if (deletingId != null && deleting == null) deletingId = null }
    LaunchedEffect(sortingId, sorting == null) { if (sortingId != null && sorting == null) sortingId = null }
    LaunchedEffect(renaming?.name, renameSent) {
        if (CategoriesRules.renameDone(renaming?.name, renameSent)) {
            renamingId = null
            renameSent = null
        }
    }
    Box(modifier.fillMaxSize().testTag(CategoriesTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.categories_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded && state.error == null) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp).testTag(CategoriesTags.LOADING), contentAlignment = Alignment.Center) {
                    MintSpinner()
                }
                return@MintSettingsPage
            }
            state.error?.let { MintBody(it.message, Modifier.testTag(CategoriesTags.ERROR), MintColors.Error) }
            MintSection(stringResource(Res.string.categories_section_new))
            AddField(rows.size, if (renamingId == null) state.inputError else null, onEvent)
            MintToggleRow(
                stringResource(Res.string.categories_all_tab),
                state.showAllTab,
                { onEvent(CategoriesEvent.SetShowAllTab(it)) },
                Modifier.testTag(CategoriesTags.ALL_TAB),
                note = if (CategoriesRules.allTabNote(state.showAllTab, rows)) stringResource(Res.string.categories_all_tab_note) else null,
            )
            MintSection(stringResource(Res.string.categories_section_shelves))
            if (rows.isEmpty()) {
                MintBody(stringResource(Res.string.categories_empty), Modifier.testTag(CategoriesTags.EMPTY), MintColors.Dim)
            }
            rows.forEachIndexed { index, row ->
                key(row.id) {
                    ShelfRow(
                        row = row,
                        canUp = CategoriesRules.canMoveUp(index),
                        canDown = CategoriesRules.canMoveDown(index, rows.size),
                        expanded = expandedId == row.id,
                        onToggle = { expandedId = if (expandedId == row.id) null else row.id },
                        onEvent = onEvent,
                        onSort = { sortingId = row.id },
                        onRename = {
                            onEvent(CategoriesEvent.ClearInputError)
                            renameSent = null
                            renamingId = row.id
                        },
                        onMove = { delta -> CategoriesRules.movedBy(ids, row.id, delta)?.let { onEvent(CategoriesEvent.Reorder(it)) } },
                        onDelete = { deletingId = row.id },
                    )
                    Hairline()
                }
            }
            MintLineRow(
                stringResource(Res.string.library_tab_uncategorized),
                Modifier.testTag(CategoriesTags.UNCATEGORIZED),
                note = stringResource(Res.string.categories_uncategorized_note),
            ) {
                MonoLabel(
                    pluralStringResource(Res.plurals.categories_title_count, state.uncategorizedCount, state.uncategorizedCount),
                    color = MintColors.Body,
                )
            }
        }
        if (renaming != null) {
            key(renaming.id) {
                RenameDialog(
                    renaming.name,
                    state.inputError,
                    { name ->
                        renameSent = name
                        onEvent(CategoriesEvent.Rename(renaming.id, name))
                    },
                    { onEvent(CategoriesEvent.ClearInputError) },
                    {
                        renamingId = null
                        renameSent = null
                    },
                    animate,
                )
            }
        }
        if (deleting != null) {
            MintDialog(
                stringResource(Res.string.categories_delete_title),
                { deletingId = null },
                message = stringResource(Res.string.categories_delete_message, deleting.name),
                animate = animate,
            ) {
                MintTextAction(
                    stringResource(Res.string.categories_cancel),
                    { deletingId = null },
                    Modifier.testTag(CategoriesTags.DELETE_CANCEL),
                    tone = MintTone.Dim,
                )
                MintTextAction(
                    stringResource(Res.string.categories_delete),
                    {
                        deletingId = null
                        onEvent(CategoriesEvent.Delete(deleting.id))
                    },
                    Modifier.testTag(CategoriesTags.DELETE_CONFIRM),
                    tone = MintTone.Error,
                )
            }
        }
        if (sorting != null) {
            SortSheet(
                sorting,
                { mode, descending -> onEvent(CategoriesEvent.SetSort(sorting.id, mode, descending)) },
                { sortingId = null },
                animate,
            )
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(CategoriesEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

/** The field that creates a category at the end of the rail. A refusal shows under it until the text changes. */
@Composable
private fun AddField(
    shelfCount: Int,
    inputError: String?,
    onEvent: (CategoriesEvent) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var seen by remember { mutableIntStateOf(shelfCount) }
    LaunchedEffect(shelfCount) {
        if (CategoriesRules.shouldClearAddField(seen, shelfCount)) name = ""
        seen = shelfCount
    }
    val create = { if (name.isNotBlank()) onEvent(CategoriesEvent.Create(name)) }
    val description = stringResource(Res.string.categories_create_description)
    MintTextField(
        value = name,
        onValueChange = {
            name = it
            if (inputError != null) onEvent(CategoriesEvent.ClearInputError)
        },
        placeholder = stringResource(Res.string.categories_add_hint),
        isError = inputError != null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { create() }),
        fieldModifier = Modifier.testTag(CategoriesTags.ADD_FIELD),
        trailing = {
            MintTextAction(
                stringResource(Res.string.categories_create),
                create,
                Modifier.testTag(CategoriesTags.ADD_BUTTON),
                tone = MintTone.Accent,
                enabled = name.isNotBlank(),
                description = description,
            )
        },
    )
    if (inputError != null) MintBody(inputError, Modifier.testTag(CategoriesTags.INPUT_ERROR), MintColors.Error)
}

/** One category: its name and count, and when open its options and actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShelfRow(
    row: CategoryRow,
    canUp: Boolean,
    canDown: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEvent: (CategoriesEvent) -> Unit,
    onSort: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val status = CategoriesRules.statusOf(row)
    val parts = ArrayList<String>(3)
    parts.add(pluralStringResource(Res.plurals.categories_title_count, status.titleCount, status.titleCount))
    if (status.hidden) parts.add(stringResource(Res.string.categories_hidden))
    if (status.notChecked) parts.add(stringResource(Res.string.categories_not_checked))
    Column(Modifier.testTag(CategoriesTags.row(row.id))) {
        MintActionRow(
            row.name,
            onToggle,
            Modifier.testTag(CategoriesTags.toggle(row.id)),
            trailing = if (expanded) "↑" else "↓",
            note = parts.joinToString(". "),
        )
        if (expanded) {
            MintToggleRow(
                stringResource(Res.string.categories_track),
                row.trackUpdates,
                { onEvent(CategoriesEvent.SetTrackUpdates(row.id, it)) },
                Modifier.testTag(CategoriesTags.track(row.id)),
            )
            MintToggleRow(
                stringResource(Res.string.categories_show),
                row.showInLibrary,
                { onEvent(CategoriesEvent.SetShowInLibrary(row.id, it)) },
                Modifier.testTag(CategoriesTags.show(row.id)),
            )
            MintActionRow(
                stringResource(Res.string.categories_sort),
                onSort,
                Modifier.testTag(CategoriesTags.sort(row.id)),
                trailing = "→",
                note = sortText(CategoriesRules.summaryOf(row)),
            )
            FlowRow(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MintTextAction(
                    stringResource(Res.string.categories_rename),
                    onRename,
                    Modifier.testTag(CategoriesTags.rename(row.id)),
                    tone = MintTone.Accent,
                )
                MintTextAction(
                    stringResource(Res.string.categories_move_up),
                    { onMove(-1) },
                    Modifier.testTag(CategoriesTags.moveUp(row.id)),
                    tone = MintTone.Accent,
                    enabled = canUp,
                )
                MintTextAction(
                    stringResource(Res.string.categories_move_down),
                    { onMove(1) },
                    Modifier.testTag(CategoriesTags.moveDown(row.id)),
                    tone = MintTone.Accent,
                    enabled = canDown,
                )
                MintTextAction(
                    stringResource(Res.string.categories_delete),
                    onDelete,
                    Modifier.testTag(CategoriesTags.delete(row.id)),
                    tone = MintTone.Error,
                )
            }
        }
    }
}

/** "Title, ascending", "Random" or "Library default". */
@Composable
private fun sortText(summary: SortSummary): String {
    val mode = stringResource(CategoriesRules.label(summary.mode))
    return when (summary.descending) {
        null -> mode
        true -> stringResource(Res.string.categories_sort_value, mode, stringResource(Res.string.categories_descending))
        false -> stringResource(Res.string.categories_sort_value, mode, stringResource(Res.string.categories_ascending))
    }
}

/** Renames a category. [onSubmit] gets the trimmed name; the screen closes the dialog when the category has it, so a refusal stays. */
@Composable
private fun RenameDialog(
    currentName: String,
    inputError: String?,
    onSubmit: (String) -> Unit,
    onEdited: () -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    var text by rememberSaveable { mutableStateOf(currentName) }
    val submit = {
        val submission = CategoriesRules.renameSubmission(text, currentName)
        if (submission == null) onDismiss() else onSubmit(submission)
    }
    MintDialog(
        stringResource(Res.string.categories_rename_title),
        onDismiss,
        animate = animate,
        content = {
            MintTextField(
                value = text,
                onValueChange = {
                    text = it
                    if (inputError != null) onEdited()
                },
                label = stringResource(Res.string.categories_name_label),
                isError = inputError != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                fieldModifier = Modifier.testTag(CategoriesTags.RENAME_FIELD),
            )
            if (inputError != null) MintBody(inputError, Modifier.testTag(CategoriesTags.INPUT_ERROR), MintColors.Error)
        },
    ) {
        MintTextAction(
            stringResource(Res.string.categories_cancel),
            onDismiss,
            Modifier.testTag(CategoriesTags.RENAME_CANCEL),
            tone = MintTone.Dim,
        )
        MintTextAction(
            stringResource(Res.string.categories_rename),
            { submit() },
            Modifier.testTag(CategoriesTags.RENAME_CONFIRM),
            tone = MintTone.Accent,
            enabled = text.isNotBlank(),
        )
    }
}

/** A category's own sort: the modes offered, and for a mode that has one, a switch for the direction. Each choice is sent at once. */
@Composable
private fun SortSheet(
    row: CategoryRow,
    onSet: (CategorySortMode, Boolean) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    MintSheet(
        onDismiss,
        Modifier.testTag(CategoriesTags.SORT_SHEET),
        title = stringResource(Res.string.categories_sort_title, row.name),
        doneLabel = stringResource(Res.string.categories_done),
        animate = animate,
    ) {
        for (mode in CategoriesRules.sortChoices(row.sortMode)) {
            MintOptionRow(
                stringResource(CategoriesRules.label(mode)),
                mode == row.sortMode,
                { onSet(mode, row.sortDescending) },
                Modifier.testTag(CategoriesTags.sortMode(mode)),
            )
        }
        if (CategoriesRules.hasDirection(row.sortMode)) {
            MintToggleRow(
                stringResource(Res.string.library_sort_descending),
                row.sortDescending,
                { onSet(row.sortMode, it) },
                Modifier.testTag(CategoriesTags.SORT_DESCENDING),
            )
        }
    }
}
