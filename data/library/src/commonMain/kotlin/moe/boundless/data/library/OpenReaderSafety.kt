package moe.boundless.data.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.boundless.core.model.security.TitleSafety

/**
 * What the readers that are open hold, so a screen that guards the window (the Android screenshot policy "Mature and Incognito") can
 * tell that a Mature or Unrestricted title is on screen. A reader holds its title's safety from open to close. Called from the main thread.
 */
public interface OpenReaderSafety {
    /** The strictest safety held by an open reader, or null when none is open. */
    public val strictest: StateFlow<TitleSafety?>

    /** Holds [safety] until [release]. */
    public fun hold(safety: TitleSafety): SafetyHold

    /** Ends [hold]. */
    public fun release(hold: SafetyHold)
}

/** A hold on [OpenReaderSafety] for one open reader. */
public class SafetyHold(
    public val safety: TitleSafety,
)

/** [OpenReaderSafety] in memory. */
public class MemoryOpenReaderSafety : OpenReaderSafety {
    private val holds = ArrayList<SafetyHold>()
    private val mutableStrictest = MutableStateFlow<TitleSafety?>(null)
    override val strictest: StateFlow<TitleSafety?> = mutableStrictest.asStateFlow()

    override fun hold(safety: TitleSafety): SafetyHold {
        val hold = SafetyHold(safety)
        holds += hold
        publish()
        return hold
    }

    override fun release(hold: SafetyHold) {
        if (holds.remove(hold)) publish()
    }

    private fun publish() {
        mutableStrictest.value = holds.maxByOrNull { it.safety.ordinal }?.safety
    }
}
