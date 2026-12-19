package moe.boundless.core.preferences.reader

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderSettings

/**
 * Everything the readers remember: the comic and novel settings, a reading mode per source and per title, a colour filter per
 * title. One document, read by the reader screens, the quick settings sheet and the Reading settings page alike, so a change
 * made in one shows in the others at once. The document keeps the Flutter key `reading_preferences_store_v1` and its shape, so a
 * backup imports as it is.
 */
public interface ReaderPreferences {
    /** The settings now and after every change. Only a real change is published. */
    public val settings: Flow<ReaderSettings>

    /** Applies [change] to the stored settings atomically. A change that returns its input writes nothing. */
    public suspend fun update(change: (ReaderSettings) -> ReaderSettings)
}

/** Applies [change] to the comic settings only. The result is held to the ranges of [ComicReaderSettings.normalized]. */
public suspend fun ReaderPreferences.updateComics(change: (ComicReaderSettings) -> ComicReaderSettings) {
    update { current -> current.copy(comics = change(current.comics).normalized()) }
}

/** Applies [change] to the novel settings only. The result is held to the ranges of [NovelReaderSettings.normalized]. */
public suspend fun ReaderPreferences.updateNovels(change: (NovelReaderSettings) -> NovelReaderSettings) {
    update { current -> current.copy(novels = change(current.novels).normalized()) }
}
