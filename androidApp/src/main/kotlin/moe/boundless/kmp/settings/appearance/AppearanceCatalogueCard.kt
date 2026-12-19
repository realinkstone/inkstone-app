package moe.boundless.kmp.settings.appearance

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BlurLinear
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.kmp.R
import moe.boundless.kmp.settings.SettingsCardRecipes
import moe.boundless.kmp.settings.SettingsSection
import moe.boundless.kmp.settings.SettingsSegment
import moe.boundless.kmp.settings.SettingsSegmented
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.tag

/** The label of a row of the merged catalogue. */
internal fun CatalogueRow.labelRes(): Int =
    when (this) {
        CatalogueRow.Latest -> R.string.appearance_catalogue_row_latest
        CatalogueRow.Popular -> R.string.appearance_catalogue_row_popular
        CatalogueRow.YourCatalogue -> R.string.appearance_catalogue_row_yours
        CatalogueRow.Genres -> R.string.appearance_catalogue_row_genres
    }

internal fun CatalogueCoverSize.labelRes(): Int =
    when (this) {
        CatalogueCoverSize.Small -> R.string.appearance_catalogue_cover_small
        CatalogueCoverSize.Medium -> R.string.appearance_catalogue_cover_medium
        CatalogueCoverSize.Large -> R.string.appearance_catalogue_cover_large
    }

internal fun CatalogueEdgeBlur.labelRes(): Int =
    when (this) {
        CatalogueEdgeBlur.Off -> R.string.appearance_catalogue_blur_off
        CatalogueEdgeBlur.Soft -> R.string.appearance_catalogue_blur_soft
        CatalogueEdgeBlur.Strong -> R.string.appearance_catalogue_blur_strong
    }

/** The note under a row switch: the last row on says it stays. */
internal fun catalogueRowNoteRes(
    layout: CatalogueLayout,
    row: CatalogueRow,
): Int =
    if (layout.shows(row) && CatalogueRow.entries.count { layout.shows(it) } == 1) {
        R.string.appearance_catalogue_row_last_note
    } else {
        R.string.appearance_catalogue_row_note
    }

