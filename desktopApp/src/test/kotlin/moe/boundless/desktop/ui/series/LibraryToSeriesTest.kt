package moe.boundless.desktop.ui.series

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.data.library.LibraryRepository
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.LocalConfirm
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalImageLoader
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.ScreenHolders
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.WindowsLooks
import moe.boundless.desktop.ui.library.LibraryScreen
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Library over the real graph: what it asks of the title page and of the two questions the title page shares with it. */
@OptIn(ExperimentalTestApi::class)
class LibraryToSeriesTest {
    private fun withLibrary(block: ComposeUiTest.(SeriesWorld, Navigator) -> Unit) =
        runComposeUiTest {
            val world = SeriesWorld()
            val navigator = Navigator()
            try {
                world.koin.get<LookService>().start(LookPlatform.Windows)
                runBlocking {
                    world.koin
                        .get<LibraryRepository>()
                        .add(NewLibraryEntry(world.series, "Alpha Scans", "The Demon King's Friend", knownChapterCount = 12))
                }
                setContent {
                    val holders = remember { ScreenHolders() }
                    DisposableEffect(holders) { onDispose { holders.close() } }
                    CompositionLocalProvider(
                        LocalKoin provides world.koin,
                        LocalHolders provides holders,
                        LocalDesktopPaths provides world.paths,
                        LocalImageLoader provides world.images,
                        LocalShortcuts provides ShortcutBus(),
                        LocalBackStack provides remember { BackStack() },
                        LocalNavigator provides navigator,
                        LocalNotices provides {},
                        LocalConfirm provides { _, _, _, _ -> },
                    ) {
                        BoundlessTheme(WindowsLooks.Glass) {
                            BackdropBehind {
                                Box(Modifier.fillMaxSize()) {
                                    AmbientBackdrop(Modifier.fillMaxSize())
                                    LibraryScreen(rememberLazyGridState(), null)
                                }
                            }
                        }
                    }
                }
                waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("The Demon King's Friend").fetchSemanticsNodes().isNotEmpty() }
                block(world, navigator)
            } finally {
                waitForIdle()
                world.close()
            }
        }

    @Test
    fun `a click on a saved title opens its page`() =
        withLibrary { _, navigator ->
            onNodeWithText("The Demon King's Friend").performClick()

            waitUntil(timeoutMillis = 30_000) { navigator.top != null }
            assertEquals(Route.Series("alpha", "m1"), navigator.top)
        }

    @Test
    fun `a picked title is filed in categories from the selection bar`() =
        withLibrary { _, _ ->
            onNodeWithText("The Demon King's Friend").performMouseInput { rightClick() }
            onNodeWithText("Select").performClick()
            onNodeWithContentDescription("Move to category").performClick()

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Add 1 title to categories").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("No categories yet. Create one below.").assertIsDisplayed()
            shot("library-categories")

            onNodeWithText("Cancel").performClick()
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Add 1 title to categories").fetchSemanticsNodes().isEmpty() }
        }

    @Test
    fun `a picked title is migrated from the selection bar and the page it picks is the migration page`() =
        withLibrary { _, navigator ->
            onNodeWithText("The Demon King's Friend").performMouseInput { rightClick() }
            onNodeWithText("Select").performClick()
            onNodeWithContentDescription("Migrate to another source").performClick()

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Migrate to…").fetchSemanticsNodes().isNotEmpty() }
            waitUntil(timeoutMillis = 30_000) {
                onAllNodesWithText("No other installed sources are available to migrate to.").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(null, navigator.top, "nothing moves until a source is picked")
        }
}
