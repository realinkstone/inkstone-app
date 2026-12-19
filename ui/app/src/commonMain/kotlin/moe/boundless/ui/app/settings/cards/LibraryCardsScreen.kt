package moe.boundless.ui.app.settings.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.feature.settings.cards.LibraryCardsEvent
import moe.boundless.feature.settings.cards.LibraryCardsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.librarycards_density
import moe.boundless.ui.app.resources.librarycards_density_large
import moe.boundless.ui.app.resources.librarycards_density_medium
import moe.boundless.ui.app.resources.librarycards_density_note
import moe.boundless.ui.app.resources.librarycards_density_small
import moe.boundless.ui.app.resources.librarycards_display
import moe.boundless.ui.app.resources.librarycards_display_compact
import moe.boundless.ui.app.resources.librarycards_display_detailed
import moe.boundless.ui.app.resources.librarycards_display_grid
import moe.boundless.ui.app.resources.librarycards_display_list
import moe.boundless.ui.app.resources.librarycards_layout
import moe.boundless.ui.app.resources.librarycards_open_offline
import moe.boundless.ui.app.resources.librarycards_open_offline_note
import moe.boundless.ui.app.resources.librarycards_progress
import moe.boundless.ui.app.resources.librarycards_progress_note
import moe.boundless.ui.app.resources.librarycards_progress_style
import moe.boundless.ui.app.resources.librarycards_progress_style_note
import moe.boundless.ui.app.resources.librarycards_rail
import moe.boundless.ui.app.resources.librarycards_rail_cards
import moe.boundless.ui.app.resources.librarycards_rail_cards_note
import moe.boundless.ui.app.resources.librarycards_rail_compact
import moe.boundless.ui.app.resources.librarycards_rail_compact_note
import moe.boundless.ui.app.resources.librarycards_rail_covers
import moe.boundless.ui.app.resources.librarycards_rail_covers_note
import moe.boundless.ui.app.resources.librarycards_rail_note
import moe.boundless.ui.app.resources.librarycards_rail_off
import moe.boundless.ui.app.resources.librarycards_rail_off_note
import moe.boundless.ui.app.resources.librarycards_rail_style
import moe.boundless.ui.app.resources.librarycards_readout
import moe.boundless.ui.app.resources.librarycards_readout_chapters_left
import moe.boundless.ui.app.resources.librarycards_readout_chapters_read
import moe.boundless.ui.app.resources.librarycards_readout_off
import moe.boundless.ui.app.resources.librarycards_readout_percent_left
import moe.boundless.ui.app.resources.librarycards_readout_percent_read
import moe.boundless.ui.app.resources.librarycards_saving
import moe.boundless.ui.app.resources.librarycards_style_badge
import moe.boundless.ui.app.resources.librarycards_style_bar
import moe.boundless.ui.app.resources.librarycards_title
import moe.boundless.ui.app.resources.librarycards_upscale
import moe.boundless.ui.app.resources.librarycards_upscale_covers
import moe.boundless.ui.app.resources.librarycards_upscale_covers_note
import moe.boundless.ui.app.resources.librarycards_upscale_note
import moe.boundless.ui.app.resources.librarycards_warn
import moe.boundless.ui.app.resources.librarycards_warn_note
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Library Cards page. */
public object LibraryCardsTags {
    public const val SCREEN: String = "library_cards_screen"
}

