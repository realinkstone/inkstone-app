package moe.boundless.ui.app.settings.upcoming

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.feature.library.tabs.UpcomingSettingsEvent
import moe.boundless.feature.library.tabs.UpcomingSettingsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.upcoming_all_listed
import moe.boundless.ui.app.resources.upcoming_backlog
import moe.boundless.ui.app.resources.upcoming_backlog_caption
import moe.boundless.ui.app.resources.upcoming_backlog_caption_off
import moe.boundless.ui.app.resources.upcoming_backlog_off
import moe.boundless.ui.app.resources.upcoming_done
import moe.boundless.ui.app.resources.upcoming_filters
import moe.boundless.ui.app.resources.upcoming_hidden
import moe.boundless.ui.app.resources.upcoming_hidden_count
import moe.boundless.ui.app.resources.upcoming_hidden_help
import moe.boundless.ui.app.resources.upcoming_hidden_none
import moe.boundless.ui.app.resources.upcoming_horizon
import moe.boundless.ui.app.resources.upcoming_horizon_caption
import moe.boundless.ui.app.resources.upcoming_horizon_days
import moe.boundless.ui.app.resources.upcoming_how
import moe.boundless.ui.app.resources.upcoming_late
import moe.boundless.ui.app.resources.upcoming_late_off
import moe.boundless.ui.app.resources.upcoming_late_on
import moe.boundless.ui.app.resources.upcoming_pinned
import moe.boundless.ui.app.resources.upcoming_pinned_off
import moe.boundless.ui.app.resources.upcoming_pinned_on
import moe.boundless.ui.app.resources.upcoming_predict
import moe.boundless.ui.app.resources.upcoming_quality
import moe.boundless.ui.app.resources.upcoming_quality_any
import moe.boundless.ui.app.resources.upcoming_quality_any_caption
import moe.boundless.ui.app.resources.upcoming_quality_clockwork
import moe.boundless.ui.app.resources.upcoming_quality_clockwork_caption
import moe.boundless.ui.app.resources.upcoming_quality_steady
import moe.boundless.ui.app.resources.upcoming_quality_steady_caption
import moe.boundless.ui.app.resources.upcoming_reset
import moe.boundless.ui.app.resources.upcoming_reset_note
import moe.boundless.ui.app.resources.upcoming_sections
import moe.boundless.ui.app.resources.upcoming_shelves
import moe.boundless.ui.app.resources.upcoming_shelves_help
import moe.boundless.ui.app.resources.upcoming_shelves_note
import moe.boundless.ui.app.resources.upcoming_show_again
import moe.boundless.ui.app.resources.upcoming_show_all_again
import moe.boundless.ui.app.resources.upcoming_some_listed
import moe.boundless.ui.app.resources.upcoming_sources
import moe.boundless.ui.app.resources.upcoming_sources_help
import moe.boundless.ui.app.resources.upcoming_sources_note
import moe.boundless.ui.app.resources.upcoming_stalled
import moe.boundless.ui.app.resources.upcoming_stalled_off
import moe.boundless.ui.app.resources.upcoming_stalled_on
import moe.boundless.ui.app.resources.upcoming_started
import moe.boundless.ui.app.resources.upcoming_started_off
import moe.boundless.ui.app.resources.upcoming_started_on
import moe.boundless.ui.app.resources.upcoming_title
import moe.boundless.ui.app.resources.upcoming_titles
import moe.boundless.ui.app.resources.upcoming_uncategorized
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Upcoming settings page. */
public object UpcomingSettingsTags {
    public const val SCREEN: String = "upcoming_settings_screen"
    public const val SHELVES: String = "upcoming_shelves"
    public const val SOURCES: String = "upcoming_sources"
    public const val HIDDEN: String = "upcoming_hidden"
    public const val RESET: String = "upcoming_reset"
}

private enum class UpcomingSheet { Shelves, Sources, Hidden }

