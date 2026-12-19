package moe.boundless.core.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import okio.Path.Companion.toPath
import org.koin.dsl.koinApplication
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/** The real DataStore file: the four library stores survive a restart, share one file, and lose no write to another thread. */
class FileBackedLibraryPreferencesTest {
    private val file = Files.createTempDirectory("boundless-library-prefs-test").resolve("app.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()

    /** DataStore allows one live store per file, so a restart ends the earlier store's scope first. */
    private fun openStore() =
        CoroutineScope(Dispatchers.Default + SupervisorJob()).also { scopes += it }.let { scope ->
            PreferenceDataStoreFactory.createWithPath(scope = scope, produceFile = { file.toString().toPath() })
        }

    private fun close() {
        // DataStore frees the file once the earlier scope has finished, not when it is only cancelled.
        runBlocking { scopes.forEach { it.coroutineContext.job.cancelAndJoin() } }
        scopes.clear()
    }

    @AfterTest
    fun cleanUp() {
        close()
        Files.deleteIfExists(file)
        Files.deleteIfExists(file.parent)
    }

    private val libraryChanged =
        LibrarySettings(
            sort = LibrarySort(LibrarySortKey.LatestUpdated, descending = true),
            displayMode = LibraryDisplayMode.CompactGrid,
            density = LibraryGridDensity.Compact,
            badges =
                LibraryBadges(
                    contentRating = false,
                    readingStatus = false,
                    newChapters = false,
                    unreadCount = false,
                    downloadedCount = false,
                    trackerScore = true,
                    source = true,
                    inLibrary = false,
                    corners =
                        mapOf(
                            PosterBadgeKind.Pinned to PosterBadgeCorner.BottomRight,
                            PosterBadgeKind.Source to PosterBadgeCorner.TopRight,
                        ),
                ),
            progressReadout = LibraryProgressReadout.PercentLeft,
            progressStyle = CardProgressStyle.CircularBadge,
            showExtraCardInfo = true,
            browseGridScale = 1.3f,
            continueRailStyle = ContinueRailStyle.Compact,
            showFilterChips = false,
            contentType = LibraryContentType.Comics,
            showContinueRail = false,
            showAllTab = false,
        )

    @Test
    fun `a fresh file has the default settings of all four`() =
        runTest {
            val store = openStore()

            assertEquals(LibrarySettings(), DataStoreLibraryPreferences(store).settings.first())
            assertEquals(HistorySettings(), DataStoreHistoryPreferences(store).settings.first())
            assertEquals(LibraryUpdateSettings(), DataStoreLibraryUpdatePreferences(store).settings.first())
            assertEquals(LibraryContentSettings(), DataStoreLibraryContentPreferences(store).actions.first())
        }

    @Test
    fun `the library choices survive a restart`() =
        runTest {
            val first = openStore()
            DataStoreLibraryPreferences(first).update { libraryChanged }
            DataStoreHistoryPreferences(first).update { it.copy(sortOrder = HistorySortOrder.Progress, groupByDate = false) }
            DataStoreLibraryUpdatePreferences(first).update { it.copy(autoCheckEnabled = true, checkIntervalHours = 24, wifiOnly = true) }
            DataStoreLibraryContentPreferences(first).setAction(ContentRating.Mature, ContentAction.Show)
            close()

            val reopened = openStore()

            assertEquals(libraryChanged, DataStoreLibraryPreferences(reopened).settings.first())
            assertEquals(
                HistorySettings(HistorySortOrder.Progress, groupByDate = false),
                DataStoreHistoryPreferences(reopened).settings.first(),
            )
            assertEquals(
                LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 24, wifiOnly = true),
                DataStoreLibraryUpdatePreferences(reopened).settings.first(),
            )
            assertEquals(ContentAction.Show, DataStoreLibraryContentPreferences(reopened).actions.first().matureAction)
        }

