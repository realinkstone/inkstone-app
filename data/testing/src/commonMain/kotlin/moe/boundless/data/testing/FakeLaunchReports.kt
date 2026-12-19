package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.data.sources.install.LaunchReport
import moe.boundless.data.sources.install.LaunchReports

/** In-memory [LaunchReports]: a test sets [current] to what the launch update left, and reads [dismissals]. */
public class FakeLaunchReports(
    initial: LaunchReport? = null,
) : LaunchReports {
    private val state = MutableStateFlow(initial)

    /** What the Sources screen would show now. */
    public var current: LaunchReport?
        get() = state.value
        set(value) {
            state.value = value
        }

    /** How many times the reader dismissed the report. */
    public var dismissals: Int = 0
        private set

    override val report: Flow<LaunchReport?> = state

    override suspend fun dismiss() {
        dismissals += 1
        state.value = null
    }
}
