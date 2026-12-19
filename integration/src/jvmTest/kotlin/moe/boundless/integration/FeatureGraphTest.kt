package moe.boundless.integration

import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestBridge
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.core.preferences.AppPreferences
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.core.preferences.SearchHistory
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.core.preferences.SidebarPreferences
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.TitleMarks
import moe.boundless.data.sources.install.LaunchReports
import moe.boundless.data.sources.install.LaunchUpdateSweep
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.shell.TabSwitchRequests
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.time.Clock

/**
 * The Koin graph of the screens over the real data layer: every state holder resolves out of the modules an app lists, with
 * the production database, preferences, installer, engine and runtime behind it and only the network replaced. A missing
 * binding or a parameter in the wrong position fails here and not at the first screen on a device.
 */
class FeatureGraphTest {
    @Test
    fun `the sources screens resolve`() =
        flowTest { graph ->
            graph.sourcesHome()
            graph.repoCatalog("https://example.com/repo")
            graph.sourceSettings("ext")
        }

    @Test
    fun `the browse screens resolve`() =
        flowTest { graph ->
            graph.browseHome()
            graph.sourceBrowse("ext")
        }

    @Test
    fun `the series screen resolves for a title`() =
        flowTest { graph ->
            graph.series(SeriesRef("ext", "m1"))
        }

    @Test
    fun `the settings screen resolves`() =
        flowTest { graph ->
            graph.settingsScreen()
        }

    @Test
    fun `a screen gets a new state holder each time it opens`() =
        flowTest { graph ->
            val first = graph.sourceBrowse("ext")
            val second = graph.sourceBrowse("ext")

            assertNotSame(first.viewModel, second.viewModel)
        }

    @Test
    fun `the launch sweep and its reports resolve as one instance`() =
        flowTest { graph ->
            val sweep = graph.koin.get<LaunchUpdateSweep>()

            assertSame(sweep, graph.koin.get<LaunchReports>())
            assertSame(sweep, graph.koin.get<LaunchUpdateSweep>())
        }

    @Test
    fun `the image contracts resolve out of the real graph`() =
        flowTest { graph ->
            graph.koin.get<ImageRequestResolver>()
            graph.koin.get<ImageDescrambleGateway>()
            graph.koin.get<ImageRequestBridge>()
        }

    @Test
    fun `the contracts the screens read resolve`() =
        flowTest { graph ->
            graph.koin.get<SourceRuntime>()
            graph.koin.get<SourceInstaller>()
            graph.koin.get<ContentAccess>()
            graph.koin.get<ContentPreferences>()
            graph.koin.get<AppPreferences>()
            graph.koin.get<ChapterListPreferences>()
        }

    @Test
    fun `the tracer the app binds is the one every screen and the runtime use`() =
        flowTest { graph ->
            assertSame(graph.spans, graph.koin.get<Tracer>())
        }

    @Test
    fun `the library screens resolve`() =
        flowTest { graph ->
            graph.libraryScreen()
            graph.categoriesScreen()
            graph.libraryUpdatesScreen()
        }

    @Test
    fun `the assignment sheet resolves with the titles it files as its parameter`() =
        flowTest { graph ->
            val sheet = graph.categoryAssign(listOf(SeriesRef("ext", "m1"), SeriesRef("ext", "m2")))

            assertEquals(2, sheet.await("the sheet") { it.isLoaded }.titleCount)
        }

    @Test
    fun `the history and search screens resolve`() =
        flowTest { graph ->
            graph.historyScreen()
            graph.searchScreen()
        }

    @Test
    fun `the shell resolves on a phone and on a Mac and without being told`() =
        flowTest { graph ->
            graph.shellScreen(isMac = false)
            graph.shellScreen(isMac = true)
            graph.shellScreenWithoutParameter()
        }

    @Test
    fun `the Navigation settings page resolves`() =
        flowTest { graph ->
            graph.navigationSettingsScreen()
        }

