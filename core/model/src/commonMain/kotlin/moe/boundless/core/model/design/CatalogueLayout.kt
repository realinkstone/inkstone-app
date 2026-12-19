package moe.boundless.core.model.design

/** How big the covers of the merged catalogue's rows are. */
public enum class CatalogueCoverSize(
    public val storedName: String,
    /** The factor on the row card width. */
    public val scale: Float,
) {
    Small("small", 0.85f),
    Medium("medium", 1f),
    Large("large", 1.2f),
    ;

    public companion object {
        public fun parse(name: String?): CatalogueCoverSize = entries.firstOrNull { it.storedName == name } ?: Medium
    }
}

/** How strong the progressive blur at the edges of the merged catalogue is. */
public enum class CatalogueEdgeBlur(
    public val storedName: String,
    /** The factor on the blur radius and reach, 0 for none. */
    public val strength: Float,
) {
    Off("off", 0f),
    Soft("soft", 1f),
    Strong("strong", 1.6f),
    ;

    public companion object {
        public fun parse(name: String?): CatalogueEdgeBlur = entries.firstOrNull { it.storedName == name } ?: Soft
    }
}

/** A row of the All Sources page that can be switched off. */
public enum class CatalogueRow { Latest, Popular, YourCatalogue, Genres }

/** What the All Sources page of Browse shows and how it looks. The defaults are the page as it was before these choices. */
public data class CatalogueLayout(
    public val showLatest: Boolean = true,
    public val showPopular: Boolean = true,
    public val showYourCatalogue: Boolean = true,
    public val showGenres: Boolean = true,
    /** How many genre rows, one of [GENRE_CHOICES]. */
    public val genreRows: Int = DEFAULT_GENRE_ROWS,
    /** How many titles a row holds, one of [ROW_SIZE_CHOICES]. */
    public val rowSize: Int = DEFAULT_ROW_SIZE,
    public val coverSize: CatalogueCoverSize = CatalogueCoverSize.Medium,
    /** The "in 3 sources" mark on a card whose work more than one source holds. */
    public val sourceBadge: Boolean = true,
    public val edgeBlur: CatalogueEdgeBlur = CatalogueEdgeBlur.Soft,
    /**
     * A title the title databases (MangaBaka, AniList) know under another name joins the work of that name, so "Omniscient Reader" and
     * "Omniscient Reader's Viewpoint" are one card. The titles shown are sent to those databases to ask, which is why it can be off.
     */
    public val matchAltTitles: Boolean = true,
) {
    /** At least one row is on: with every row off the page would show nothing but the source list. */
    public val anyRow: Boolean get() = showLatest || showPopular || showYourCatalogue || showGenres

    /** Whether [row] is shown. */
    public fun shows(row: CatalogueRow): Boolean =
        when (row) {
            CatalogueRow.Latest -> showLatest
            CatalogueRow.Popular -> showPopular
            CatalogueRow.YourCatalogue -> showYourCatalogue
            CatalogueRow.Genres -> showGenres
        }

    /** This layout with [row] on or off. The last row on cannot be switched off: the page would show nothing but sources. */
    public fun withRow(
        row: CatalogueRow,
        shown: Boolean,
    ): CatalogueLayout {
        val next =
            when (row) {
                CatalogueRow.Latest -> copy(showLatest = shown)
                CatalogueRow.Popular -> copy(showPopular = shown)
                CatalogueRow.YourCatalogue -> copy(showYourCatalogue = shown)
                CatalogueRow.Genres -> copy(showGenres = shown)
            }
        return if (next.anyRow) next else this
    }

    /** The same layout with every number on a choice and one row at least on. */
    public fun normalized(): CatalogueLayout =
        copy(
            showLatest = showLatest || !anyRow,
            genreRows = genreRows.nearest(GENRE_CHOICES),
            rowSize = rowSize.nearest(ROW_SIZE_CHOICES),
        )

    public companion object {
        public const val DEFAULT_GENRE_ROWS: Int = 6
        public const val DEFAULT_ROW_SIZE: Int = 15
        public val GENRE_CHOICES: List<Int> = listOf(3, 6, 9, 12)
        public val ROW_SIZE_CHOICES: List<Int> = listOf(10, 15, 24)
        public val Default: CatalogueLayout = CatalogueLayout()

        private fun Int.nearest(choices: List<Int>): Int = choices.minByOrNull { kotlin.math.abs(it - this) } ?: choices.first()
    }
}
