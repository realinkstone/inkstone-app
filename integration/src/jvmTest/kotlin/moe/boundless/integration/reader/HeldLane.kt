package moe.boundless.integration.reader

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.DispatcherProvider
import org.koin.core.module.Module
import org.koin.dsl.module
import kotlin.coroutines.CoroutineContext

/**
 * The default dispatcher of the app with a gate a test can close. While it is closed nothing starts: work is kept in the order it
 * was given and runs when the gate opens. A reader's lane is one thread of this dispatcher, so a test can queue the stop of a screen
 * and the clearing of its entry together and have them reach the lane in that order, which real time would only do some of the
 * time. The JVM database driver of the tests begins its transactions deferred and cannot wait for a second writer the way the
 * Android and Apple drivers do, so two writes that overlap fail with a locked database there and nowhere else. A closed gate takes
 * the overlap out of a test that is about the order of two writes.
 */
internal class HeldLane(
    private val delegate: CoroutineDispatcher = Dispatchers.Default,
) : CoroutineDispatcher() {
    private val lock = Any()
    private var held = false
    private val kept = ArrayList<Pair<CoroutineContext, Runnable>>()

    /** The app's dispatchers with this one as the default, as a module for [readerTest]. */
    val module: Module =
        module {
            single<DispatcherProvider> {
                object : DispatcherProvider {
                    override val io: CoroutineDispatcher = DefaultDispatcherProvider.io
                    override val default: CoroutineDispatcher = this@HeldLane
                    override val main: CoroutineDispatcher = DefaultDispatcherProvider.main
                }
            }
        }

    /** Closes the gate. Work that is running goes on; work that has not started waits. */
    fun hold() {
        synchronized(lock) { held = true }
    }

    /** Opens the gate and starts what waited, in the order it was given. */
    fun release() {
        val ready =
            synchronized(lock) {
                held = false
                kept.toList().also { kept.clear() }
            }
        ready.forEach { (context, block) -> delegate.dispatch(context, block) }
    }

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        val keep =
            synchronized(lock) {
                if (held) kept += context to block
                held
            }
        if (!keep) delegate.dispatch(context, block)
    }
}
