package moe.boundless.kmp.webview

import android.view.View
import android.webkit.JavascriptInterface
import moe.boundless.core.webview.ChallengePage
import org.json.JSONTokener

/** What the off screen web views share: the viewport, the one read of the page and the frame listener of the security check. */
internal object PageProbe {
    const val VIEWPORT_WIDTH_DP = 400
    const val VIEWPORT_HEIGHT_DP = 800

    /** One read of the page: only reads, never posts or clicks. */
    const val SNAPSHOT =
        "JSON.stringify({t: document.title || '', r: document.readyState, " +
            "l: document.documentElement ? document.documentElement.outerHTML.length : 0})"

    /** Forwards only the names Cloudflare's own challenge frame posts. It never posts, clicks or touches the frame. */
    const val LISTENER =
        "(function(){if(window.__bkProbe)return;window.__bkProbe=true;addEventListener('message',function(e){var d=e.data;" +
            "if(d&&d.source==='cloudflare-challenge'&&typeof d.event==='string'){try{BoundlessProbe.post(d.event);}catch(x){}}});})();"

    /** The name the probe bridge is added under. */
    const val PROBE = "BoundlessProbe"

    /** A normal phone sized viewport: a tiny or zero one is itself a signal that a bot is looking. */
    fun layOut(
        view: View,
        density: Float,
    ) {
        val width = (VIEWPORT_WIDTH_DP * density).toInt()
        val height = (VIEWPORT_HEIGHT_DP * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
    }

    /** What `evaluateJavascript` hands back is JSON text: a string comes quoted and escaped. */
    fun decode(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return (runCatching { JSONTokener(raw).nextValue() }.getOrNull() as? String)
    }

    /** What Cloudflare's frame posts, by name. The page can call it with anything, so only the allowed names pass. */
    class ProbeBridge(
        private val onEvent: (String) -> Unit,
    ) {
        @JavascriptInterface
        fun post(name: String) {
            if (name in ChallengePage.probeEvents) onEvent(name)
        }
    }
}
