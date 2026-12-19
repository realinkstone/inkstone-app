package moe.boundless.desktop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.Outcome
import moe.boundless.core.diagnostics.JournalErrorLog
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.security.SecretStore
import moe.boundless.data.downloads.DownloadsRoot
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryViewModel
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.feature.settings.appearance.LookEnvironmentHub
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.settings.updates.AppUpdatesViewModel
import moe.boundless.feature.shell.ShellViewModel
import org.koin.core.Koin
import org.koin.core.parameter.ParametersDefinition
import org.koin.core.parameter.parametersOf
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** The production object graph over a real folder: the one the window opens on, started the way the app starts it. */
@OptIn(ExperimentalCoroutinesApi::class, kotlin.io.path.ExperimentalPathApi::class)
class DesktopGraphTest {
    private lateinit var root: Path
    private lateinit var paths: DesktopPaths
    private var koin: Koin? = null
    private val stores = mutableListOf<ViewModelStore>()

    @BeforeTest
    fun start() {
        // View models launch on the main dispatcher. A test has no window, so the default pool stands in for the UI thread.
        TestMain.set()
        root = Files.createTempDirectory("boundless-desktop")
        paths = DesktopPaths(root.resolve("Boundless"))
        koin = startDesktopGraph(paths, desktopReportHeader())
    }

    @AfterTest
    fun stop() {
        stores.forEach { it.clear() }
        koin?.close()
        TestMain.reset()
        // A state holder that was just cleared may still be finishing a write into the folder, so the delete tries again.
        repeat(DELETE_TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < DELETE_TRIES - 1) Thread.sleep(DELETE_WAIT_MILLIS)
        }
        root.deleteRecursively()
    }

    @Test
    fun `the folders of the install are made and the database lives in the data folder`() {
        listOf(paths.dataDirectory, paths.preferencesDirectory, paths.logsDirectory, paths.cacheDirectory, paths.downloadsDirectory)
            .forEach { assertTrue(it.exists(), "$it exists") }

        // The database file is made when something first opens it.
        koin!!.get<app.cash.sqldelight.db.SqlDriver>()
        assertTrue(paths.databaseFile.exists(), "the database file exists")
    }

    @Test
    fun `the library opens empty on a fresh install`() =
        runBlocking {
            val store = ViewModelStore().also(stores::add)
            val factory = viewModelFactory { addInitializer(LibraryViewModel::class) { koin!!.get() } }
            val library = ViewModelProvider.create(store, factory)[LibraryViewModel::class]

            val ready = withTimeout(20.seconds) { library.state.first { it.phase == LibraryPhase.Ready } }

            assertEquals(LibraryPhase.Ready, ready.phase)
            assertTrue(ready.cards.isEmpty(), "no saved titles yet")
        }

    @Test
    fun `a secret survives a restart of the graph`() =
        runBlocking {
            val first = koin!!.get<SecretStore>()
            assertIs<Outcome.Success<Unit>>(first.put("login/test", "cookie=1"))
            koin!!.close()

            koin = startDesktopGraph(paths, desktopReportHeader())
            val second = koin!!.get<SecretStore>()

            assertEquals(Outcome.Success<String?>("cookie=1"), second.get("login/test"))
        }

    @Test
    fun `the look service resolves a glass look for Windows and follows the system`() =
        runBlocking {
            val hub = koin!!.get<LookEnvironmentHub>()
            val service = koin!!.get<LookService>()
            service.start(LookPlatform.Windows)
            // Only the System display mode reads what the OS says.
            holder<AppearanceViewModel>().onEvent(AppearanceEvent.SetDisplayMode(AppearanceMode.System))

            hub.update(LookEnvironment(platform = LookPlatform.Windows, systemDark = false))
            val light = withTimeout(20.seconds) { service.look.first { !it.dark } }
            assertEquals(GlassTier.Painted, light.tier)

            hub.update(LookEnvironment(platform = LookPlatform.Windows, systemDark = true))
            val dark = withTimeout(20.seconds) { service.look.first { it.dark } }
            assertTrue(dark.surface.background != light.surface.background)
        }

    @Test
    fun `the seams a picture needs come from the graph`() {
        koin!!.get<ImageRequestResolver>()
        koin!!.get<ImageDescrambleGateway>()
        koin!!.get<PageFetcher>()
        koin!!.get<DownloadsRoot>()
        koin!!.get<JournalErrorLog>()
    }

    @Test
    fun `every holder of the window opens`() {
        // The shell takes the desktop rules, so its parameter is passed the way the window passes it.
        holder<ShellViewModel> { parametersOf(true) }
        holder<AppearanceViewModel>()
        holder<AppUpdatesViewModel>()
        holder<LibraryViewModel>()
    }

    private inline fun <reified T : ViewModel> holder(noinline parameters: ParametersDefinition? = null): T {
        val store = ViewModelStore().also(stores::add)
        val factory = viewModelFactory { addInitializer(T::class) { koin!!.get<T>(parameters = parameters) } }
        return ViewModelProvider.create(store, factory)[T::class]
    }

    private companion object {
        const val DELETE_TRIES = 5
        const val DELETE_WAIT_MILLIS = 200L
    }
}
