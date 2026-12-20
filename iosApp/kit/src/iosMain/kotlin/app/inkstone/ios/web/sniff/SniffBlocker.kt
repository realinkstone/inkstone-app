package app.inkstone.ios.web.sniff

import app.inkstone.ios.web.onMain
import moe.boundless.core.webview.SniffGuards
import platform.WebKit.WKContentRuleList
import platform.WebKit.WKContentRuleListStore

/**
 * The ad and tracker hosts of [SniffGuards.ignoredHosts] as a WebKit content blocker, so a player page out of sight loads none of
 * them, as the Android sniffer answers them with nothing. It is compiled once per launch; when WebKit refuses it, pages simply load
 * them. Main queue only.
 */
internal object SniffBlocker {
    private const val IDENTIFIER = "inkstone.sniff.ads"

    private var compiled: WKContentRuleList? = null
    private var done = false
    private var waiting: List<(WKContentRuleList?) -> Unit>? = null

    /** Calls [block] with the blocker, or null when there is none, as soon as it is known. */
    fun whenReady(block: (WKContentRuleList?) -> Unit) {
        if (done) {
            block(compiled)
            return
        }
        val queued = waiting
        if (queued != null) {
            waiting = queued + block
            return
        }
        waiting = listOf(block)
        val store = WKContentRuleListStore.defaultStore()
        if (store == null) {
            finish(null)
            return
        }
        store.compileContentRuleListForIdentifier(IDENTIFIER, encodedContentRuleList = rules()) { list, _ -> onMain { finish(list) } }
    }

    private fun finish(list: WKContentRuleList?) {
        compiled = list
        done = true
        val queued = waiting.orEmpty()
        waiting = null
        queued.forEach { it(list) }
    }

    // One rule a host, since WebKit's patterns have no alternation: the host itself or any subdomain of it, by any web scheme.
    private fun rules(): String =
        SniffGuards.ignoredHosts.joinToString(",", "[", "]") { host ->
            val pattern = "^https?://([a-z0-9.-]+\\.)?" + host.replace(".", "\\.") + "[/:]"
            "{\"trigger\":{\"url-filter\":\"${pattern.replace("\\", "\\\\")}\"},\"action\":{\"type\":\"block\"}}"
        }
}
