package moe.boundless.ui.mint

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlin.time.TimeSource

/**
 * Tells a double tap from a single one without ever holding a tap back: [tap] answers at once, and a second tap on the same key within
 * [windowMs] of the first is the double tap. The tap that completes a double tap starts nothing, so a third tap counts as a first.
 */
public class MintDoubleTap(
    private val windowMs: Long = WINDOW_MS,
    private val now: () -> Long = monotonicMillis(),
) {
    private var lastKey: String? = null
    private var lastAt = 0L

    /** Records a tap on [key] and says whether it is the second of a double tap. */
    public fun tap(key: String): Boolean {
        val at = now()
        val double = key == lastKey && at - lastAt in 0..windowMs
        lastKey = if (double) null else key
        lastAt = at
        return double
    }

    public companion object {
        /** The longest gap between the two taps of a double tap, in milliseconds. */
        public const val WINDOW_MS: Long = 300

        private fun monotonicMillis(): () -> Long {
            val origin = TimeSource.Monotonic.markNow()
            return { origin.elapsedNow().inWholeMilliseconds }
        }
    }
}

/** A tap handler for a bar: [onSelect] gets the key of each tap at once, and whether it is the second tap of a double tap. */
@Composable
public fun rememberDoubleTapSelect(onSelect: (key: String, double: Boolean) -> Unit): (String) -> Unit {
    val tracker = remember { MintDoubleTap() }
    val latest = rememberUpdatedState(onSelect)
    return remember(tracker) { { key -> latest.value(key, tracker.tap(key)) } }
}
