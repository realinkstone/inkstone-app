package moe.boundless.desktop.ui.account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import moe.boundless.core.model.design.LookPlatform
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
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind

/** What a test of a whole page needs to see of the window: the notices it showed, the questions it asked, and where it went. */
internal class TestWindow(
    val notices: MutableList<String> = mutableListOf(),
    val navigator: Navigator = Navigator(),
    val questions: MutableList<String> = mutableListOf(),
    /** Whether a question is answered yes at once. */
    var agree: Boolean = true,
)

/** Draws [page] in the window of the app over the graph of [world], with the services of the window that a page reads. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.showInWindow(
    world: AccountWorld,
    window: TestWindow = TestWindow(),
    page: @Composable () -> Unit,
) {
    world.koin.get<LookService>().start(LookPlatform.Windows)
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
            LocalNavigator provides window.navigator,
            LocalNotices provides { window.notices += it },
            LocalConfirm provides { title, _, _, action ->
                window.questions += title
                if (window.agree) action()
            },
        ) {
            BoundlessTheme(WindowsLooks.Glass) {
                BackdropBehind {
                    Box(Modifier.fillMaxSize()) {
                        AmbientBackdrop(Modifier.fillMaxSize())
                        page()
                    }
                }
            }
        }
    }
}
