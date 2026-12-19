package moe.boundless.kmp.webview.sniff

import android.webkit.JavascriptInterface
import moe.boundless.core.model.parseWebUrl

/**
 * What the page's scripts call to report a playlist they fetched that `shouldInterceptRequest` could not tell from a page: an answer
 * that starts with #EXTM3U (see [SniffScripts.documentStart]). The page can call it with anything, so only a web address of a sane
 * length passes; what the run makes of it is the same as for a request it saw itself.
 */
internal class SniffBridge(
    private val onPlaylist: (url: String, frame: String) -> Unit,
) {
    @JavascriptInterface
    fun playlist(
        url: String,
        frame: String,
    ) {
        if (url.length > MAX_LENGTH || frame.length > MAX_LENGTH) return
        if (parseWebUrl(url) == null) return
        onPlaylist(url, frame.takeIf { parseWebUrl(it) != null }.orEmpty())
    }

    private companion object {
        const val MAX_LENGTH = 4096
    }
}