    @Test
    fun `a value this build does not know reads as the default after a restart`() =
        runTest {
            val first = openStore()
            first.edit {
                it[stringPreferencesKey("library_density")] = "Sparkle"
                it[stringPreferencesKey("history_sort_order")] = "Sparkle"
                it[stringPreferencesKey("library_mature_action")] = "Sparkle"
            }
            close()

            val reopened = openStore()

            assertEquals(LibrarySettings(), DataStoreLibraryPreferences(reopened).settings.first())
            assertEquals(HistorySettings(), DataStoreHistoryPreferences(reopened).settings.first())
            assertEquals(LibraryContentSettings(), DataStoreLibraryContentPreferences(reopened).actions.first())
        }

    @Test
    fun `the library stores share one file with the others without disturbing each other`() =
        runTest {
            val store = openStore()
            DataStoreAppPreferences(store).setLastRepoUrl("https://example.com/repo")
            DataStoreContentPreferences(store).setAction(ContentRating.Mature, ContentAction.Hide)
            DataStoreChapterListPreferences(store).setHideRead(true)
            DataStoreLibraryPreferences(store).update { it.copy(density = LibraryGridDensity.Large) }
            DataStoreHistoryPreferences(store).update { it.copy(groupByDate = false) }
            DataStoreLibraryUpdatePreferences(store).update { it.copy(smartSkip = true) }
            DataStoreLibraryContentPreferences(store).setAction(ContentRating.Mature, ContentAction.Show)
            close()

            val reopened = openStore()

            assertEquals("https://example.com/repo", DataStoreAppPreferences(reopened).lastRepoUrl.first())
            assertEquals(ContentAction.Hide, DataStoreContentPreferences(reopened).settings.first().matureAction)
            assertEquals(true, DataStoreChapterListPreferences(reopened).settings.first().hideRead)
            assertEquals(LibraryGridDensity.Large, DataStoreLibraryPreferences(reopened).settings.first().density)
            assertEquals(false, DataStoreHistoryPreferences(reopened).settings.first().groupByDate)
            assertEquals(true, DataStoreLibraryUpdatePreferences(reopened).settings.first().smartSkip)
            assertEquals(ContentAction.Show, DataStoreLibraryContentPreferences(reopened).actions.first().matureAction)
        }

    @Test
    fun `writers on many threads lose none of each other's keys`() =
        runTest(timeout = 120.seconds) {
            val library = DataStoreLibraryPreferences(openStore())

            // One writer per field, each flipping its field and ending, at the last flip, on a value that is not the default.
            withContext(Dispatchers.Default) {
                listOf<suspend (Int) -> Unit>(
                    { n -> library.update { it.copy(sort = it.sort.copy(key = LibrarySortKey.entries[n % 3 + 7])) } },
                    { n -> library.update { it.copy(sort = it.sort.copy(descending = n % 2 == 0)) } },
                    { n -> library.update { it.copy(displayMode = LibraryDisplayMode.entries[(n + 1) % 3 + 1]) } },
                    { n -> library.update { it.copy(density = LibraryGridDensity.entries[n % 2 * 2]) } },
                    { n -> library.update { it.copy(badges = it.badges.copy(contentRating = n % 2 == 1)) } },
                    { n -> library.update { it.copy(badges = it.badges.copy(readingStatus = n % 2 == 1)) } },
                    { n -> library.update { it.copy(badges = it.badges.copy(newChapters = n % 2 == 1)) } },
                    { n -> library.update { it.copy(badges = it.badges.copy(unreadCount = n % 2 == 1)) } },
                    { n -> library.update { it.copy(badges = it.badges.copy(downloadedCount = n % 2 == 1)) } },
                    { n -> library.update { it.copy(progressReadout = LibraryProgressReadout.entries[n % 2 + 3]) } },
                    { n -> library.update { it.copy(showFilterChips = n % 2 == 1) } },
                    { n -> library.update { it.copy(contentType = LibraryContentType.entries[n % 2 + 1]) } },
                    { n -> library.update { it.copy(showContinueRail = n % 2 == 1) } },
                    { n -> library.update { it.copy(showAllTab = n % 2 == 1) } },
                ).map { write ->
                    async { repeat(FLIPS) { write(it) } }
                }.awaitAll()
            }

            // The last flip is n = 24 for every writer.
            val expected =
                LibrarySettings(
                    sort = LibrarySort(LibrarySortKey.UnreadCount, descending = true),
                    displayMode = LibraryDisplayMode.CompactGrid,
                    density = LibraryGridDensity.Compact,
                    badges =
                        LibraryBadges(
                            contentRating = false,
                            readingStatus = false,
                            newChapters = false,
                            unreadCount = false,
                            downloadedCount = false,
                        ),
                    progressReadout = LibraryProgressReadout.ChaptersRead,
                    showFilterChips = false,
                    contentType = LibraryContentType.Comics,
                    showContinueRail = false,
                    showAllTab = false,
                )
            assertEquals(expected, library.settings.first())
        }

