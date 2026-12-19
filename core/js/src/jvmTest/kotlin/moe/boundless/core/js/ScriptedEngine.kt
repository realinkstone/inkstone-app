package moe.boundless.core.js

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A [QuickJsEngine] that does what a test tells it to, and remembers where and how often it was used. */
internal class ScriptedEngine(
    private val onEvaluate: suspend (script: String, sourceName: String) -> Any? = { _, _ -> null },
    private val onClose: () -> Unit = {},
) : QuickJsEngine {
    val threads = CopyOnWriteArrayList<Thread>()
    val scripts = CopyOnWriteArrayList<String>()
    private val closeCount = AtomicInteger()
    private val closedLatch = CountDownLatch(1)

    val closes: Int get() = closeCount.get()

    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Any? {
        threads += Thread.currentThread()
        scripts += script
        return onEvaluate(script, sourceName)
    }

    override fun close() {
        closeCount.incrementAndGet()
        closedLatch.countDown()
        onClose()
    }

    /** Waits up to ten seconds for [close] to have been called. */
    fun awaitClosed(): Boolean = closedLatch.await(10, TimeUnit.SECONDS)
}