/** The Library Cards page in Mint: the layout, the progress a card says and the Continue Reading row. */
@Composable
public fun LibraryCardsScreen(
    state: LibraryCardsUiState,
    onEvent: (LibraryCardsEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(
        stringResource(Res.string.librarycards_title),
        onBack,
        modifier.testTag(LibraryCardsTags.SCREEN),
        contentPadding,
        animate,
    ) {
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSettingsPage
        }
        val grid = state.displayMode == LibraryDisplayMode.Grid || state.displayMode == LibraryDisplayMode.CompactGrid
        MintSection(stringResource(Res.string.librarycards_layout))
        MonoLabel(stringResource(Res.string.librarycards_display), Modifier.padding(top = 6.dp, bottom = 2.dp), MintColors.Body)
        val modes =
            mapOf(
                LibraryDisplayMode.Grid to stringResource(Res.string.librarycards_display_grid),
                LibraryDisplayMode.CompactGrid to stringResource(Res.string.librarycards_display_compact),
                LibraryDisplayMode.List to stringResource(Res.string.librarycards_display_list),
                LibraryDisplayMode.DetailedList to stringResource(Res.string.librarycards_display_detailed),
            )
        MintChoices(
            LibraryDisplayMode.entries,
            state.displayMode,
            { modes.getValue(it) },
            { onEvent(LibraryCardsEvent.SetDisplayMode(it)) },
        )
        if (grid) {
            MonoLabel(stringResource(Res.string.librarycards_density), Modifier.padding(top = 14.dp), MintColors.Body)
            MintBody(stringResource(Res.string.librarycards_density_note), color = MintColors.Dim)
            val densities =
                mapOf(
                    LibraryGridDensity.Compact to stringResource(Res.string.librarycards_density_small),
                    LibraryGridDensity.Medium to stringResource(Res.string.librarycards_density_medium),
                    LibraryGridDensity.Large to stringResource(Res.string.librarycards_density_large),
                )
            MintChoices(
                LibraryGridDensity.entries,
                state.density,
                { densities.getValue(it) },
                { onEvent(LibraryCardsEvent.SetDensity(it)) },
            )
        }

        MintSection(stringResource(Res.string.librarycards_progress))
        MonoLabel(stringResource(Res.string.librarycards_readout), Modifier.padding(top = 6.dp, bottom = 2.dp), MintColors.Body)
        val readouts =
            mapOf(
                LibraryProgressReadout.None to stringResource(Res.string.librarycards_readout_off),
                LibraryProgressReadout.PercentRead to stringResource(Res.string.librarycards_readout_percent_read),
                LibraryProgressReadout.PercentLeft to stringResource(Res.string.librarycards_readout_percent_left),
                LibraryProgressReadout.ChaptersRead to stringResource(Res.string.librarycards_readout_chapters_read),
                LibraryProgressReadout.ChaptersLeft to stringResource(Res.string.librarycards_readout_chapters_left),
            )
        MintChoices(
            LibraryProgressReadout.entries,
            state.progressReadout,
            { readouts.getValue(it) },
            { onEvent(LibraryCardsEvent.SetReadout(it)) },
        )
        if (state.showsProgressStyle) {
            MonoLabel(stringResource(Res.string.librarycards_progress_style), Modifier.padding(top = 14.dp), MintColors.Body)
            MintBody(stringResource(Res.string.librarycards_progress_style_note), color = MintColors.Dim)
            val styles =
                mapOf(
                    CardProgressStyle.BottomBar to stringResource(Res.string.librarycards_style_bar),
                    CardProgressStyle.CircularBadge to stringResource(Res.string.librarycards_style_badge),
                )
            MintChoices(
                CardProgressStyle.entries,
                state.progressStyle,
                { styles.getValue(it) },
                { onEvent(LibraryCardsEvent.SetProgressStyle(it)) },
            )
        }
        MintBody(stringResource(Res.string.librarycards_progress_note), Modifier.padding(top = 8.dp), MintColors.Dim)

        if (state.offersRailStyles) {
            MintSection(stringResource(Res.string.librarycards_rail))
            MonoLabel(stringResource(Res.string.librarycards_rail_style), Modifier.padding(top = 6.dp, bottom = 2.dp), MintColors.Body)
            val rails: List<ContinueRailStyle?> = ContinueRailStyle.entries + listOf(null)
            val names =
                mapOf<ContinueRailStyle?, String>(
                    ContinueRailStyle.Cards to stringResource(Res.string.librarycards_rail_cards),
                    ContinueRailStyle.Covers to stringResource(Res.string.librarycards_rail_covers),
                    ContinueRailStyle.Compact to stringResource(Res.string.librarycards_rail_compact),
                    null to stringResource(Res.string.librarycards_rail_off),
                )
            MintChoices(rails, state.continueRail, { names.getValue(it) }, { onEvent(LibraryCardsEvent.SetRail(it)) })
            MintBody(
                stringResource(
                    when (state.continueRail) {
                        ContinueRailStyle.Cards -> Res.string.librarycards_rail_cards_note
                        ContinueRailStyle.Covers -> Res.string.librarycards_rail_covers_note
                        ContinueRailStyle.Compact -> Res.string.librarycards_rail_compact_note
                        null -> Res.string.librarycards_rail_off_note
                    },
                ),
                Modifier.padding(top = 8.dp),
                MintColors.Body,
            )
            MintBody(stringResource(Res.string.librarycards_rail_note), color = MintColors.Dim)
        }

        MintSection(stringResource(Res.string.librarycards_saving))
        MintToggleRow(
            stringResource(Res.string.librarycards_open_offline),
            state.openDownloadedWhenOffline,
            { onEvent(LibraryCardsEvent.SetOpenDownloadedWhenOffline(it)) },
            note = stringResource(Res.string.librarycards_open_offline_note),
        )
        MintToggleRow(
            stringResource(Res.string.librarycards_warn),
            state.warnOnDuplicateAdd,
            { onEvent(LibraryCardsEvent.SetWarnOnDuplicateAdd(it)) },
            note = stringResource(Res.string.librarycards_warn_note),
        )

        if (state.offersUpscale) {
            MintSection(stringResource(Res.string.librarycards_upscale))
            MintToggleRow(
                stringResource(Res.string.librarycards_upscale_covers),
                state.upscaleCovers,
                { onEvent(LibraryCardsEvent.SetUpscaleCovers(it)) },
                note = stringResource(Res.string.librarycards_upscale_covers_note),
            )
            MintBody(stringResource(Res.string.librarycards_upscale_note), color = MintColors.Dim)
        }
    }
}