/** The Upcoming settings page in Mint: what the tab predicts and what it leaves out. */
@Composable
public fun UpcomingSettingsScreen(
    state: UpcomingSettingsUiState,
    onEvent: (UpcomingSettingsEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var sheet by remember { mutableStateOf<UpcomingSheet?>(null) }
    Box(modifier.testTag(UpcomingSettingsTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.upcoming_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            val settings = state.settings
            MintSection(stringResource(Res.string.upcoming_predict))
            MonoLabel(stringResource(Res.string.upcoming_horizon), Modifier.padding(top = 6.dp), MintColors.Body)
            MintBody(stringResource(Res.string.upcoming_horizon_caption, settings.horizonDays), color = MintColors.Dim)
            val horizonNames = state.horizonChoices.associateWith { stringResource(Res.string.upcoming_horizon_days, it) }
            MintChoices(
                state.horizonChoices,
                settings.horizonDays,
                { horizonNames.getValue(it) },
                { onEvent(UpcomingSettingsEvent.SetHorizon(it)) },
            )
            MonoLabel(stringResource(Res.string.upcoming_quality), Modifier.padding(top = 14.dp), MintColors.Body)
            MintBody(
                stringResource(
                    when (settings.minimumConfidence) {
                        ReleaseConfidence.Low -> Res.string.upcoming_quality_any_caption
                        ReleaseConfidence.Medium -> Res.string.upcoming_quality_steady_caption
                        ReleaseConfidence.High -> Res.string.upcoming_quality_clockwork_caption
                    },
                ),
                color = MintColors.Dim,
            )
            val qualities =
                mapOf(
                    ReleaseConfidence.Low to stringResource(Res.string.upcoming_quality_any),
                    ReleaseConfidence.Medium to stringResource(Res.string.upcoming_quality_steady),
                    ReleaseConfidence.High to stringResource(Res.string.upcoming_quality_clockwork),
                )
            MintChoices(
                listOf(ReleaseConfidence.Low, ReleaseConfidence.Medium, ReleaseConfidence.High),
                settings.minimumConfidence,
                { qualities.getValue(it) },
                { onEvent(UpcomingSettingsEvent.SetMinimumConfidence(it)) },
            )

            MintSection(stringResource(Res.string.upcoming_sections))
            MintToggleRow(
                stringResource(Res.string.upcoming_late),
                settings.showOverdue,
                { onEvent(UpcomingSettingsEvent.SetShowOverdue(it)) },
                Modifier.testTag("upcoming_late"),
                note = stringResource(if (settings.showOverdue) Res.string.upcoming_late_on else Res.string.upcoming_late_off),
            )
            MintToggleRow(
                stringResource(Res.string.upcoming_stalled),
                settings.showStalled,
                { onEvent(UpcomingSettingsEvent.SetShowStalled(it)) },
                Modifier.testTag("upcoming_stalled"),
                note = stringResource(if (settings.showStalled) Res.string.upcoming_stalled_on else Res.string.upcoming_stalled_off),
            )

            MintSection(stringResource(Res.string.upcoming_titles))
            MintToggleRow(
                stringResource(Res.string.upcoming_started),
                settings.onlyStarted,
                { onEvent(UpcomingSettingsEvent.SetOnlyStarted(it)) },
                Modifier.testTag("upcoming_started"),
                note = stringResource(if (settings.onlyStarted) Res.string.upcoming_started_on else Res.string.upcoming_started_off),
            )
            MonoLabel(stringResource(Res.string.upcoming_backlog), Modifier.padding(top = 10.dp), MintColors.Body)
            MintBody(
                if (settings.maxBacklog == 0) {
                    stringResource(Res.string.upcoming_backlog_caption_off)
                } else {
                    stringResource(Res.string.upcoming_backlog_caption, settings.maxBacklog)
                },
                color = MintColors.Dim,
            )
            val backlogOff = stringResource(Res.string.upcoming_backlog_off)
            MintChoices(
                state.backlogChoices,
                settings.maxBacklog,
                { if (it == 0) backlogOff else "$it" },
                { onEvent(UpcomingSettingsEvent.SetMaxBacklog(it)) },
            )
            MintToggleRow(
                stringResource(Res.string.upcoming_pinned),
                settings.pinnedOnly,
                { onEvent(UpcomingSettingsEvent.SetPinnedOnly(it)) },
                Modifier.testTag("upcoming_pinned"),
                note = stringResource(if (settings.pinnedOnly) Res.string.upcoming_pinned_on else Res.string.upcoming_pinned_off),
            )

            MintSection(stringResource(Res.string.upcoming_filters))
            val shelvesOn = state.shelves.count { !it.skipped } + if (settings.includeUncategorized) 1 else 0
            val shelvesAll = state.shelves.size + 1
            MintActionRow(
                stringResource(Res.string.upcoming_shelves),
                { sheet = UpcomingSheet.Shelves },
                Modifier.testTag(UpcomingSettingsTags.SHELVES),
                trailing =
                    if (shelvesOn == shelvesAll) {
                        stringResource(Res.string.upcoming_all_listed)
                    } else {
                        stringResource(Res.string.upcoming_some_listed, shelvesOn, shelvesAll)
                    },
                note = stringResource(Res.string.upcoming_shelves_note),
            )
            val sourcesOn = state.sources.count { !it.skipped }
            MintActionRow(
                stringResource(Res.string.upcoming_sources),
                { sheet = UpcomingSheet.Sources },
                Modifier.testTag(UpcomingSettingsTags.SOURCES),
                trailing =
                    if (sourcesOn == state.sources.size) {
                        stringResource(Res.string.upcoming_all_listed)
                    } else {
                        stringResource(Res.string.upcoming_some_listed, sourcesOn, state.sources.size)
                    },
                note = stringResource(Res.string.upcoming_sources_note),
            )
            MintActionRow(
                stringResource(Res.string.upcoming_hidden),
                { sheet = UpcomingSheet.Hidden },
                Modifier.testTag(UpcomingSettingsTags.HIDDEN),
                trailing = stringResource(Res.string.upcoming_hidden_count, state.hiddenTitles.size),
                note = if (state.hiddenTitles.isEmpty()) stringResource(Res.string.upcoming_hidden_none) else null,
            )

            if (state.isCustom) {
                MintLineRow(
                    stringResource(Res.string.upcoming_reset),
                    Modifier.padding(top = 14.dp),
                    note = stringResource(Res.string.upcoming_reset_note),
                ) {
                    MintTextAction(
                        stringResource(Res.string.upcoming_reset),
                        { onEvent(UpcomingSettingsEvent.Reset) },
                        Modifier.testTag(UpcomingSettingsTags.RESET),
                        tone = MintTone.Error,
                    )
                }
            }
            MintBody(stringResource(Res.string.upcoming_how), Modifier.padding(top = 14.dp), MintColors.Dim)
        }
        val done = stringResource(Res.string.upcoming_done)
        when (sheet) {
            UpcomingSheet.Shelves -> {
                MintSheet({ sheet = null }, title = stringResource(Res.string.upcoming_shelves), doneLabel = done, animate = animate) {
                    MintToggleRow(
                        stringResource(Res.string.upcoming_uncategorized),
                        state.settings.includeUncategorized,
                        { onEvent(UpcomingSettingsEvent.SetIncludeUncategorized(it)) },
                    )
                    for (shelf in state.shelves) {
                        MintToggleRow(shelf.name, !shelf.skipped, { onEvent(UpcomingSettingsEvent.SetShelfSkipped(shelf.id, !it)) })
                    }
                    MintBody(stringResource(Res.string.upcoming_shelves_help), color = MintColors.Dim)
                }
            }

            UpcomingSheet.Sources -> {
                MintSheet({ sheet = null }, title = stringResource(Res.string.upcoming_sources), doneLabel = done, animate = animate) {
                    for (source in state.sources) {
                        MintToggleRow(source.label, !source.skipped, { onEvent(UpcomingSettingsEvent.SetSourceSkipped(source.id, !it)) })
                    }
                    MintBody(stringResource(Res.string.upcoming_sources_help), color = MintColors.Dim)
                }
            }

            UpcomingSheet.Hidden -> {
                MintSheet({ sheet = null }, title = stringResource(Res.string.upcoming_hidden), doneLabel = done, animate = animate) {
                    for (title in state.hiddenTitles) {
                        MintLineRow(title.title) {
                            MintTextAction(
                                stringResource(Res.string.upcoming_show_again),
                                { onEvent(UpcomingSettingsEvent.ShowTitleAgain(title.key)) },
                                tone = MintTone.Accent,
                            )
                        }
                    }
                    if (state.hiddenTitles.isNotEmpty()) {
                        MintTextAction(
                            stringResource(Res.string.upcoming_show_all_again),
                            { onEvent(UpcomingSettingsEvent.ShowAllTitlesAgain) },
                            tone = MintTone.Accent,
                        )
                    }
                    MintBody(stringResource(Res.string.upcoming_hidden_help), color = MintColors.Dim)
                }
            }

            null -> {}
        }
    }
}
