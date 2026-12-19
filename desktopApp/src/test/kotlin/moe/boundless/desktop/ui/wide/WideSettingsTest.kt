package moe.boundless.desktop.ui.wide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.shot
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintToggleRow
import kotlin.test.Test

/** A settings page in a desktop window uses its width: the title in a pane of its own, the rows beside it. */
@OptIn(ExperimentalTestApi::class)
class WideSettingsTest {
    @Test
    fun `a settings page lays out for the desktop at 1280 1440 and 1920`() {
        for (width in listOf(1280, 1440, 1920)) {
            runComposeUiTest {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        Themed {
                            Box(Modifier.size((width - 220).dp, 800.dp)) {
                                MintHost {
                                    MintSettingsPage("Appearance", onBack = {}, animate = false) {
                                        MintSection("Motion")
                                        MintToggleRow("Cover flight", true, {}, note = "A tapped cover flies into its page.")
                                        MintToggleRow("Launch animation", true, {}, note = "Your tabs light up in turn.")
                                    }
                                }
                            }
                        }
                    }
                }
                onNodeWithText("Cover flight").assertIsDisplayed()
                shot("wide-settings-$width")
            }
        }
    }
}
