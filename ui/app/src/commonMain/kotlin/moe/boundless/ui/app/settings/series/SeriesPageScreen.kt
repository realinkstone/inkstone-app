package moe.boundless.ui.app.settings.series

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.feature.settings.series.SeriesPageEvent
import moe.boundless.feature.settings.series.SeriesPageUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.seriespage_chapters_section
import moe.boundless.ui.app.resources.seriespage_hide_read
import moe.boundless.ui.app.resources.seriespage_hide_read_note
import moe.boundless.ui.app.resources.seriespage_merge
import moe.boundless.ui.app.resources.seriespage_merge_note
import moe.boundless.ui.app.resources.seriespage_newest_first
import moe.boundless.ui.app.resources.seriespage_newest_first_note
import moe.boundless.ui.app.resources.seriespage_opening
import moe.boundless.ui.app.resources.seriespage_opening_note
import moe.boundless.ui.app.resources.seriespage_opening_section
import moe.boundless.ui.app.resources.seriespage_pane_info
import moe.boundless.ui.app.resources.seriespage_pane_last
import moe.boundless.ui.app.resources.seriespage_pane_read
import moe.boundless.ui.app.resources.seriespage_synopsis
import moe.boundless.ui.app.resources.seriespage_synopsis_note
import moe.boundless.ui.app.resources.seriespage_synopsis_section
import moe.boundless.ui.app.resources.seriespage_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Series Page page. */
public object SeriesPageTags {
    public const val SCREEN: String = "series_page_screen"
}

/** The Series Page page in Mint: the synopsis, which page a series opens on and the chapter list. */
@Composable
public fun SeriesPageScreen(
    state: SeriesPageUiState,
    onEvent: (SeriesPageEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(
        stringResource(Res.string.seriespage_title),
        onBack,
        modifier.testTag(SeriesPageTags.SCREEN),
        contentPadding,
        animate,
    ) {
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSettingsPage
        }
        val settings = state.settings
        MintSection(stringResource(Res.string.seriespage_synopsis_section))
        MintToggleRow(
            stringResource(Res.string.seriespage_synopsis),
            state.synopsisShown,
            { onEvent(SeriesPageEvent.SetSynopsisExpanded(it)) },
            note = stringResource(Res.string.seriespage_synopsis_note),
        )

        MintSection(stringResource(Res.string.seriespage_opening_section))
        MonoLabel(stringResource(Res.string.seriespage_opening), Modifier.padding(top = 6.dp), MintColors.Body)
        MintBody(stringResource(Res.string.seriespage_opening_note), color = MintColors.Dim)
        val panes =
            mapOf(
                SeriesDefaultPane.Info to stringResource(Res.string.seriespage_pane_info),
                SeriesDefaultPane.Read to stringResource(Res.string.seriespage_pane_read),
                SeriesDefaultPane.Last to stringResource(Res.string.seriespage_pane_last),
            )
        MintChoices(
            SeriesDefaultPane.entries,
            settings.defaultPane,
            { panes.getValue(it) },
            { onEvent(SeriesPageEvent.SetDefaultPane(it)) },
        )

        MintSection(stringResource(Res.string.seriespage_chapters_section))
        MintToggleRow(
            stringResource(Res.string.seriespage_newest_first),
            state.chapters.newestFirst,
            { onEvent(SeriesPageEvent.SetChaptersNewestFirst(it)) },
            note = stringResource(Res.string.seriespage_newest_first_note),
        )
        MintToggleRow(
            stringResource(Res.string.seriespage_hide_read),
            state.chapters.hideRead,
            { onEvent(SeriesPageEvent.SetChaptersHideRead(it)) },
            note = stringResource(Res.string.seriespage_hide_read_note),
        )
        MintToggleRow(
            stringResource(Res.string.seriespage_merge),
            state.chapters.mergeDuplicates,
            { onEvent(SeriesPageEvent.SetChaptersMergeDuplicates(it)) },
            note = stringResource(Res.string.seriespage_merge_note),
        )
    }
}
