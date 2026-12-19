package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.feature.security.safety.SourceSafetyEvent
import moe.boundless.feature.security.safety.SourceSafetyUiState
import moe.boundless.feature.security.safety.SurfaceRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.sourcesafety_applies_to
import moe.boundless.ui.app.resources.sourcesafety_done
import moe.boundless.ui.app.resources.sourcesafety_hide_mature
import moe.boundless.ui.app.resources.sourcesafety_hide_mature_unlocked
import moe.boundless.ui.app.resources.sourcesafety_hide_on
import moe.boundless.ui.app.resources.sourcesafety_hide_sources
import moe.boundless.ui.app.resources.sourcesafety_hide_unrestricted
import moe.boundless.ui.app.resources.sourcesafety_incognito
import moe.boundless.ui.app.resources.sourcesafety_incognito_for_both
import moe.boundless.ui.app.resources.sourcesafety_incognito_for_mature
import moe.boundless.ui.app.resources.sourcesafety_incognito_mode
import moe.boundless.ui.app.resources.sourcesafety_incognito_mode_note
import moe.boundless.ui.app.resources.sourcesafety_incognito_mode_note_kept
import moe.boundless.ui.app.resources.sourcesafety_intro_body
import moe.boundless.ui.app.resources.sourcesafety_intro_mature
import moe.boundless.ui.app.resources.sourcesafety_intro_note
import moe.boundless.ui.app.resources.sourcesafety_intro_title
import moe.boundless.ui.app.resources.sourcesafety_intro_unlocked
import moe.boundless.ui.app.resources.sourcesafety_keep
import moe.boundless.ui.app.resources.sourcesafety_keep_note
import moe.boundless.ui.app.resources.sourcesafety_level_mature
import moe.boundless.ui.app.resources.sourcesafety_level_mature_up
import moe.boundless.ui.app.resources.sourcesafety_level_off
import moe.boundless.ui.app.resources.sourcesafety_level_unrestricted
import moe.boundless.ui.app.resources.sourcesafety_library
import moe.boundless.ui.app.resources.sourcesafety_library_note
import moe.boundless.ui.app.resources.sourcesafety_min_mature
import moe.boundless.ui.app.resources.sourcesafety_min_unrestricted
import moe.boundless.ui.app.resources.sourcesafety_note_discord
import moe.boundless.ui.app.resources.sourcesafety_note_feed
import moe.boundless.ui.app.resources.sourcesafety_note_history
import moe.boundless.ui.app.resources.sourcesafety_note_updates
import moe.boundless.ui.app.resources.sourcesafety_pause_trackers
import moe.boundless.ui.app.resources.sourcesafety_pause_trackers_footer
import moe.boundless.ui.app.resources.sourcesafety_pause_trackers_note
import moe.boundless.ui.app.resources.sourcesafety_rule_always
import moe.boundless.ui.app.resources.sourcesafety_rule_ask
import moe.boundless.ui.app.resources.sourcesafety_rule_never
import moe.boundless.ui.app.resources.sourcesafety_rule_note_always
import moe.boundless.ui.app.resources.sourcesafety_rule_note_ask
import moe.boundless.ui.app.resources.sourcesafety_rule_note_never
import moe.boundless.ui.app.resources.sourcesafety_sources_chosen
import moe.boundless.ui.app.resources.sourcesafety_sources_empty
import moe.boundless.ui.app.resources.sourcesafety_sources_none
import moe.boundless.ui.app.resources.sourcesafety_sources_note
import moe.boundless.ui.app.resources.sourcesafety_surface_discord
import moe.boundless.ui.app.resources.sourcesafety_surface_feed
import moe.boundless.ui.app.resources.sourcesafety_surface_history
import moe.boundless.ui.app.resources.sourcesafety_surface_other
import moe.boundless.ui.app.resources.sourcesafety_surface_updates
import moe.boundless.ui.app.resources.sourcesafety_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** The Source safety page in Mint: what the outward surfaces and the Library hide, and incognito. */
@Composable
public fun SourceSafetyScreen(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    Box(modifier.fillMaxSize().testTag("safety_list")) {
        MintSettingsPage(stringResource(Res.string.sourcesafety_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            val unlocked = state.unrestrictedUnlocked
            MintSection(stringResource(Res.string.sourcesafety_intro_title))
            MintBody(
                stringResource(
                    Res.string.sourcesafety_intro_body,
                    stringResource(if (unlocked) Res.string.sourcesafety_intro_unlocked else Res.string.sourcesafety_intro_mature),
                ),
            )
            MintBody(stringResource(Res.string.sourcesafety_intro_note), color = MintColors.Dim)
            // The desktop posts no update notifications.
            val desktop = LocalMintDesktop.current
            for (row in state.surfaces) {
                if (!desktop || row.surface != SafetySurface.UpdateNotifications) Surface(row, unlocked, onEvent)
            }
            Library(state, onEvent)
            Incognito(state, onEvent)
        }
    }
    if (state.sourcesShown) {
        MintSheet(
            { onEvent(SourceSafetyEvent.CloseSources) },
            title = stringResource(Res.string.sourcesafety_hide_sources),
            doneLabel = stringResource(Res.string.sourcesafety_done),
            animate = animate,
        ) {
            MintBody(stringResource(Res.string.sourcesafety_sources_note), Modifier.padding(top = 8.dp), color = MintColors.Dim)
            if (state.sources.isEmpty()) {
                MintBody(stringResource(Res.string.sourcesafety_sources_empty))
            } else {
                for (source in state.sources) {
                    MintToggleRow(
                        source.name,
                        source.hidden,
                        { onEvent(SourceSafetyEvent.SetSourceHidden(source.id, it)) },
                        Modifier.testTag("safety_source_${source.id}"),
                        note = source.ratingLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun Surface(
    row: SurfaceRow,
    unlocked: Boolean,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.sourcesafety_hide_on))
    val title =
        when (row.surface) {
            SafetySurface.DiscordPresence -> Res.string.sourcesafety_surface_discord
            SafetySurface.UpdateNotifications -> Res.string.sourcesafety_surface_updates
            SafetySurface.HistoryAndContinue -> Res.string.sourcesafety_surface_history
            SafetySurface.UpdatesFeed -> Res.string.sourcesafety_surface_feed
            SafetySurface.HomeWidget -> Res.string.sourcesafety_surface_other
        }
    MonoLabel(stringResource(title), Modifier.padding(top = 4.dp, bottom = 6.dp), MintColors.Bone)
    val names =
        row.options.associateWith {
            stringResource(
                when (it) {
                    SafetyHideLevel.Off -> {
                        Res.string.sourcesafety_level_off
                    }

                    SafetyHideLevel.Restricted -> {
                        Res.string.sourcesafety_level_unrestricted
                    }

                    SafetyHideLevel.MatureAndRestricted -> {
                        if (unlocked) Res.string.sourcesafety_level_mature_up else Res.string.sourcesafety_level_mature
                    }
                },
            )
        }
    MintChoices(
        row.options,
        row.level,
        { names.getValue(it) },
        { onEvent(SourceSafetyEvent.SetLevel(row.surface, it)) },
        Modifier.testTag("safety_surface_${row.surface.storedName}"),
    )
    val note =
        when (row.surface) {
            SafetySurface.DiscordPresence -> Res.string.sourcesafety_note_discord
            SafetySurface.UpdateNotifications -> Res.string.sourcesafety_note_updates
            SafetySurface.HistoryAndContinue -> Res.string.sourcesafety_note_history
            SafetySurface.UpdatesFeed -> Res.string.sourcesafety_note_feed
            SafetySurface.HomeWidget -> null
        }
    if (note != null) MintBody(stringResource(note), Modifier.padding(top = 6.dp), color = MintColors.Dim)
}

@Composable
private fun Library(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.sourcesafety_library))
    MintToggleRow(
        stringResource(Res.string.sourcesafety_hide_mature),
        state.hideMature,
        { onEvent(SourceSafetyEvent.SetHideMature(it)) },
        Modifier.testTag("safety_hide_mature"),
        note = if (state.unrestrictedUnlocked) stringResource(Res.string.sourcesafety_hide_mature_unlocked) else null,
    )
    if (state.unrestrictedUnlocked && !state.hideMature) {
        MintToggleRow(
            stringResource(Res.string.sourcesafety_hide_unrestricted),
            state.hideRestricted,
            { onEvent(SourceSafetyEvent.SetHideRestricted(it)) },
            Modifier.testTag("safety_hide_restricted"),
        )
    }
    MintActionRow(
        stringResource(Res.string.sourcesafety_hide_sources),
        { onEvent(SourceSafetyEvent.OpenSources) },
        Modifier.testTag("safety_hide_sources"),
        trailing = "→",
        note =
            if (state.hiddenSourceCount == 0) {
                stringResource(Res.string.sourcesafety_sources_none)
            } else {
                stringResource(Res.string.sourcesafety_sources_chosen, state.hiddenSourceCount)
            },
    )
    MintBody(stringResource(Res.string.sourcesafety_library_note), color = MintColors.Dim)
}

@Composable
private fun Incognito(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.sourcesafety_incognito))
    MintToggleRow(
        stringResource(Res.string.sourcesafety_incognito_mode),
        state.incognitoActive,
        { onEvent(SourceSafetyEvent.SetIncognito(it)) },
        Modifier.testTag("safety_incognito"),
        note =
            stringResource(
                if (state.keepIncognitoAtLaunch) {
                    Res.string.sourcesafety_incognito_mode_note_kept
                } else {
                    Res.string.sourcesafety_incognito_mode_note
                },
            ),
    )
    MintToggleRow(
        stringResource(Res.string.sourcesafety_keep),
        state.keepIncognitoAtLaunch,
        { onEvent(SourceSafetyEvent.SetKeepIncognitoAtLaunch(it)) },
        Modifier.testTag("safety_keep_at_launch"),
        note = stringResource(Res.string.sourcesafety_keep_note),
    )
    MonoLabel(
        stringResource(
            if (state.unrestrictedUnlocked) {
                Res.string.sourcesafety_incognito_for_both
            } else {
                Res.string.sourcesafety_incognito_for_mature
            },
        ),
        Modifier.padding(top = 14.dp, bottom = 6.dp),
        MintColors.Bone,
    )
    val rules =
        mapOf(
            IncognitoRule.Never to stringResource(Res.string.sourcesafety_rule_never),
            IncognitoRule.Ask to stringResource(Res.string.sourcesafety_rule_ask),
            IncognitoRule.Always to stringResource(Res.string.sourcesafety_rule_always),
        )
    MintChoices(
        IncognitoRule.entries.toList(),
        state.incognitoRule,
        { rules.getValue(it) },
        { onEvent(SourceSafetyEvent.SetRule(it)) },
        Modifier.testTag("safety_rule"),
    )
    if (state.incognitoMinOptions.size > 1) {
        MonoLabel(stringResource(Res.string.sourcesafety_applies_to), Modifier.padding(top = 14.dp, bottom = 6.dp), MintColors.Bone)
        val mature = stringResource(Res.string.sourcesafety_min_mature)
        val unrestricted = stringResource(Res.string.sourcesafety_min_unrestricted)
        MintChoices(
            state.incognitoMinOptions,
            state.incognitoMinLevel,
            { if (it == TitleSafety.Mature) mature else unrestricted },
            { onEvent(SourceSafetyEvent.SetMinLevel(it)) },
        )
    }
    MintBody(
        stringResource(
            when (state.incognitoRule) {
                IncognitoRule.Never -> Res.string.sourcesafety_rule_note_never
                IncognitoRule.Ask -> Res.string.sourcesafety_rule_note_ask
                IncognitoRule.Always -> Res.string.sourcesafety_rule_note_always
            },
        ),
        Modifier.padding(top = 6.dp),
        color = MintColors.Dim,
    )
    MintToggleRow(
        stringResource(Res.string.sourcesafety_pause_trackers),
        state.pauseTrackers,
        { onEvent(SourceSafetyEvent.SetPauseTrackers(it)) },
        Modifier.testTag("safety_pause_trackers").padding(top = 8.dp),
        note = stringResource(Res.string.sourcesafety_pause_trackers_note),
    )
    MintBody(stringResource(Res.string.sourcesafety_pause_trackers_footer), color = MintColors.Dim)
}
