package moe.boundless.kmp.settings.safety

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.feature.security.safety.SafetySourceRow
import moe.boundless.feature.security.safety.SourceSafetyEvent
import moe.boundless.feature.security.safety.SourceSafetyUiState
import moe.boundless.feature.security.safety.SourceSafetyViewModel
import moe.boundless.feature.security.safety.SurfaceRow
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.settings.SettingsSection
import moe.boundless.kmp.settings.SettingsSegment
import moe.boundless.kmp.settings.SettingsSegmented
import moe.boundless.kmp.sources.LoadingBox
import moe.boundless.kmp.sources.ReadableWidth
import moe.boundless.kmp.sources.pageContainer
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.panel.PageBackdrop
import moe.boundless.kmp.ui.panel.PanelTopBar
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.panel.popIn
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintToggleRow
import org.koin.compose.viewmodel.koinViewModel

/** The Source Safety page, pushed over the tabs from the More hub: what the outward surfaces and the Library hide, and incognito. */
@Composable
fun SourceSafetyRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<SourceSafetyViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    SourceSafetyScreen(state = state, onEvent = viewModel::onEvent, onBack = onBack)
}

@Composable
internal fun SourceSafetyScreen(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PageBackdrop(modifier = modifier) {
        Scaffold(
            containerColor = pageContainer(),
            topBar = {
                PanelTopBar(
                    title = stringResource(R.string.safety_title),
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.tag(SafetyTags.BACK)) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.safety_back))
                        }
                    },
                )
            },
        ) { padding ->
            if (!state.isLoaded) {
                LoadingBox(Modifier.padding(padding))
            } else {
                ReadableWidth(modifier = Modifier.padding(padding)) { pageModifier ->
                    Column(
                        modifier =
                            pageModifier
                                .tag(SafetyTags.LIST)
                                .popIn()
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    start = Dimens.screenGutter,
                                    top = Dimens.spaceS,
                                    end = Dimens.screenGutter,
                                    bottom = Dimens.spaceXl,
                                ),
                        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
                    ) {
                        IntroCard(state)
                        for (row in state.surfaces) SurfaceCard(row, state.unrestrictedUnlocked, onEvent)
                        LibraryCard(state, onEvent)
                        IncognitoCards(state, onEvent)
                        Spacer(Modifier.height(Dimens.spaceL))
                    }
                }
            }
        }
    }
    if (state.sourcesShown) SourcesSheet(state, onEvent)
}

@Composable
private fun categories(unlocked: Boolean): String =
    stringResource(if (unlocked) R.string.safety_categories_unlocked else R.string.safety_categories_locked)

@Composable
private fun IntroCard(state: SourceSafetyUiState) {
    SettingsSection(title = stringResource(R.string.safety_title), note = stringResource(R.string.safety_intro_note)) {
        SettingsRow(
            label = stringResource(R.string.safety_intro_title),
            subtitle = stringResource(R.string.safety_intro_body, categories(state.unrestrictedUnlocked)),
            role = null,
            isLast = true,
            modifier = Modifier.tag(SafetyTags.INTRO),
        )
    }
}

@Composable
private fun SurfaceCard(
    row: SurfaceRow,
    unlocked: Boolean,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    val title =
        when (row.surface) {
            SafetySurface.UpdateNotifications -> R.string.safety_surface_notifications
            SafetySurface.HistoryAndContinue -> R.string.safety_surface_history
            SafetySurface.UpdatesFeed -> R.string.safety_surface_updates
            SafetySurface.DiscordPresence, SafetySurface.HomeWidget -> R.string.safety_title
        }
    val note =
        when (row.surface) {
            SafetySurface.UpdateNotifications -> R.string.safety_note_notifications
            SafetySurface.HistoryAndContinue -> R.string.safety_note_history
            SafetySurface.UpdatesFeed -> R.string.safety_note_updates
            SafetySurface.DiscordPresence, SafetySurface.HomeWidget -> R.string.safety_title
        }
    SettingsSection(title = stringResource(R.string.safety_hide_on), note = stringResource(note)) {
        SettingsRow(
            label = stringResource(title),
            role = null,
            isLast = true,
            modifier = Modifier.tag(SafetyTags.surface(row.surface)),
            below = {
                Spacer(Modifier.height(Dimens.spaceS))
                SettingsSegmented(
                    segments = row.options.map { SettingsSegment(it, levelLabel(it, unlocked), tag = SafetyTags.level(row.surface, it)) },
                    value = row.level,
                    onChange = { onEvent(SourceSafetyEvent.SetLevel(row.surface, it)) },
                )
            },
        )
    }
}

