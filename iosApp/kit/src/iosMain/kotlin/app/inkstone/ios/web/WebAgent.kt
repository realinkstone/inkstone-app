@file:OptIn(ExperimentalForeignApi::class)

package app.inkstone.ios.web

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSThread
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIDevice
import platform.WebKit.WKWebView
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_group_create
import platform.darwin.dispatch_group_enter
import platform.darwin.dispatch_group_leave
import platform.darwin.dispatch_group_wait
import platform.darwin.dispatch_time
import kotlin.concurrent.Volatile

/**
 * The user agent WKWebView really sends, read once from `navigator.userAgent` of a web view and kept. It is saved with the system
 * version, so after the first launch it is known before any web view starts; it is read again after a system update.
 */
internal object WebAgent {
    private const val KEY_AGENT = "inkstone.web.agent"
    private const val KEY_SYSTEM = "inkstone.web.agent.system"
    private const val WAIT_NANOS = 3_000_000_000L

    private val ready = dispatch_group_create()

    @Volatile
    private var known: String? = null

    @Volatile
    private var started = false

    // Kept until it answered, since nothing else holds it.
    private var reader: WKWebView? = null

    /**
     * The agent. Off the main queue it waits a moment for the first reading. Before that reading exists on a first launch it is
     * the saved one, or the agent WebKit builds from this device and system, which the reading then replaces.
     */
    val value: String
        get() {
            known?.let { return it }
            if (!NSThread.isMainThread && started) dispatch_group_wait(ready, dispatch_time(DISPATCH_TIME_NOW, WAIT_NANOS))
            return known ?: saved() ?: built()
        }

    /** Reads the agent from a web view, once. Call early; it works on the main queue whatever thread calls it. */
    fun prime() {
        if (started) return
        started = true
        dispatch_group_enter(ready)
        onMain {
            val view = WKWebView()
            reader = view
            view.evaluateJavaScript("navigator.userAgent") { result, _ ->
                val agent = (result as? String)?.takeIf { it.isNotBlank() }
                if (agent != null) {
                    known = agent
                    val defaults = NSUserDefaults.standardUserDefaults
                    defaults.setObject(agent, forKey = KEY_AGENT)
                    defaults.setObject(UIDevice.currentDevice.systemVersion, forKey = KEY_SYSTEM)
                }
                reader = null
                dispatch_group_leave(ready)
            }
        }
    }

    /** True for the agent built before the first reading: a web view then keeps its own agent instead of taking that one. */
    fun isFallback(agent: String): Boolean = agent == built()

    private fun saved(): String? {
        val defaults = NSUserDefaults.standardUserDefaults
        if (defaults.stringForKey(KEY_SYSTEM) != UIDevice.currentDevice.systemVersion) return null
        return defaults.stringForKey(KEY_AGENT)?.takeIf { it.isNotBlank() }
    }

    // The form WKWebView's agent takes on iOS, for the moments before the first reading on a fresh install.
    private fun built(): String {
        val device = UIDevice.currentDevice
        val model = if (device.model.contains("iPad")) "iPad" else "iPhone"
        val system = device.systemVersion.replace('.', '_')
        val os = if (model == "iPad") "OS $system" else "iPhone OS $system"
        return "Mozilla/5.0 ($model; CPU $os like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148"
    }
}
