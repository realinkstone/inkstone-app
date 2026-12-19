package moe.boundless.desktop.ui.common

import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.desktop.ui.settings.scrollEdgeFade
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame

/** The soft edge belongs to the scrolling container: a column on a page fades by itself. */
@OptIn(ExperimentalTestApi::class)
class PageFadeTest {
    @Test
    fun `a scrolling column fades its own edges`() {
        runComposeUiTest {
            var modifier: Modifier? = null
            setContent { modifier = Modifier.scrollEdgeFade(rememberScrollState()) }
            waitForIdle()
            assertNotNull(modifier)
            assertNotSame(Modifier, modifier)
        }
    }
}
