package moe.boundless.core.model.reader

/**
 * Everything the reader remembers, the value of the one stored document `reading_preferences_store_v1` (comics, novels, a
 * reading mode per source, a reading mode per title, a colour filter per title). The overrides are keyed as the Flutter app keys
 * them: the source id for a source, `sourceId:mangaId` for a title.
 */
public data class ReaderSettings(
    val comics: ComicReaderSettings = ComicReaderSettings(),
    val novels: NovelReaderSettings = NovelReaderSettings(),
    val readingModeOverrides: Map<String, ComicReadingMode> = emptyMap(),
    val titleReadingModeOverrides: Map<String, ComicReadingMode> = emptyMap(),
    val titleColorFilters: Map<String, TitleColorFilter> = emptyMap(),
) {
    /**
     * The comic settings for one title: the global ones with the reading mode of the title if it has an override, else of its
     * source, and the title's own colour filter replacing the six global colour fields. The same object comes back when
     * nothing differs.
     */
    public fun comicsFor(
        sourceId: String,
        mangaId: String? = null,
    ): ComicReaderSettings {
        val titleKey = mangaId?.let { titleKey(sourceId, it) }
        val mode = (titleKey?.let(titleReadingModeOverrides::get)) ?: readingModeOverrides[sourceId]
        val filter = titleKey?.let(titleColorFilters::get)
        if ((mode == null || mode == comics.readingMode) && filter == null) return comics
        return comics.copy(
            readingMode = mode ?: comics.readingMode,
            brightness = filter?.brightness ?: comics.brightness,
            contrast = filter?.contrast ?: comics.contrast,
            saturation = filter?.saturation ?: comics.saturation,
            grayscale = filter?.grayscale ?: comics.grayscale,
            invert = filter?.invert ?: comics.invert,
            paperEffect = filter?.paperEffect ?: comics.paperEffect,
        )
    }

    /** The colour filter of one title, or null. */
    public fun titleColorFilter(
        sourceId: String,
        mangaId: String,
    ): TitleColorFilter? = titleColorFilters[titleKey(sourceId, mangaId)]

    /** A copy with the source's reading mode set, or cleared for null. */
    public fun withReadingModeOverride(
        sourceId: String,
        mode: ComicReadingMode?,
    ): ReaderSettings =
        copy(
            readingModeOverrides =
                if (mode ==
                    null
                ) {
                    readingModeOverrides - sourceId
                } else {
                    readingModeOverrides + (sourceId to mode)
                },
        )

    /** A copy with the title's reading mode set, or cleared for null. */
    public fun withTitleReadingModeOverride(
        sourceId: String,
        mangaId: String,
        mode: ComicReadingMode?,
    ): ReaderSettings {
        val key = titleKey(sourceId, mangaId)
        return copy(
            titleReadingModeOverrides =
                if (mode ==
                    null
                ) {
                    titleReadingModeOverrides - key
                } else {
                    titleReadingModeOverrides + (key to mode)
                },
        )
    }

    /** A copy with the title's colour filter set, or cleared for null. */
    public fun withTitleColorFilter(
        sourceId: String,
        mangaId: String,
        filter: TitleColorFilter?,
    ): ReaderSettings {
        val key = titleKey(sourceId, mangaId)
        return copy(titleColorFilters = if (filter == null) titleColorFilters - key else titleColorFilters + (key to filter))
    }

    /** Keys of the overrides. */
    public companion object {
        /** The key of a title in the per title maps. */
        public fun titleKey(
            sourceId: String,
            mangaId: String,
        ): String = "$sourceId:$mangaId"
    }
}
