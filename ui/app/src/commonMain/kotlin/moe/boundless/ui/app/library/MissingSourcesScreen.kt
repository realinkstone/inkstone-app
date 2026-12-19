package moe.boundless.ui.app.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.missing.MatchKind
import moe.boundless.feature.library.missing.MissingRowStatus
import moe.boundless.feature.library.missing.MissingSourceRow
import moe.boundless.feature.library.missing.MissingSourcesEvent
import moe.boundless.feature.library.missing.MissingSourcesPhase
import moe.boundless.feature.library.missing.MissingSourcesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.missing_add_repo
import moe.boundless.ui.app.resources.missing_empty_body
import moe.boundless.ui.app.resources.missing_empty_title
import moe.boundless.ui.app.resources.missing_failed
import moe.boundless.ui.app.resources.missing_found_in
import moe.boundless.ui.app.resources.missing_install
import moe.boundless.ui.app.resources.missing_install_all
import moe.boundless.ui.app.resources.missing_install_none
import moe.boundless.ui.app.resources.missing_installing
import moe.boundless.ui.app.resources.missing_intro
import moe.boundless.ui.app.resources.missing_migrate
import moe.boundless.ui.app.resources.missing_no_repos
import moe.boundless.ui.app.resources.missing_not_found
import moe.boundless.ui.app.resources.missing_replacement
import moe.boundless.ui.app.resources.missing_replacement_installed
import moe.boundless.ui.app.resources.missing_rescan
import moe.boundless.ui.app.resources.missing_title
import moe.boundless.ui.app.resources.missing_titles
import moe.boundless.ui.app.resources.missing_unreachable
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Missing Sources page, shared by every platform's tests. */
public object MissingSourcesTags {
    public const val SCREEN: String = "missing_sources_screen"
    public const val LOADING: String = "missing_sources_loading"
    public const val FAILED: String = "missing_sources_failed"
    public const val LIST: String = "missing_sources_list"
    public const val INSTALL_ALL: String = "missing_sources_install_all"
    public const val RESCAN: String = "missing_sources_rescan"
    public const val ADD_REPO: String = "missing_sources_add_repo"
    public const val EMPTY: String = "missing_sources_empty"

    public fun row(id: String): String = "missing_sources_row_$id"

    public fun install(id: String): String = "missing_sources_install_$id"

    public fun migrate(id: String): String = "missing_sources_migrate_$id"
}

/**
 * The Missing Sources page in Mint: the sources the Library has titles of and this device lacks, what the saved repositories offer for
 * each, and Install, Install all and Migrate. [onOpenSources] opens the repositories page; [onOpenMigration] gets the titles and the
 * replacement when a Migrate is asked for, and the request is acknowledged so coming back does not open it again.
 */
