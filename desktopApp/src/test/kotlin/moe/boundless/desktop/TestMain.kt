package moe.boundless.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * Stands the default pool in for the UI thread. A test before this one can still have a coroutine finishing on another thread, and
 * the test dispatcher then refuses the change ("Dispatchers.Main is used concurrently with setting it"). That clash lasts a few
 * microseconds, so the change is tried again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal object TestMain {
    private const val TRIES = 100
    private const val WAIT_MILLIS = 20L

    fun set() = retry { Dispatchers.setMain(Dispatchers.Default) }

    fun reset() = retry { Dispatchers.resetMain() }

    private fun retry(change: () -> Unit) {
        repeat(TRIES - 1) {
            if (runCatching(change).isSuccess) return
            Thread.sleep(WAIT_MILLIS)
        }
        change()
    }
}
