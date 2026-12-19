package moe.boundless.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * A title to look up on the Search tab, left by a page that wants it searched across the reader's sources. The shell opens the
 * tab and the Search holder takes the text with [take] and runs it. One instance for the app.
 */
public class SearchHandoff {
    private val waiting = MutableStateFlow<String?>(null)

    /** The text waiting to be searched, or null. */
    public val pending: StateFlow<String?> get() = waiting

    /** Leaves [text] for the Search tab. Blank text is dropped. */
    public fun request(text: String) {
        if (text.isBlank()) return
        waiting.value = text
    }

    /** Takes the waiting text and clears it, or returns null when there is none. */
    public fun take(): String? = waiting.getAndUpdate { null }
}