    @Test
    fun `a screen holder of the library slice is a new instance every time`() =
        flowTest { graph ->
            assertNotSame(graph.libraryScreen().viewModel, graph.libraryScreen().viewModel)
            assertNotSame(graph.historyScreen().viewModel, graph.historyScreen().viewModel)
            assertNotSame(graph.shellScreen().viewModel, graph.shellScreen().viewModel)
        }

    @Test
    fun `the two mailboxes of the shell are one instance for the whole app`() =
        flowTest { graph ->
            assertSame(graph.tabRequests, graph.koin.get<TabSwitchRequests>())
            assertSame(graph.linkRequests, graph.koin.get<AppLinkRequests>())
        }

    @Test
    fun `the library contracts resolve out of the real graph`() =
        flowTest { graph ->
            graph.koin.get<LibraryUpdateRunner>()
            graph.koin.get<ReadMarks>()
            graph.koin.get<LibraryRepository>()
            graph.koin.get<LibraryPages>()
            graph.koin.get<CategoryRepository>()
            graph.koin.get<ReadingHistory>()
            graph.koin.get<ReadingRecorder>()
            graph.koin.get<LibraryUpdateStatusStore>()
            graph.koin.get<IncognitoSession>()
            graph.koin.get<TitleMarks>()
        }

    @Test
    fun `the history and the recorder are one object over the same rows`() =
        flowTest { graph ->
            assertSame<Any>(graph.koin.get<ReadingHistory>(), graph.koin.get<ReadingRecorder>())
        }

    @Test
    fun `the four library preference stores and the layout stores resolve`() =
        flowTest { graph ->
            graph.koin.get<LibraryPreferences>()
            graph.koin.get<HistoryPreferences>()
            graph.koin.get<LibraryUpdatePreferences>()
            graph.koin.get<LibraryContentPreferences>()
            graph.koin.get<NavLayoutPreferences>()
            graph.koin.get<SidebarPreferences>()
            graph.koin.get<SearchPreferences>()
            graph.koin.get<SearchHistory>()
        }

    @Test
    fun `the Library follows the Content settings in the real graph`() =
        flowTest { graph ->
            val content = graph.koin.get<ContentPreferences>()

            ContentRating.entries.forEach { content.setAction(it, ContentAction.Show) }

            assertEquals(
                LibraryContentSettings(ContentAction.Show, ContentAction.Show, ContentAction.Show),
                graph.libraryContentPreferences.actions.first(),
            )
        }

    @Test
    fun `the library stores answer with the defaults of a fresh install`() =
        flowTest { graph ->
            assertEquals(LibrarySettings(), graph.libraryPreferences.settings.first())
            assertEquals(HistorySettings(), graph.historyPreferences.settings.first())
            assertEquals(LibraryUpdateSettings(), graph.updatePreferences.settings.first())
            assertEquals(LibraryContentSettings(), graph.libraryContentPreferences.actions.first())
            assertEquals(NavLayout(), graph.navLayoutPreferences.layout.first())
            assertEquals(SidebarPreference.Auto, graph.sidebarPreferences.preference.first())
        }

    @Test
    fun `the clock and the database driver of the graph are the ones the data layer reads`() =
        flowTest { graph ->
            assertSame(graph.clock, graph.koin.get<Clock>())
            assertSame(graph.sql, graph.koin.get<SqlDriver>())
        }

    @Test
    fun `the read marks are the real ones and one instance serves every screen`() =
        flowTest { graph ->
            assertSame(graph.readMarks, graph.koin.get<ReadMarks>())
            assertIs<Outcome.Success<Int>>(graph.readMarks.markRead(SeriesRef("ext", "m1"), listOf("c1")))
            assertEquals(
                setOf("c1"),
                graph.readMarks
                    .observe(SeriesRef("ext", "m1"))
                    .first()
                    .readChapterIds,
            )
        }
}
