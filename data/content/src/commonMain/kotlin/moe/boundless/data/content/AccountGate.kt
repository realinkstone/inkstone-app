package moe.boundless.data.content

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the reader is signed in. The account slice supplies the real answer; until then [SignedOutAccountGate] is bound,
 * which is what the Flutter app is on a fresh install, so the mature floor of the content rules holds from the first run.
 */
public interface AccountGate {
    /** Whether the reader is signed in, now and after every change. */
    public val signedIn: StateFlow<Boolean>
}

/** Nobody is signed in. Bound until the account slice rebinds [AccountGate]. */
public object SignedOutAccountGate : AccountGate {
    override val signedIn: StateFlow<Boolean> = MutableStateFlow(false)
}