@Composable
public fun MissingSourcesScreen(
    state: MissingSourcesUiState,
    onEvent: (MissingSourcesEvent) -> Unit,
    onBack: (() -> Unit)?,
    onOpenSources: () -> Unit,
    onOpenMigration: (List<String>, String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    LaunchedEffect(state.migrate?.id) {
        state.migrate?.let {
            onOpenMigration(it.titleKeys, it.targetId)
            onEvent(MissingSourcesEvent.MigrateHandled(it.id))
        }
    }
    Box(modifier.fillMaxSize().testTag(MissingSourcesTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.missing_title), onBack, Modifier, contentPadding, animate) {
            when {
                state.phase == MissingSourcesPhase.Failed -> {
                    MintBody(
                        state.error ?: stringResource(Res.string.missing_failed),
                        Modifier.testTag(MissingSourcesTags.FAILED),
                        MintColors.Error,
                    )
                }

                state.phase == MissingSourcesPhase.Scanning && state.rows.isEmpty() -> {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 40.dp).testTag(MissingSourcesTags.LOADING),
                        contentAlignment = Alignment.Center,
                    ) { MintSpinner() }
                }

                else -> {
                    Header(state, onEvent, onOpenSources)
                    Column(Modifier.testTag(MissingSourcesTags.LIST)) {
                        for (row in state.rows) key(row.sourceId) { SourceRow(row, onEvent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: MissingSourcesUiState,
    onEvent: (MissingSourcesEvent) -> Unit,
    onOpenSources: () -> Unit,
) {
    if (state.rows.isEmpty()) {
        Column(Modifier.testTag(MissingSourcesTags.EMPTY)) {
            MintSection(stringResource(Res.string.missing_empty_title))
            MintBody(stringResource(Res.string.missing_empty_body), color = MintColors.Dim)
        }
        return
    }
    MintBody(stringResource(Res.string.missing_intro), color = MintColors.Dim)
    if (state.repoCount == 0) {
        MintBody(stringResource(Res.string.missing_no_repos), color = MintColors.Dim)
        MintTextAction(
            stringResource(Res.string.missing_add_repo),
            onOpenSources,
            Modifier.testTag(MissingSourcesTags.ADD_REPO),
            tone = MintTone.Accent,
        )
    }
    if (state.unreachable > 0) {
        MintBody(pluralStringResource(Res.plurals.missing_unreachable, state.unreachable, state.unreachable), color = MintColors.Dim)
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MintTextAction(
            stringResource(Res.string.missing_rescan),
            { onEvent(MissingSourcesEvent.Rescan) },
            Modifier.testTag(MissingSourcesTags.RESCAN),
            tone = MintTone.Accent,
            enabled = !state.isBusy,
        )
    }
    val count = state.installableInPlace
    Box(Modifier.padding(top = 14.dp, bottom = 6.dp).testTag(MissingSourcesTags.INSTALL_ALL)) {
        if (count > 0 && !state.isBusy) {
            MintButton(pluralStringResource(Res.plurals.missing_install_all, count, count), { onEvent(MissingSourcesEvent.InstallAll) })
        } else {
            MonoLabel(stringResource(Res.string.missing_install_none))
        }
    }
}

/** One missing source: its name and title count, what the repositories offer for it, and the action that applies. */
@Composable
private fun SourceRow(
    row: MissingSourceRow,
    onEvent: (MissingSourcesEvent) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag(MissingSourcesTags.row(row.sourceId))) {
        MintLineRow(
            row.label,
            note = pluralStringResource(Res.plurals.missing_titles, row.titleCount, row.titleCount),
        ) {
            when {
                row.canMigrate -> {
                    MintTextAction(
                        stringResource(Res.string.missing_migrate),
                        { onEvent(MissingSourcesEvent.Migrate(row.sourceId)) },
                        Modifier.testTag(MissingSourcesTags.migrate(row.sourceId)),
                        tone = MintTone.Accent,
                    )
                }

                row.status == MissingRowStatus.Installing -> {
                    MonoLabel(stringResource(Res.string.missing_installing))
                }

                row.canInstall -> {
                    MintTextAction(
                        stringResource(Res.string.missing_install),
                        { onEvent(MissingSourcesEvent.Install(row.sourceId)) },
                        Modifier.testTag(MissingSourcesTags.install(row.sourceId)),
                        tone = MintTone.Accent,
                    )
                }
            }
        }
        MintBody(detailOf(row), color = toneOf(row))
        Hairline()
    }
}

private fun toneOf(row: MissingSourceRow): Color =
    when {
        row.status == MissingRowStatus.Failed -> MintColors.Error
        row.match == null -> MintColors.Dim
        else -> MintColors.Body
    }

@Composable
private fun detailOf(row: MissingSourceRow): String {
    row.error?.takeIf { row.status == MissingRowStatus.Failed }?.let { return it }
    val match = row.match ?: return stringResource(Res.string.missing_not_found)
    return when {
        match.kind == MatchKind.SameSource -> stringResource(Res.string.missing_found_in, match.repoName)
        row.replacementInstalled -> stringResource(Res.string.missing_replacement_installed, match.sourceName)
        else -> stringResource(Res.string.missing_replacement, match.sourceName, match.repoName)
    }
}
