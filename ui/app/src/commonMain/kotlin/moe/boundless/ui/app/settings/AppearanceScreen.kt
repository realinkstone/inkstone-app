package moe.boundless.ui.app.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.look_accent
import moe.boundless.ui.app.resources.look_accent_note
import moe.boundless.ui.app.resources.look_all_sources
import moe.boundless.ui.app.resources.look_all_sources_note
import moe.boundless.ui.app.resources.look_app_icon
import moe.boundless.ui.app.resources.look_app_icon_note
import moe.boundless.ui.app.resources.look_browse
import moe.boundless.ui.app.resources.look_browse_all
import moe.boundless.ui.app.resources.look_browse_auto
import moe.boundless.ui.app.resources.look_browse_sources
import moe.boundless.ui.app.resources.look_browse_start
import moe.boundless.ui.app.resources.look_compact
import moe.boundless.ui.app.resources.look_compact_note
import moe.boundless.ui.app.resources.look_heads
import moe.boundless.ui.app.resources.look_launch_flip
import moe.boundless.ui.app.resources.look_launch_flip_note
import moe.boundless.ui.app.resources.look_more
import moe.boundless.ui.app.resources.look_motion
import moe.boundless.ui.app.resources.look_nav_bar
import moe.boundless.ui.app.resources.look_nav_bar_glass
import moe.boundless.ui.app.resources.look_nav_bar_glass_note
import moe.boundless.ui.app.resources.look_reduce
import moe.boundless.ui.app.resources.look_reduce_note
import moe.boundless.ui.app.resources.look_text
import moe.boundless.ui.app.resources.look_text_default
import moe.boundless.ui.app.resources.look_text_large
import moe.boundless.ui.app.resources.look_text_larger
import moe.boundless.ui.app.resources.look_text_small
import moe.boundless.ui.app.resources.look_theme
import moe.boundless.ui.app.resources.look_theme_black
import moe.boundless.ui.app.resources.look_theme_dark
import moe.boundless.ui.app.resources.look_theme_light
import moe.boundless.ui.app.resources.look_theme_system
import moe.boundless.ui.app.resources.look_title
import moe.boundless.ui.app.shell.mint
import moe.boundless.ui.app.shell.mintBarItems
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintAccents
import moe.boundless.ui.mint.MintAppIconTile
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintNavBarPicker
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintMetalDisc
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/** Test tags of the Appearance page. */
public object AppearanceTags {
    public const val SCREEN: String = "appearance_screen"

    public fun accent(id: String): String = "appearance_accent_$id"

    public fun appIcon(id: String): String = "appearance_app_icon_$id"
}

/** The text sizes offered: the stored scale of each step. */
private val TextSteps = listOf(0.9, 1.0, 1.15, 1.3)

/**
 * The Appearance page in Mint: the accent, the tab bar (where the platform has one to swap, [offersNavBar], or its own
 * [navBarPicker]), the text size and launch flip (phones), the motion switches, how Browse opens, the platform's [links] to subpages,
 * then any [extra] rows the platform adds. Every choice applies at once.
 */