@Composable
private fun levelLabel(
    level: SafetyHideLevel,
    unlocked: Boolean,
): String =
    stringResource(
        when (level) {
            SafetyHideLevel.Off -> R.string.safety_level_off
            SafetyHideLevel.Restricted -> R.string.safety_level_unrestricted
            SafetyHideLevel.MatureAndRestricted -> if (unlocked) R.string.safety_level_mature_up else R.string.safety_level_mature
        },
    )

@Composable
private fun LibraryCard(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    SettingsSection(title = stringResource(R.string.safety_library), note = stringResource(R.string.safety_library_note)) {
        SettingsSwitchRow(
            label = stringResource(R.string.safety_hide_mature),
            subtitle = if (state.unrestrictedUnlocked) stringResource(R.string.safety_hide_mature_unlocked) else null,
            checked = state.hideMature,
            onCheckedChange = { onEvent(SourceSafetyEvent.SetHideMature(it)) },
            modifier = Modifier.tag(SafetyTags.HIDE_MATURE),
        )
        // A Mature hide already covers Unrestricted titles, so this switch matters only when the reader has unlocked them.
        if (state.unrestrictedUnlocked && !state.hideMature) {
            SettingsSwitchRow(
                label = stringResource(R.string.safety_hide_unrestricted),
                checked = state.hideRestricted,
                onCheckedChange = { onEvent(SourceSafetyEvent.SetHideRestricted(it)) },
                modifier = Modifier.tag(SafetyTags.HIDE_RESTRICTED),
            )
        }
        SettingsRow(
            label = stringResource(R.string.safety_hide_sources),
            subtitle =
                if (state.hiddenSourceCount == 0) {
                    stringResource(R.string.safety_sources_none)
                } else {
                    pluralStringResource(R.plurals.safety_sources_chosen, state.hiddenSourceCount, state.hiddenSourceCount)
                },
            onClick = { onEvent(SourceSafetyEvent.OpenSources) },
            modifier = Modifier.tag(SafetyTags.HIDE_SOURCES),
            isLast = true,
        )
    }
}

