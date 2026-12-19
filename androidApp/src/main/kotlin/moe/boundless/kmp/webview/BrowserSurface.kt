package moe.boundless.kmp.webview

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.webkit.WebView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What a shown browser is for, which decides its title and buttons. */
internal enum class BrowserKind {
    /** A security check the reader finishes. It closes by itself when the check clears. */
    Check,

    /** A page the reader looks at, with a Done button. */
    Page,

    /** A site's login page, with a Done button that reads the cookies. */
    Login,
}

/** One browser for the reader: a web view the host already owns, and how it ends. */
internal class BrowserSession(
    val kind: BrowserKind,
    val host: String,
    val webView: WebView,
    /** A line under the bar, such as the login host's "No login found yet". */
    val hint: StateFlow<String?>,
    val onDone: () -> Unit,
    val onClose: () -> Unit,
)

/**
 * The browsers waiting to be shown to the reader, and whether the app is on screen. The host puts a session in, the overlay in the
 * activity draws the first one full screen, and the host takes it out when it ends. The host owns each web view; the overlay only
 * borrows it, so a hidden check that needs a person moves into the overlay with its page and its progress intact.
 */
internal class BrowserSurface(
    application: Application,
) {
    private var queue = emptyList<BrowserSession>()
    private val front = MutableStateFlow<BrowserSession?>(null)
    private var started = 0

    /** The browser being shown, or null. */
    val current: StateFlow<BrowserSession?> = front.asStateFlow()

    /** True while an activity of the app is started, which is when a browser can be put in front of the reader. */
    val visible: Boolean get() = started > 0

    init {
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    started++
                }

                override fun onActivityStopped(activity: Activity) {
                    started = maxOf(0, started - 1)
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    /** Queues [session]. Call on the main thread. */
    fun show(session: BrowserSession) {
        queue = queue + session
        front.value = queue.firstOrNull()
    }

    /** Takes [session] away, whether it is showing or waiting. Call on the main thread. */
    fun hide(session: BrowserSession) {
        queue = queue - session
        front.value = queue.firstOrNull()
    }
}