@Composable
public fun AppearanceScreen(
    state: AppearanceUiState,
    onEvent: (AppearanceEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    offersNavBar: Boolean = true,
    navBarPicker: (@Composable () -> Unit)? = null,
    links: List<MintSettingsLink> = emptyList(),
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    appIcon: String? = null,
    onAppIcon: ((String) -> Unit)? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val settings = state.settings
    val desktop = LocalMintDesktop.current
    MintSettingsPage(
        stringResource(Res.string.look_title),
        onBack,
        modifier.testTag(AppearanceTags.SCREEN),
        contentPadding,
        animate,
    ) {
        MintSection(stringResource(Res.string.look_theme))
        val themes =
            mapOf(
                AppearanceMode.System to stringResource(Res.string.look_theme_system),
                AppearanceMode.Light to stringResource(Res.string.look_theme_light),
                AppearanceMode.Dark to stringResource(Res.string.look_theme_dark),
                AppearanceMode.Amoled to stringResource(Res.string.look_theme_black),
            )
        MintChoices(AppearanceMode.entries, settings.mode, { themes.getValue(it) }, { onEvent(AppearanceEvent.SetDisplayMode(it)) })
        MintSection(stringResource(Res.string.look_accent))
        MintBody(stringResource(Res.string.look_accent_note), color = MintColors.Dim)
        Spacer(Modifier.height(12.dp))
        AccentSwatches(MintAccents.byId(settings.accentId).id) { onEvent(AppearanceEvent.SetAccent(storedAccentId(it))) }

        if (appIcon != null && onAppIcon != null) {
            MintSection(stringResource(Res.string.look_app_icon))
            MintBody(stringResource(Res.string.look_app_icon_note), color = MintColors.Dim)
            Spacer(Modifier.height(12.dp))
            AppIcons(appIcon, onAppIcon)
        }

        if (navBarPicker != null) {
            MintSection(stringResource(Res.string.look_nav_bar))
            Spacer(Modifier.height(6.dp))
            navBarPicker()
        } else if (offersNavBar) {
            MintSection(stringResource(Res.string.look_nav_bar))
            Spacer(Modifier.height(6.dp))
            MintNavBarPicker(
                current = state.navBarStyle.mint(),
                items = mintBarItems(state.barTabs),
                platformLabel = stringResource(Res.string.look_nav_bar_glass),
                platformNote = stringResource(Res.string.look_nav_bar_glass_note),
                onPick = { picked ->
                    onEvent(AppearanceEvent.SetNavBarStyle(picked?.let { NavBarStyle.valueOf(it.name) } ?: NavBarStyle.Glass))
                },
            )
        }

        MintSection(stringResource(Res.string.look_heads))
        MintToggleRow(
            stringResource(Res.string.look_compact),
            settings.compactTops,
            { onEvent(AppearanceEvent.SetCompactTops(it)) },
            note = stringResource(Res.string.look_compact_note),
        )

        if (!desktop) {
            MintSection(stringResource(Res.string.look_text))
            val words =
                mapOf(
                    0.9 to stringResource(Res.string.look_text_small),
                    1.0 to stringResource(Res.string.look_text_default),
                    1.15 to stringResource(Res.string.look_text_large),
                    1.3 to stringResource(Res.string.look_text_larger),
                )
            val nearest = TextSteps.minBy { abs(it - settings.uiTextScale) }
            MintChoices(TextSteps, nearest, { words.getValue(it) }, { onEvent(AppearanceEvent.SetTextScale(it)) })
        }

        MintSection(stringResource(Res.string.look_motion))
        if (!desktop) {
            MintToggleRow(
                stringResource(Res.string.look_launch_flip),
                settings.launchFlip,
                { onEvent(AppearanceEvent.SetLaunchFlip(it)) },
                note = stringResource(Res.string.look_launch_flip_note),
            )
        }
        MintToggleRow(
            stringResource(Res.string.look_reduce),
            settings.reduceVisualEffects,
            { onEvent(AppearanceEvent.SetReduceEffects(it)) },
            note = stringResource(Res.string.look_reduce_note),
        )

        MintSection(stringResource(Res.string.look_browse))
        MonoLabel(stringResource(Res.string.look_browse_start), Modifier.padding(top = 6.dp, bottom = 2.dp), MintColors.Body)
        val starts =
            mapOf(
                BrowseStart.Automatic to stringResource(Res.string.look_browse_auto),
                BrowseStart.AllSources to stringResource(Res.string.look_browse_all),
                BrowseStart.Sources to stringResource(Res.string.look_browse_sources),
            )
        MintChoices(BrowseStart.entries, settings.browseStart, { starts.getValue(it) }, { onEvent(AppearanceEvent.SetBrowseStart(it)) })
        MintToggleRow(
            stringResource(Res.string.look_all_sources),
            settings.showAllSources,
            { onEvent(AppearanceEvent.SetShowAllSources(it)) },
            note = stringResource(Res.string.look_all_sources_note),
        )

        MintSettingsLinks(stringResource(Res.string.look_more), links)
        extra()
    }
}

/** The accent id the store keeps for a Mint accent: Silver is stored as monochrome. */
internal fun storedAccentId(id: String): String = if (id == "mono") "monochrome" else id

/** The icon ids the platforms store, one per accent: Silver is stored as monochrome. */
private fun iconId(accentId: String): String = if (accentId == "mono") "monochrome" else accentId

/** The app icons, one per accent in its metal, the chosen one ringed in bone, its name under the row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIcons(
    chosen: String,
    onPick: (String) -> Unit,
) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (accent in MintAccents.all) {
                val id = iconId(accent.id)
                key(id) {
                    val on = id == chosen
                    Box(
                        Modifier
                            .size(58.dp)
                            .selectable(on, role = Role.RadioButton) { onPick(id) }
                            .semantics { contentDescription = accent.name }
                            .testTag(AppearanceTags.appIcon(id)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Box(Modifier.size(58.dp).border(1.dp, MintColors.Bone, RoundedCornerShape(15.dp)))
                        MintAppIconTile(accent.color, flat = accent.id == "bone", modifier = Modifier.size(50.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        MonoLabel(MintAccents.all.firstOrNull { iconId(it.id) == chosen }?.name ?: MintAccents.Gold.name, color = MintColors.Body)
    }
}

/** The Mint accents as discs, the chosen one ringed in bone, its name under the row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentSwatches(
    chosen: String,
    onPick: (String) -> Unit,
) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (accent in MintAccents.all) {
                key(accent.id) {
                    val on = accent.id == chosen
                    val grow by animateFloatAsState(if (on) 1f else 0.82f, tween(220))
                    Box(
                        Modifier
                            .size(48.dp)
                            .selectable(on, role = Role.RadioButton) { onPick(accent.id) }
                            .semantics { contentDescription = accent.name }
                            .testTag(AppearanceTags.accent(accent.id)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Box(Modifier.size(40.dp).border(1.dp, MintColors.Bone, CircleShape))
                        Box(Modifier.size(30.dp).scale(grow).mintMetalDisc(accent.color, flat = accent.id == "bone"))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        MonoLabel(MintAccents.byId(chosen).name, color = LocalMintAccent.current)
    }
}
