package moe.boundless.desktop.webview

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Whether App Lock or its idle cover hides the app. A browser window of the host is another window of the PC that no cover reaches,
 * so when this turns true the host closes them and fails the runs that were waiting on them.
 */
internal object BrowserLock {
    private val hiders = ConcurrentHashMap.newKeySet<Any>()
    private val handlers = CopyOnWriteArrayList<() -> Unit>()

    val locked: Boolean get() = hiders.isNotEmpty()

    /** Says that the window [owner] is hidden by the lock, or no longer is. */
    fun set(
        owner: Any,
        hidden: Boolean,
    ) {
        val was = locked
        if (hidden) hiders.add(owner) else hiders.remove(owner)
        if (!was && locked) handlers.forEach { runCatching(it) }
    }

    /** Calls [handler] each time the app goes from open to hidden. Returns the call that stops listening. */
    fun onLock(handler: () -> Unit): () -> Unit {
        handlers += handler
        return { handlers -= handler }
    }
}

/** A run of the host that a lock ends: it closes its page and reports a failure to its caller. */
internal interface LockableRun {
    val isFinished: Boolean

    fun lock()
}
