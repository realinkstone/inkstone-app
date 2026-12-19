package moe.boundless.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onRoot
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import org.jetbrains.skia.Image
import java.io.File

/** The looks a Windows window can have, resolved the way the app resolves them. */
internal object WindowsLooks {
    fun of(
        mode: AppearanceMode = AppearanceMode.Dark,
        finish: ChromeFinish = ChromeFinish.Glass,
    ): ResolvedLook =
        LookResolver.resolve(AppearanceSettings(mode = mode, finish = finish), LookEnvironment(platform = LookPlatform.Windows))

    /** What a fresh install shows: Liquid Glass, dark. */
    val Glass: ResolvedLook = of()
}

/** The window's theme, backdrop and services around [content], with the ones a test watches replaced. */
@Composable
internal fun Themed(
    look: ResolvedLook = WindowsLooks.Glass,
    confirm: (String, String, String, () -> Unit) -> Unit = { _, _, _, _ -> },
    notices: (String) -> Unit = {},
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalConfirm provides confirm, LocalNotices provides notices) {
        BoundlessTheme(look) {
            BackdropBehind {
                Box(Modifier.fillMaxSize()) {
                    AmbientBackdrop(Modifier.fillMaxSize())
                    content()
                }
            }
        }
    }
}

/** Writes what the window looks like now to `build/ui-shots/[name].png`, so a person can look at it. Never asserted on. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.shot(name: String) {
    // A sheet or dialog is a root of its own: each is written next to the window.
    val roots = onAllNodes(isRoot()).fetchSemanticsNodes().size
    for (index in 0 until roots) {
        val root = onAllNodes(isRoot())[index]
        val size = root.fetchSemanticsNode().size
        // A window with only a dialog in it has no size of its own to draw.
        if (size.width == 0 || size.height == 0) continue
        val bitmap = root.captureToImage().asSkiaBitmap()
        val data = Image.makeFromBitmap(bitmap).encodeToData() ?: continue
        val file = if (index == 0) "$name.png" else "$name-popup$index.png"
        File("build/ui-shots").apply { mkdirs() }.resolve(file).writeBytes(data.bytes)
    }
}
