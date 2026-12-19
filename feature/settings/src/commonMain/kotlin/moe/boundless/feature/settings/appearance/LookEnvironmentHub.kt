package moe.boundless.feature.settings.appearance

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform

/**
 * The one object each platform feeds with what its OS says (dark mode, power state, glass support, the system accent), so
 * Swift and Compose both only call [update] and the look service reads [environment]. It keeps the latest value and nothing else.
 */
public class LookEnvironmentHub(
    initial: LookEnvironment = LookEnvironment(platform = LookPlatform.Android),
) {
    private val state = MutableStateFlow(initial)

    /** The environment now and after every change. */
    public val environment: StateFlow<LookEnvironment> = state.asStateFlow()

    /** Replaces the environment with [environment]. An equal value does not wake anyone. */
    public fun update(environment: LookEnvironment) {
        state.value = environment
    }

    // The service learns its platform before the OS feeder has said anything, and a screen asks for it in that gap.
    internal fun adopt(platform: LookPlatform) {
        state.update { if (it.platform == platform) it else it.copy(platform = platform) }
    }
}