/** Merged Catalogue: which rows the All Sources page shows, how long they are, the covers, the source badge and the edge blur. */
@Composable
internal fun CatalogueCard(
    layout: CatalogueLayout,
    enabled: Boolean,
    onEvent: (AppearanceEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val genreTitle = stringResource(R.string.appearance_catalogue_genre_count)
    val genreSegments =
        CatalogueLayout.GENRE_CHOICES.map { count ->
            SettingsSegment(
                value = count,
                label = count.toString(),
                tag = AppearanceTags.catalogueGenreRows(count),
                description = stringResource(R.string.appearance_choice_description, genreTitle, count.toString()),
            )
        }
    val sizeTitle = stringResource(R.string.appearance_catalogue_row_size)
    val sizeSegments =
        CatalogueLayout.ROW_SIZE_CHOICES.map { count ->
            SettingsSegment(
                value = count,
                label = count.toString(),
                tag = AppearanceTags.catalogueRowSize(count),
                description = stringResource(R.string.appearance_choice_description, sizeTitle, count.toString()),
            )
        }
    val coverTitle = stringResource(R.string.appearance_catalogue_cover_size)
    val coverSegments =
        CatalogueCoverSize.entries.map { choice ->
            val label = stringResource(choice.labelRes())
            SettingsSegment(
                value = choice,
                label = label,
                tag = AppearanceTags.catalogueCoverSize(choice),
                description = stringResource(R.string.appearance_choice_description, coverTitle, label),
            )
        }
    val blurTitle = stringResource(R.string.appearance_catalogue_edge_blur)
    val blurSegments =
        CatalogueEdgeBlur.entries.map { choice ->
            val label = stringResource(choice.labelRes())
            SettingsSegment(
                value = choice,
                label = label,
                tag = AppearanceTags.catalogueEdgeBlur(choice),
                description = stringResource(R.string.appearance_choice_description, blurTitle, label),
            )
        }
    SettingsSection(title = stringResource(R.string.appearance_section_catalogue), modifier = modifier) {
        for (row in CatalogueRow.entries) {
            SettingsSwitchRow(
                label = stringResource(row.labelRes()),
                checked = layout.shows(row),
                onCheckedChange = { onEvent(AppearanceEvent.SetCatalogueRow(row, it)) },
                modifier = Modifier.tag(AppearanceTags.catalogueRow(row)),
                icon = Icons.Outlined.ViewAgenda,
                subtitle = stringResource(catalogueRowNoteRes(layout, row)),
                enabled = enabled,
            )
        }
        SettingsRow(
            label = genreTitle,
            icon = Icons.Outlined.Layers,
            subtitle = stringResource(R.string.appearance_catalogue_genre_count_note),
            role = null,
            below = {
                Spacer(Modifier.height(SettingsCardRecipes.CONTROL_GAP_DP.dp))
                SettingsSegmented(
                    segments = genreSegments,
                    value = layout.genreRows,
                    onChange = { onEvent(AppearanceEvent.SetCatalogueGenreRows(it)) },
                    enabled = enabled && layout.showGenres,
                )
            },
        )
        SettingsRow(
            label = sizeTitle,
            icon = Icons.Outlined.ViewModule,
            subtitle = stringResource(R.string.appearance_catalogue_row_size_note),
            role = null,
            below = {
                Spacer(Modifier.height(SettingsCardRecipes.CONTROL_GAP_DP.dp))
                SettingsSegmented(
                    segments = sizeSegments,
                    value = layout.rowSize,
                    onChange = { onEvent(AppearanceEvent.SetCatalogueRowSize(it)) },
                    enabled = enabled,
                )
            },
        )
        SettingsRow(
            label = coverTitle,
            icon = Icons.Outlined.ViewModule,
            subtitle = stringResource(R.string.appearance_catalogue_cover_size_note),
            role = null,
            below = {
                Spacer(Modifier.height(SettingsCardRecipes.CONTROL_GAP_DP.dp))
                SettingsSegmented(
                    segments = coverSegments,
                    value = layout.coverSize,
                    onChange = { onEvent(AppearanceEvent.SetCatalogueCoverSize(it)) },
                    enabled = enabled,
                )
            },
        )
        SettingsSwitchRow(
            label = stringResource(R.string.appearance_catalogue_badge),
            checked = layout.sourceBadge,
            onCheckedChange = { onEvent(AppearanceEvent.SetCatalogueSourceBadge(it)) },
            modifier = Modifier.tag(AppearanceTags.CATALOGUE_BADGE),
            icon = Icons.Outlined.Layers,
            subtitle = stringResource(R.string.appearance_catalogue_badge_note),
            enabled = enabled,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.appearance_catalogue_alt_titles),
            checked = layout.matchAltTitles,
            onCheckedChange = { onEvent(AppearanceEvent.SetCatalogueAltTitles(it)) },
            modifier = Modifier.tag(AppearanceTags.CATALOGUE_ALT_TITLES),
            icon = Icons.Outlined.Layers,
            subtitle = stringResource(R.string.appearance_catalogue_alt_titles_note),
            enabled = enabled,
        )
        SettingsRow(
            label = blurTitle,
            icon = Icons.Outlined.BlurLinear,
            subtitle = stringResource(R.string.appearance_catalogue_edge_blur_note),
            role = null,
            isLast = true,
            below = {
                Spacer(Modifier.height(SettingsCardRecipes.CONTROL_GAP_DP.dp))
                SettingsSegmented(
                    segments = blurSegments,
                    value = layout.edgeBlur,
                    onChange = { onEvent(AppearanceEvent.SetCatalogueEdgeBlur(it)) },
                    enabled = enabled,
                )
            },
        )
    }
}
