package moe.boundless.core.preferences.reader

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.TitleColorFilter
import moe.boundless.core.preferences.MemoryPreferencesStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The store over a real DataStore with the real key, and the per title and per source resolution. */
class ReaderPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: ReaderPreferences = DataStoreReaderPreferences(store)

    @Test
    fun `a fresh install reads the defaults`() =
        runTest {
            assertEquals(
                ComicReadingMode.LongStrip,
                preferences.settings
                    .first()
                    .comics.readingMode,
            )
        }

    @Test
    fun `a comic change is stored and read back`() =
        runTest {
            preferences.updateComics { it.copy(readingMode = ComicReadingMode.PagedRtl, brightness = 130.0) }

            val read = preferences.settings.first().comics
            assertEquals(ComicReadingMode.PagedRtl, read.readingMode)
            assertEquals(130.0, read.brightness)
        }

    @Test
    fun `a change from a screen is held to its range`() =
        runTest {
            preferences.updateComics { it.copy(brightness = 900.0, cropAmount = -4.0) }
            preferences.updateNovels { it.copy(marginsVertical = 5.0) }

            assertEquals(
                150.0,
                preferences.settings
                    .first()
                    .comics.brightness,
            )
            assertEquals(
                0.0,
                preferences.settings
                    .first()
                    .comics.cropAmount,
            )
            assertEquals(
                50.0,
                preferences.settings
                    .first()
                    .novels.marginsVertical,
            )
        }

    @Test
    fun `a change that returns its input writes nothing`() =
        runTest {
            preferences.update { it }

            assertNull(
                store.data.first()[
                    androidx.datastore.preferences.core
                        .stringPreferencesKey("reading_preferences_store_v1"),
                ],
            )
        }

    @Test
    fun `the stored text is the Flutter document under the Flutter key`() =
        runTest {
            preferences.updateNovels { it.copy(font = NovelFont.Kalam) }

            val text =
                store.data.first()[
                    androidx.datastore.preferences.core
                        .stringPreferencesKey("reading_preferences_store_v1"),
                ]!!
            assertEquals(NovelFont.Kalam, ReaderSettingsJson.decode(text).novels.font)
            assertEquals(true, text.contains("\"font\":\"kalam\""))
        }

    @Test
    fun `a source override changes the mode for that source only`() =
        runTest {
            preferences.update { it.withReadingModeOverride("src", ComicReadingMode.PagedLtr) }
            val settings = preferences.settings.first()

            assertEquals(ComicReadingMode.PagedLtr, settings.comicsFor("src").readingMode)
            assertEquals(ComicReadingMode.LongStrip, settings.comicsFor("other").readingMode)
        }

    @Test
    fun `a title override beats the source override and clears back to it`() =
        runTest {
            preferences.update { it.withReadingModeOverride("src", ComicReadingMode.PagedLtr) }
            preferences.update { it.withTitleReadingModeOverride("src", "m1", ComicReadingMode.LongStrip) }
            assertEquals(
                ComicReadingMode.LongStrip,
                preferences.settings
                    .first()
                    .comicsFor("src", "m1")
                    .readingMode,
            )
            assertEquals(
                ComicReadingMode.PagedLtr,
                preferences.settings
                    .first()
                    .comicsFor("src", "m2")
                    .readingMode,
            )

            preferences.update { it.withTitleReadingModeOverride("src", "m1", null) }
            assertEquals(
                ComicReadingMode.PagedLtr,
                preferences.settings
                    .first()
                    .comicsFor("src", "m1")
                    .readingMode,
            )
        }

    @Test
    fun `a title colour filter replaces the six global colour fields for that title`() =
        runTest {
            preferences.updateComics { it.copy(brightness = 90.0, invert = true) }
            preferences.update { it.withTitleColorFilter("src", "m1", TitleColorFilter(brightness = 120.0, grayscale = true)) }
            val settings = preferences.settings.first()

            val withFilter = settings.comicsFor("src", "m1")
            assertEquals(120.0, withFilter.brightness)
            assertEquals(true, withFilter.grayscale)
            assertEquals(false, withFilter.invert)
            assertEquals(90.0, settings.comicsFor("src", "m2").brightness)
            assertEquals(true, settings.comicsFor("src", "m2").invert)
        }

    @Test
    fun `the same object comes back when nothing differs`() {
        val settings =
            moe.boundless.core.model.reader
                .ReaderSettings()

        assertEquals(true, settings.comicsFor("src", "m") === settings.comics)
    }
}