@Composable
private fun SourcesSheet(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    MintHost {
        MintSheet(
            onDismiss = { onEvent(SourceSafetyEvent.CloseSources) },
            modifier = Modifier.tag(SafetyTags.SOURCES_SHEET),
            title = stringResource(R.string.safety_hide_sources),
            animate = !rememberReduceMotion(),
        ) {
            MintBody(stringResource(R.string.safety_sources_note), color = MintColors.Dim)
            Spacer(Modifier.height(10.dp))
            if (state.sources.isEmpty()) {
                MintBody(stringResource(R.string.safety_sources_empty), color = MintColors.Dim)
            } else {
                for (source in state.sources) {
                    key(source.id) {
                        MintToggleRow(
                            source.name,
                            source.hidden,
                            { onEvent(SourceSafetyEvent.SetSourceHidden(source.id, it)) },
                            Modifier.tag(SafetyTags.source(source.id)),
                            note = source.ratingLabel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IncognitoCards(
    state: SourceSafetyUiState,
    onEvent: (SourceSafetyEvent) -> Unit,
) {
    SettingsSection(title = stringResource(R.string.safety_incognito)) {
        SettingsSwitchRow(
            label = stringResource(R.string.safety_incognito_mode),
            subtitle =
                stringResource(
                    if (state.keepIncognitoAtLaunch) R.string.safety_incognito_mode_note_kept else R.string.safety_incognito_mode_note,
                ),
            checked = state.incognitoActive,
            onCheckedChange = { onEvent(SourceSafetyEvent.SetIncognito(it)) },
            modifier = Modifier.tag(SafetyTags.INCOGNITO),
        )
        SettingsSwitchRow(
            label = stringResource(R.string.safety_keep_incognito),
            subtitle = stringResource(R.string.safety_keep_incognito_note),
            checked = state.keepIncognitoAtLaunch,
            onCheckedChange = { onEvent(SourceSafetyEvent.SetKeepIncognitoAtLaunch(it)) },
            modifier = Modifier.tag(SafetyTags.KEEP_AT_LAUNCH),
            isLast = true,
        )
    }
    val rules =
        listOf(
            SettingsSegment(IncognitoRule.Never, stringResource(R.string.safety_rule_never), tag = SafetyTags.rule(IncognitoRule.Never)),
            SettingsSegment(IncognitoRule.Ask, stringResource(R.string.safety_rule_ask), tag = SafetyTags.rule(IncognitoRule.Ask)),
            SettingsSegment(IncognitoRule.Always, stringResource(R.string.safety_rule_always), tag = SafetyTags.rule(IncognitoRule.Always)),
        )
    SettingsSection(
        title = null,
        note =
            stringResource(
                when (state.incognitoRule) {
                    IncognitoRule.Never -> R.string.safety_rule_note_never
                    IncognitoRule.Ask -> R.string.safety_rule_note_ask
                    IncognitoRule.Always -> R.string.safety_rule_note_always
                },
            ),
    ) {
        SettingsRow(
            label = stringResource(R.string.safety_incognito_for, categories(state.unrestrictedUnlocked)),
            role = null,
            isLast = state.incognitoMinOptions.size <= 1,
            below = {
                Spacer(Modifier.height(Dimens.spaceS))
                SettingsSegmented(segments = rules, value = state.incognitoRule, onChange = { onEvent(SourceSafetyEvent.SetRule(it)) })
            },
        )
        if (state.incognitoMinOptions.size > 1) {
            SettingsRow(
                label = stringResource(R.string.safety_applies_to),
                role = null,
                isLast = true,
                below = {
                    Spacer(Modifier.height(Dimens.spaceS))
                    SettingsSegmented(
                        segments =
                            state.incognitoMinOptions.map {
                                SettingsSegment(
                                    it,
                                    stringResource(
                                        if (it ==
                                            TitleSafety.Mature
                                        ) {
                                            R.string.safety_min_mature
                                        } else {
                                            R.string.safety_min_unrestricted
                                        },
                                    ),
                                    tag = SafetyTags.minLevel(it),
                                )
                            },
                        value = state.incognitoMinLevel,
                        onChange = { onEvent(SourceSafetyEvent.SetMinLevel(it)) },
                    )
                },
            )
        }
    }
    SettingsSection(title = null, note = stringResource(R.string.safety_pause_trackers_footer)) {
        SettingsSwitchRow(
            label = stringResource(R.string.safety_pause_trackers),
            subtitle = stringResource(R.string.safety_pause_trackers_note),
            checked = state.pauseTrackers,
            onCheckedChange = { onEvent(SourceSafetyEvent.SetPauseTrackers(it)) },
            modifier = Modifier.tag(SafetyTags.PAUSE_TRACKERS),
            isLast = true,
        )
    }
}

/** The test tags of the Source Safety page. */
internal object SafetyTags {
    const val BACK = "safety_back"
    const val LIST = "safety_list"
    const val INTRO = "safety_intro"
    const val HIDE_MATURE = "safety_hide_mature"
    const val HIDE_RESTRICTED = "safety_hide_restricted"
    const val HIDE_SOURCES = "safety_hide_sources"
    const val SOURCES_SHEET = "safety_sources_sheet"
    const val INCOGNITO = "safety_incognito"
    const val KEEP_AT_LAUNCH = "safety_keep_at_launch"
    const val PAUSE_TRACKERS = "safety_pause_trackers"

    fun surface(surface: SafetySurface): String = "safety_surface_${surface.storedName}"

    fun level(
        surface: SafetySurface,
        level: SafetyHideLevel,
    ): String = "safety_level_${surface.storedName}_${level.storedName}"

    fun source(id: String): String = "safety_source_$id"

    fun rule(rule: IncognitoRule): String = "safety_rule_${rule.storedName}"

    fun minLevel(level: TitleSafety): String = "safety_min_${level.storedName}"
}
