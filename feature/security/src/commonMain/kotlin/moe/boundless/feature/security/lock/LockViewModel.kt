package moe.boundless.feature.security.lock

import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.ScreenViewModel

/**
 * The overlay's window onto the process wide [AppLockGate]: Swift watches screen holders only, so this wraps the gate in one. It owns
 * nothing, closing it ends nothing.
 */
public class LockViewModel internal constructor(
    private val gate: AppLockGate,
) : ScreenViewModel<LockUiState, LockEvent>() {
    override val state: StateFlow<LockUiState> = gate.state

    override fun onEvent(event: LockEvent) {
        gate.onEvent(event)
    }
}
