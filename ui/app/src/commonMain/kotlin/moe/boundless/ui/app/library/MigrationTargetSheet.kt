package moe.boundless.ui.app.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.library.migration.MigrationSetupEvent
import moe.boundless.feature.library.migration.MigrationSetupUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.migrate_cancel
import moe.boundless.ui.app.resources.migrate_carry_cover
import moe.boundless.ui.app.resources.migrate_carry_cover_note
import moe.boundless.ui.app.resources.migrate_carry_history
import moe.boundless.ui.app.resources.migrate_carry_history_note
import moe.boundless.ui.app.resources.migrate_carry_progress
import moe.boundless.ui.app.resources.migrate_carry_progress_note
import moe.boundless.ui.app.resources.migrate_carry_trackers
import moe.boundless.ui.app.resources.migrate_carry_trackers_note
import moe.boundless.ui.app.resources.migrate_deep_search
import moe.boundless.ui.app.resources.migrate_deep_search_note
import moe.boundless.ui.app.resources.migrate_loading
import moe.boundless.ui.app.resources.migrate_many
import moe.boundless.ui.app.resources.migrate_none
import moe.boundless.ui.app.resources.migrate_removal_note
import moe.boundless.ui.app.resources.migrate_section_carry
import moe.boundless.ui.app.resources.migrate_section_search
import moe.boundless.ui.app.resources.migrate_section_sources
import moe.boundless.ui.app.resources.migrate_suggested
import moe.boundless.ui.app.resources.migrate_title
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the "Migrate to" sheet, shared by every platform's tests. */
public object MigrationTargetTags {
    public const val SHEET: String = "migration_target_sheet"
    public const val LOADING: String = "migration_target_loading"
    public const val EMPTY: String = "migration_target_empty"
    public const val DEEP_SEARCH: String = "migration_deep_search"
    public const val CARRY_PROGRESS: String = "migration_carry_progress"
    public const val CARRY_HISTORY: String = "migration_carry_history"
    public const val CARRY_TRACKERS: String = "migration_carry_trackers"
    public const val CARRY_COVER: String = "migration_carry_cover"

    /** The tag of the row of the source [id]. */
    public fun target(id: String): String = "migration_target_$id"
}

/**
 * "Migrate to": the options of the next run and the installed sources the titles can move to. A tap on a source ends the sheet with
 * [onPick]; nothing is changed until the migration page's Move is confirmed. The holder lives with the platform.
 */
@Composable
public fun MigrationTargetSheet(
    state: MigrationSetupUiState,
    onEvent: (MigrationSetupEvent) -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean = true,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(MigrationTargetTags.SHEET),
        title = stringResource(Res.string.migrate_title),
        doneLabel = stringResource(Res.string.migrate_cancel),
        animate = animate,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Note(pluralStringResource(Res.plurals.migrate_many, state.titleCount, state.titleCount), Modifier.padding(top = 12.dp))
            if (!state.isLoaded) {
                MonoLabel(
                    stringResource(Res.string.migrate_loading),
                    Modifier.padding(vertical = 18.dp).testTag(MigrationTargetTags.LOADING),
                )
            } else if (state.targets.isEmpty()) {
                Note(stringResource(Res.string.migrate_none), Modifier.padding(top = 8.dp).testTag(MigrationTargetTags.EMPTY))
            } else {
                Options(state, onEvent)
                Section(stringResource(Res.string.migrate_section_sources))
                state.targets.forEach { target ->
                    key(target.id) {
                        MintActionRow(
                            text = target.name,
                            onClick = { onPick(target.id) },
                            modifier = Modifier.testTag(MigrationTargetTags.target(target.id)),
                            note = if (target.suggested) stringResource(Res.string.migrate_suggested) else null,
                        )
                    }
                }
                Note(stringResource(Res.string.migrate_removal_note), Modifier.padding(top = 10.dp))
            }
        }
    }
}

@Composable
private fun Options(
    state: MigrationSetupUiState,
    onEvent: (MigrationSetupEvent) -> Unit,
) {
    val options = state.options
    Section(stringResource(Res.string.migrate_section_search))
    MintToggleRow(
        title = stringResource(Res.string.migrate_deep_search),
        checked = options.deepSearch,
        onChange = { onEvent(MigrationSetupEvent.SetDeepSearch(it)) },
        modifier = Modifier.testTag(MigrationTargetTags.DEEP_SEARCH),
        note = stringResource(Res.string.migrate_deep_search_note),
    )
    Section(stringResource(Res.string.migrate_section_carry))
    MintToggleRow(
        title = stringResource(Res.string.migrate_carry_progress),
        checked = options.carryReadProgress,
        onChange = { onEvent(MigrationSetupEvent.SetCarryReadProgress(it)) },
        modifier = Modifier.testTag(MigrationTargetTags.CARRY_PROGRESS),
        note = stringResource(Res.string.migrate_carry_progress_note),
    )
    MintToggleRow(
        title = stringResource(Res.string.migrate_carry_history),
        checked = options.carryHistory,
        onChange = { onEvent(MigrationSetupEvent.SetCarryHistory(it)) },
        modifier = Modifier.testTag(MigrationTargetTags.CARRY_HISTORY),
        note = stringResource(Res.string.migrate_carry_history_note),
    )
    MintToggleRow(
        title = stringResource(Res.string.migrate_carry_trackers),
        checked = options.carryTrackerLinks,
        onChange = { onEvent(MigrationSetupEvent.SetCarryTrackerLinks(it)) },
        modifier = Modifier.testTag(MigrationTargetTags.CARRY_TRACKERS),
        note = stringResource(Res.string.migrate_carry_trackers_note),
    )
    MintToggleRow(
        title = stringResource(Res.string.migrate_carry_cover),
        checked = options.carryCustomCover,
        onChange = { onEvent(MigrationSetupEvent.SetCarryCustomCover(it)) },
        modifier = Modifier.testTag(MigrationTargetTags.CARRY_COVER),
        note = stringResource(Res.string.migrate_carry_cover_note),
    )
}

@Composable
private fun Section(text: String) {
    MonoLabel(text, Modifier.padding(top = 22.dp, bottom = 2.dp).semantics { heading() })
}

@Composable
private fun Note(
    text: String,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    BasicText(text, modifier, style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 19.sp))
}
