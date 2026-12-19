package moe.boundless.desktop.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.desktop.platform.SystemTheme
import moe.boundless.desktop.platform.toEnvironment
import moe.boundless.feature.settings.appearance.LookEnvironmentHub
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Tells the look service what Windows says, now and whenever it changes. The registry has a change notification, but a poll every
 * few seconds is cheap (three small reads), cannot miss a change and needs no native thread. [hub] ignores an equal value, so
 * nothing recomposes unless the answer changed.
 */
internal class LookEnvironmentFeeder(
    private val hub: LookEnvironmentHub,
    private val theme: SystemTheme,
    private val interval: Duration = 3.seconds,
) {
    /** Feeds the hub once at once, then on every [interval] until [scope] ends. */
    fun start(scope: CoroutineScope): Job {
        publish()
        return scope.launch {
            while (true) {
                delay(interval)
                publish()
            }
        }
    }

    private fun publish() {
        hub.update(theme.toEnvironment())
    }
}
