package moe.boundless.integration

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val POLL = 10.milliseconds

/**
 * Waits until [check] holds, for something that is not a screen state, such as the spans a tracer has seen. Fails the test
 * with [what] when it still does not hold after [timeout].
 */
internal suspend fun eventually(
    what: String,
    timeout: Duration = 10.seconds,
    check: suspend () -> Boolean,
) {
    val held = withTimeoutOrNull(timeout) { while (!check()) delay(POLL) } != null
    if (!held) fail("Waited $timeout for $what")
}
