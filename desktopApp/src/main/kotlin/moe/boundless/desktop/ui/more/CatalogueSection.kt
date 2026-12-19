package moe.boundless.desktop.ui.more

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.desktop.ui.common.BlurPreference
import moe.boundless.desktop.ui.common.LocalEdgeBlur
import moe.boundless.desktop.ui.common.Tr
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MonoLabel

/** The words of the Merged Catalogue section. Pure, so a test pins them. */
internal object CatalogueOptionText {
    val TITLE: String get() = Tr.t("Merged Catalogue")
    const val LATEST = "Latest Row"
    const val POPULAR = "Popular Row"
    const val YOUR_CATALOGUE = "Your Catalogue Row"
    const val GENRES = "Genre Rows"
    const val ROW_NOTE = "Shown on the All Sources page of Browse."
    const val LAST_ROW_NOTE = "At least one row stays on."
    val GENRE_COUNT: String get() = Tr.t("Genre Rows Shown")
    val GENRE_COUNT_NOTE: String get() = Tr.t("How many genres get a row, the most common first.")
    val ROW_SIZE: String get() = Tr.t("Titles per Row")
    val ROW_SIZE_NOTE: String get() = Tr.t("How many covers a row holds before See All.")
    val ALT_TITLES: String get() = Tr.t("Match Alternate Titles")
    const val ALT_TITLES_NOTE =
        "Joins a title that MangaBaka and AniList know under another name to its work, so one work is one card. " +
            "The titles on show are sent to them to ask."

    fun row(row: CatalogueRow): String =
        when (row) {
            CatalogueRow.Latest -> LATEST
            CatalogueRow.Popular -> POPULAR
            CatalogueRow.YourCatalogue -> YOUR_CATALOGUE
            CatalogueRow.Genres -> GENRES
        }

    /** The note under a row switch: the last row on says it stays. */
    fun rowNote(
        layout: CatalogueLayout,
        row: CatalogueRow,
    ): String = if (layout.shows(row) && CatalogueRow.entries.count { layout.shows(it) } == 1) LAST_ROW_NOTE else ROW_NOTE
}

/** The choices of the All Sources page: its rows, their size and the alternate title matching, in Mint. */
@Composable
internal fun ColumnScope.CatalogueSection(
    layout: CatalogueLayout,
    enabled: Boolean,
    send: (AppearanceEvent) -> Unit,
) {
    MintSection(CatalogueOptionText.TITLE)
    for (row in CatalogueRow.entries) {
        MintToggleRow(
            CatalogueOptionText.row(row),
            layout.shows(row),
            { if (enabled) send(AppearanceEvent.SetCatalogueRow(row, it)) },
            note = CatalogueOptionText.rowNote(layout, row),
        )
    }
    Choice(CatalogueOptionText.GENRE_COUNT, CatalogueOptionText.GENRE_COUNT_NOTE, CatalogueLayout.GENRE_CHOICES, layout.genreRows, {
        it.toString()
    }) {
        if (enabled && layout.showGenres) send(AppearanceEvent.SetCatalogueGenreRows(it))
    }
    Choice(CatalogueOptionText.ROW_SIZE, CatalogueOptionText.ROW_SIZE_NOTE, CatalogueLayout.ROW_SIZE_CHOICES, layout.rowSize, {
        it.toString()
    }) {
        if (enabled) send(AppearanceEvent.SetCatalogueRowSize(it))
    }
    MintToggleRow(
        CatalogueOptionText.ALT_TITLES,
        layout.matchAltTitles,
        { if (enabled) send(AppearanceEvent.SetCatalogueAltTitles(it)) },
        note = CatalogueOptionText.ALT_TITLES_NOTE,
    )
}

/** The Progressive Blur choice: the window's soft edge policy, and a note that says what holds the blur off when something does. */
@Composable
internal fun ColumnScope.ProgressiveBlurChoice() {
    val policy = LocalEdgeBlur.current
    MintSection(AppearanceText.BLUR)
    MintChoices(
        listOf(BlurPreference.On, BlurPreference.Painted),
        policy.preference,
        { if (it == BlurPreference.On) AppearanceText.BLUR_ON else AppearanceText.BLUR_PAINTED },
        { policy.choose(it) },
    )
    MintBody(
        AppearanceText.blurNote(policy.preference, policy.hold(LocalReduceMotion.current)),
        Modifier.padding(top = 6.dp),
        color = MintColors.Dim,
    )
}

@Composable
private fun <T> ColumnScope.Choice(
    title: String,
    note: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    MonoLabel(title, Modifier.padding(top = 14.dp, bottom = 4.dp), MintColors.Body)
    MintChoices(options, selected, label, onSelect)
    MintBody(note, Modifier.padding(top = 6.dp), color = MintColors.Dim)
}
