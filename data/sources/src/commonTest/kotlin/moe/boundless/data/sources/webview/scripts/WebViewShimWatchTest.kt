package moe.boundless.data.sources.webview.scripts

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebViewShimWatchTest {
    @Test
    fun `watch fetch ignores the requests recorded before the call`() {
        assertFalse(WebViewShim.SOURCE.contains("getEntriesByType"))
        assertTrue(WebViewShim.SOURCE.contains("observer.observe"))
    }
}
