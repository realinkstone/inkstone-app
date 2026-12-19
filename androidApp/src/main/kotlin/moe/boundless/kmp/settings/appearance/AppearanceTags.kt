package moe.boundless.kmp.settings.appearance

import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.UiFont

/** Test tags of the Appearance page. The `appearance_` prefix keeps them apart from the hub's `more_appearance` row tag. */
internal object AppearanceTags {
    const val BACK = "appearance_back"
    const val LIST = "appearance_list"
    const val LIBRARY_CARDS = "appearance_library_cards"
    const val CARD_BADGES = "appearance_card_badges"
    const val SERIES_PAGE = "appearance_series_page"
    const val BACKGROUND = "appearance_background"
    const val COVER_PANORAMA = "appearance_cover_panorama"
    const val FRAME_RATE = "appearance_frame_rate"
    const val LAUNCH_FLIP = "appearance_launch_flip"
    const val COVER_FLY = "appearance_cover_fly"
    const val TEXT_SIZE = "appearance_text_size"

    /** The whole swatch grid; a swatch is found by its name under it. */
    const val ACCENTS = "appearance_accents"
    const val DYNAMIC_COVER_ACCENT = "appearance_dynamic_cover_accent"
    const val THEME_NOTE = "appearance_theme_note"
    const val REDUCE_EFFECTS = "appearance_reduce_effects"

    /** One segment of the Display control. */
    fun displayMode(mode: AppearanceMode): String = "appearance_display_${mode.storedName}"

    /** One segment of the UI Theme control. */
    fun finish(finish: ChromeFinish): String = "appearance_theme_${finish.storedName}"

    /** One segment of the Interface Font control. */
    fun font(font: UiFont): String = "appearance_font_${font.storedName}"

    /** One segment of the Loading Indicator Weight control. */
    fun progressWeight(weight: ProgressWeight): String = "appearance_progress_weight_${weight.storedName}"

    /** One segment of the Loading Indicator Style control. */
    fun progressStyle(style: ProgressStyle): String = "appearance_progress_style_${style.storedName}"

    fun appIcon(storedId: String): String = "appearance_app_icon_$storedId"

    fun browseLayout(layout: BrowseLayout): String = "appearance_browse_layout_${layout.storedName}"

    const val SHOW_ALL_SOURCES = "appearance_show_all_sources"

    fun browseStart(start: BrowseStart): String = "appearance_browse_start_${start.storedName}"

    /** The switch of a row of the merged catalogue. */
    fun catalogueRow(row: CatalogueRow): String = "appearance_catalogue_row_${row.name.lowercase()}"

    /** One segment of the Genre Rows Shown control. */
    fun catalogueGenreRows(count: Int): String = "appearance_catalogue_genre_rows_$count"

    /** One segment of the Titles per Row control. */
    fun catalogueRowSize(count: Int): String = "appearance_catalogue_row_size_$count"

    /** One segment of the Cover Size control. */
    fun catalogueCoverSize(size: CatalogueCoverSize): String = "appearance_catalogue_cover_${size.storedName}"

    /** One segment of the Edge Blur control. */
    fun catalogueEdgeBlur(blur: CatalogueEdgeBlur): String = "appearance_catalogue_blur_${blur.storedName}"

    const val CATALOGUE_BADGE = "appearance_catalogue_badge"
    const val CATALOGUE_ALT_TITLES = "appearance_catalogue_alt_titles"
}
