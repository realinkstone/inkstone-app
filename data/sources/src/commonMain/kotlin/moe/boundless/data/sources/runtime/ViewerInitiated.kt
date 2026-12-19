package moe.boundless.data.sources.runtime

import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.CoroutineContext

/**
 * Marks a source call as one the viewer started: opening a title, pressing play. Run the call inside
 * `withContext(ViewerInitiated) { ... }`. A security check that call meets may then put the browser in front of the viewer on
 * the first attempt, whatever Open the Browser for Me says, instead of failing after a silent one. Calls nobody is waiting on
 * (library updates, prefetch, covers) must not carry it.
 *
 * The mark covers the requests the source makes while the call runs. A source's calls interleave, so another call of the same
 * source running at that moment shares it; that is the same site the viewer is waiting on.
 */
public object ViewerInitiated : CoroutineContext.Element {
    override val key: CoroutineContext.Key<*> get() = Key

    /** The key to look the mark up with: `coroutineContext[ViewerInitiated.Key]`. */
    public object Key : CoroutineContext.Key<ViewerInitiated>
}

/**
 * Cancels the [ViewerInitiated] mark for everything inside it, including the mark `videos` and `openEmbed` add on their own. For a
 * run nobody waits on (the debug device sweep), so a security check is reported as a failure and never put in front of anyone.
 */
public object ViewerSuppressed : CoroutineContext.Element {
    override val key: CoroutineContext.Key<*> get() = Key

    /** The key to look the suppression up with. */
    public object Key : CoroutineContext.Key<ViewerSuppressed>
}

/** Whether the calling coroutine was marked with [ViewerInitiated] and not with [ViewerSuppressed]. */
internal suspend fun isViewerStarted(): Boolean {
    val context = currentCoroutineContext()
    return context[ViewerInitiated.Key] != null && context[ViewerSuppressed.Key] == null
}