    @Test
    fun `the four stores written from many threads at once keep every field`() =
        runTest(timeout = 120.seconds) {
            val store = openStore()
            val library = DataStoreLibraryPreferences(store)
            val history = DataStoreHistoryPreferences(store)
            val updates = DataStoreLibraryUpdatePreferences(store)
            val content = DataStoreLibraryContentPreferences(store)

            withContext(Dispatchers.Default) {
                listOf(
                    async { repeat(FLIPS) { n -> library.update { it.copy(showAllTab = n % 2 == 1) } } },
                    async { repeat(FLIPS) { n -> history.update { it.copy(groupByDate = n % 2 == 1) } } },
                    async { repeat(FLIPS) { n -> history.update { it.copy(sortOrder = HistorySortOrder.entries[n % 4 + 1]) } } },
                    async { repeat(FLIPS) { n -> updates.update { it.copy(wifiOnly = n % 2 == 0) } } },
                    async { repeat(FLIPS) { n -> updates.update { it.copy(checkIntervalHours = listOf(1, 3, 6, 24)[n % 4]) } } },
                    async { repeat(FLIPS) { n -> content.setAction(ContentRating.Mature, ContentAction.entries[n % 3]) } },
                    async { repeat(FLIPS) { n -> content.setAction(ContentRating.Unknown, ContentAction.entries[(n + 1) % 3]) } },
                ).awaitAll()
            }

            // The last flip is n = 24 for every writer.
            assertEquals(false, library.settings.first().showAllTab)
            assertEquals(HistorySettings(HistorySortOrder.OldestRead, groupByDate = false), history.settings.first())
            assertEquals(LibraryUpdateSettings(wifiOnly = true, checkIntervalHours = 1), updates.settings.first())
            assertEquals(
                LibraryContentSettings(unknownAction = ContentAction.Blur, matureAction = ContentAction.Show),
                content.actions.first(),
            )
        }

    @Test
    fun `the preferences module binds the four library stores`() {
        val app = koinApplication { modules(preferencesModule) }
        try {
            assertIs<DataStoreLibraryPreferences>(app.koin.get<LibraryPreferences>())
            assertIs<DataStoreHistoryPreferences>(app.koin.get<HistoryPreferences>())
            assertIs<DataStoreLibraryUpdatePreferences>(app.koin.get<LibraryUpdatePreferences>())
            assertIs<FollowingLibraryContentPreferences>(app.koin.get<LibraryContentPreferences>())
        } finally {
            app.close()
        }
    }

    @Test
    fun `the preferences module still binds the stores that were there`() {
        val app = koinApplication { modules(preferencesModule) }
        try {
            assertIs<DataStoreContentPreferences>(app.koin.get<ContentPreferences>())
            assertIs<DataStoreNavLayoutPreferences>(app.koin.get<NavLayoutPreferences>())
            assertIs<DataStoreSidebarPreferences>(app.koin.get<SidebarPreferences>())
            assertIs<DataStoreSearchPreferences>(app.koin.get<SearchPreferences>())
            assertIs<DataStoreSearchHistory>(app.koin.get<SearchHistory>())
        } finally {
            app.close()
        }
    }

    private companion object {
        const val FLIPS = 25
    }
}
