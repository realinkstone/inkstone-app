package moe.boundless.ui.app.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.feature.library.AssignRow
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.assign_cancel
import moe.boundless.ui.app.resources.assign_create
import moe.boundless.ui.app.resources.assign_create_description
import moe.boundless.ui.app.resources.assign_empty
import moe.boundless.ui.app.resources.assign_loading
import moe.boundless.ui.app.resources.assign_new_hint
import moe.boundless.ui.app.resources.assign_note
import moe.boundless.ui.app.resources.assign_save
import moe.boundless.ui.app.resources.assign_state_off
import moe.boundless.ui.app.resources.assign_state_on
import moe.boundless.ui.app.resources.assign_state_some
import moe.boundless.ui.app.resources.assign_title
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintTriCheckRow
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.SweepStrip
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the category assignment sheet, shared by every platform's tests. */
public object AssignTags {
    public const val SHEET: String = "assign_sheet"
    public const val LIST: String = "assign_list"
    public const val SAVE: String = "assign_save"
    public const val CANCEL: String = "assign_cancel"
    public const val FIELD: String = "assign_field"
    public const val CREATE: String = "assign_create"
    public const val LOADING: String = "assign_loading"
    public const val ERROR: String = "assign_error"
    public const val EMPTY: String = "assign_empty"

    /** The tag of the row of the category [id]. */
    public fun row(id: String): String = "assign_row_$id"
}

/** The rules of the category assignment sheet. */
internal object AssignRules {
    /**
     * The tick a row shows. What the reader tapped (the row's target) wins over what is stored: true is ticked and false is not. A row
     * not tapped shows where the titles are now: all of them, some of them, or none.
     */
    fun checkState(row: AssignRow): ToggleableState =
        when (row.target) {
            true -> {
                ToggleableState.On
            }

            false -> {
                ToggleableState.Off
            }

            null -> {
                when (row.membership) {
                    CategoryMembership.All -> ToggleableState.On
                    CategoryMembership.Some -> ToggleableState.Indeterminate
                    CategoryMembership.None -> ToggleableState.Off
                }
            }
        }

    /** The words a screen reader gets for the tick of [row], alongside its name. */
    fun description(row: AssignRow): StringResource =
        when (checkState(row)) {
            ToggleableState.On -> Res.string.assign_state_on
            ToggleableState.Indeterminate -> Res.string.assign_state_some
            ToggleableState.Off -> Res.string.assign_state_off
        }

    /** Save needs the categories and the memberships read, and does nothing twice. */
    fun canSave(state: CategoryAssignUiState): Boolean = state.isLoaded && !state.isSaving && !state.done

    /** The new category field empties when a category was added, which is what a successful create does to the rows. */
    fun shouldClearField(
        previousRows: Int,
        rows: Int,
    ): Boolean = rows > previousRows
}

/**
 * The category sheet: a tick row for each category with a dash where only some of the titles are on it, a field that makes a new
 * category and ticks it, and Save in the header. The holder lives with the platform, which closes the sheet through [onDismiss] on
 * Cancel, on a tap outside, and once the state says it is done.
 */
@Composable
public fun CategoryAssignSheet(
    state: CategoryAssignUiState,
    onEvent: (CategoryAssignEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean = true,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(AssignTags.SHEET),
        title = stringResource(Res.string.assign_title),
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.assign_cancel), onDismiss, Modifier.testTag(AssignTags.CANCEL), tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.assign_save),
                { onEvent(CategoryAssignEvent.Save) },
                Modifier.testTag(AssignTags.SAVE),
                tone = MintTone.Accent,
                enabled = AssignRules.canSave(state),
            )
        },
    ) {
        AssignBody(state, onEvent, animate)
    }
}

@Composable
private fun AssignBody(
    state: CategoryAssignUiState,
    onEvent: (CategoryAssignEvent) -> Unit,
    animate: Boolean,
) {
    if (state.isSaving) SweepStrip(animate, Modifier.fillMaxWidth())
    Note(pluralStringResource(Res.plurals.assign_note, state.titleCount, state.titleCount))
    if (!state.isLoaded) {
        MonoLabel(stringResource(Res.string.assign_loading), Modifier.padding(vertical = 18.dp).testTag(AssignTags.LOADING))
    } else if (state.rows.isEmpty()) {
        Note(stringResource(Res.string.assign_empty), Modifier.testTag(AssignTags.EMPTY))
    } else {
        Column(Modifier.fillMaxWidth().testTag(AssignTags.LIST)) {
            state.rows.forEach { row ->
                key(row.id) {
                    MintTriCheckRow(
                        text = row.name,
                        state = AssignRules.checkState(row),
                        onClick = { onEvent(CategoryAssignEvent.Toggle(row.id)) },
                        modifier = Modifier.testTag(AssignTags.row(row.id)),
                        description = stringResource(AssignRules.description(row)),
                    )
                }
            }
        }
    }
    NewCategoryField(state.rows.size, state.inputError, enabled = !state.isSaving, onEvent)
    val error = state.error
    if (error != null) Note(error.message, Modifier.testTag(AssignTags.ERROR), MintColors.Error)
}

/** The field that makes a new category and ticks it. A refusal ("already exists") shows under the field until the text changes. */
@Composable
private fun NewCategoryField(
    rowCount: Int,
    inputError: String?,
    enabled: Boolean,
    onEvent: (CategoryAssignEvent) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var seenRows by remember { mutableIntStateOf(rowCount) }
    LaunchedEffect(rowCount) {
        if (AssignRules.shouldClearField(seenRows, rowCount)) name = ""
        seenRows = rowCount
    }
    val create = { if (name.isNotBlank()) onEvent(CategoryAssignEvent.CreateAndTick(name)) }
    val description = stringResource(Res.string.assign_create_description)
    MintTextField(
        value = name,
        onValueChange = {
            name = it
            if (inputError != null) onEvent(CategoryAssignEvent.ClearInputError)
        },
        modifier = Modifier.padding(top = 10.dp),
        placeholder = stringResource(Res.string.assign_new_hint),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { create() }),
        fieldModifier = Modifier.testTag(AssignTags.FIELD),
        trailing = {
            MintTextAction(
                stringResource(Res.string.assign_create),
                create,
                Modifier.testTag(AssignTags.CREATE),
                tone = MintTone.Accent,
                enabled = enabled && name.isNotBlank(),
                description = description,
            )
        },
    )
    if (inputError != null) Note(inputError, Modifier.testTag(AssignTags.ERROR), MintColors.Error)
}

@Composable
private fun Note(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MintColors.Dim,
) {
    val fonts = LocalMintFonts.current
    BasicText(
        text,
        modifier.padding(top = 10.dp, bottom = 4.dp),
        style = MintType.body(fonts).copy(color = color, fontSize = 13.sp, lineHeight = 19.sp),
    )
}
