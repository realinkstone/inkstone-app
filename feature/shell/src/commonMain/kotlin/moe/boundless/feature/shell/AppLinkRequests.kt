package moe.boundless.feature.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

/**
 * The links that reached the app before, or without, a view: a cold start from a link or a notification, a warm link, a
 * shortcut that carries one. The platform entry point calls [offer] with the text as it arrived (it never parses), and the
 * shell holder collects [pending] and takes them with [drain], in order (the Flutter `appLinks` listener and its wait for the
 * first frame, as a queue that survives until someone is there to read it).
 *
 * One instance for the app: the platform entry point and the shell holder get it from the graph.
 */
public class AppLinkRequests internal constructor(
    private val clock: Clock,
) {
    /** The app's mailbox, on the system clock. */
    public constructor() : this(Clock.System)

    private val waiting = MutableStateFlow<List<String>>(emptyList())
    private val lastAccepted = MutableStateFlow<Pair<String, Long>?>(null)

    /** The links not yet taken, oldest first. */
    public val pending: StateFlow<List<String>> get() = waiting

    /**
     * Queues a link. A blank text is dropped: there is nothing to open and nothing worth logging. The same text offered again
     * within a second is dropped too: iOS hands one universal link to both the URL and the activity handler.
     */
    public fun offer(text: String) {
        if (text.isBlank()) return
        val now = clock.now().toEpochMilliseconds()
        var duplicate = false
        lastAccepted.update { last ->
            duplicate = last != null && last.first == text && now - last.second in 0 until DUPLICATE_WINDOW_MILLIS
            if (duplicate) last else text to now
        }
        if (!duplicate) waiting.update { it + text }
    }

    /** Takes every queued link, oldest first, and clears the queue in one step. */
    public fun drain(): List<String> = waiting.getAndUpdate { emptyList() }

    private companion object {
        const val DUPLICATE_WINDOW_MILLIS = 1_000L
    }
}
