@file:OptIn(ExperimentalTestApi::class)

package moe.boundless.desktop.ui.sources

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import moe.boundless.core.model.SettingsField
import moe.boundless.core.model.SettingsOption
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.security.desktopSecretStore
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSavedRepoRepository
import moe.boundless.data.testing.FakeSourceCatalogRepository
import moe.boundless.data.testing.FakeSourceInstaller
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeSourceSettingsRepository
import moe.boundless.data.testing.testInstalled
import moe.boundless.desktop.app.desktopModules
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.LocalConfirm
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.ScreenHolders
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.WindowsLooks
import moe.boundless.desktop.ui.browse.MemoryPreferences
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively

/**
 * The object graph of the app over a real folder with the source stores replaced by the in-memory ones of the data tests: one
 * installed source that declares a settings form, no saved repository, and a catalog and an installer that answer from memory. The
 * library, the categories and the preferences are real, so a page drives them the way a person does and a test reads what was
 * written. No network is touched.
 */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
internal class PagesWorld : AutoCloseable {
    val root: Path = Files.createTempDirectory("boundless-pages")
    val paths = DesktopPaths(root.resolve("Boundless"))
    val settings = FakeSourceSettingsRepository()
    val installed =
        FakeInstalledSourceRepository(
            listOf(
                testInstalled(
                    "alpha",
                    "Alpha Scans",
                    website = "https://alpha.example",
                    hosts = listOf("cdn.alpha.example"),
                    settingsSchema =
                        listOf(
                            SettingsField.Section("Connection"),
                            SettingsField.Text("server", "Server", placeholder = "https://example.com"),
                            SettingsField.Toggle("covers", "Load covers", default = true),
                            SettingsField.Select(
                                "quality",
                                "Quality",
                                listOf(SettingsOption("hd", "HD"), SettingsOption("sd", "SD")),
                                default = "hd",
                            ),
                        ),
                ),
            ),
        )
    val installer = FakeSourceInstaller(installed, settings)
    val repos = FakeSavedRepoRepository()
    val catalog = FakeSourceCatalogRepository()
    val runtime = FakeSourceRuntime()
    val koin: Koin

    init {
        listOf(paths.dataDirectory, paths.preferencesDirectory, paths.logsDirectory, paths.cacheDirectory, paths.downloadsDirectory)
            .forEach { Files.createDirectories(it) }
        val modules =
            desktopModules(paths, desktopSecretStore(paths.dataDirectory), desktopReportHeader()) +
                module {
                    single<InstalledSourceRepository> { installed }
                    single<SourceSettingsRepository> { settings }
                    single<SourceInstaller> { installer }
                    single<SavedRepoRepository> { repos }
                    single<SourceCatalogRepository> { catalog }
                    single<SourceRuntime> { runtime }
                    single<DataStore<Preferences>> { MemoryPreferences() }
                }
        koin = koinApplication { modules(modules) }.koin
    }

    override fun close() {
        koin.close()
        repeat(DELETE_TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < DELETE_TRIES - 1) Thread.sleep(DELETE_WAIT_MILLIS)
        }
    }

    private companion object {
        const val DELETE_TRIES = 5
        const val DELETE_WAIT_MILLIS = 200L
    }
}

/** What a window of the app records for a test: the pages pushed, the notices shown and the questions asked. */
internal class PagesWindow {
    val navigator = Navigator()
    val notices = mutableListOf<String>()
    val questions = mutableListOf<Triple<String, String, String>>()
    val bus = ShortcutBus()
    private var answer: (() -> Unit)? = null

    /** Says yes to the last question the page asked. */
    fun answerYes() {
        answer?.invoke()
        answer = null
    }

    fun asked(
        title: String,
        body: String,
        label: String,
        onConfirm: () -> Unit,
    ) {
        questions += Triple(title, body, label)
        answer = onConfirm
    }
}

/** Runs [block] in a window over a [PagesWorld] and closes the world after it. */
internal fun runInWorld(block: ComposeUiTest.(PagesWorld, PagesWindow) -> Unit) =
    androidx.compose.ui.test.v2.runComposeUiTest {
        val world = PagesWorld()
        try {
            world.koin.get<LookService>().start(LookPlatform.Windows)
            block(world, PagesWindow())
        } finally {
            world.close()
        }
    }

/** Puts [content] in a window of the app: the theme, the state holders of the world and the recorders of [window]. */
internal fun ComposeUiTest.showInWorld(
    world: PagesWorld,
    window: PagesWindow,
    content: @Composable () -> Unit,
) = setContent {
    val holders = remember { ScreenHolders() }
    DisposableEffect(holders) { onDispose { holders.close() } }
    CompositionLocalProvider(
        LocalKoin provides world.koin,
        LocalHolders provides holders,
        LocalDesktopPaths provides world.paths,
        LocalShortcuts provides window.bus,
        LocalBackStack provides remember { BackStack() },
        LocalNavigator provides window.navigator,
        LocalNotices provides { window.notices += it },
        LocalConfirm provides window::asked,
    ) {
        BoundlessTheme(WindowsLooks.Glass) {
            BackdropBehind {
                Box(Modifier.fillMaxSize()) {
                    AmbientBackdrop(Modifier.fillMaxSize())
                    content()
                }
            }
        }
    }
}
