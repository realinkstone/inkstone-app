package moe.boundless.core.js

import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val SCRIPT_STACK_BYTES = 4L * 1024 * 1024
private const val IDLE_SECONDS = 10L

/**
 * A dispatcher for one runtime whose single thread has a 4 MB stack.
 *
 * QuickJS trusts its stack limit, and its default limit of 1 MB equals the stack of an ordinary pool thread. A script
 * that recurses deeply would then run off the end of the thread and kill the process, where a thread with room to spare
 * turns it into a script error. Every evaluation of a runtime, and every promise job it runs, happens on this thread.
 *
 * The pool keeps no core thread, so an idle runtime holds none: the thread ends after [IDLE_SECONDS] and the next
 * evaluation starts another. QuickJS refreshes its stack position on each evaluation, so a new thread is safe. Nothing
 * needs shutting down.
 */
internal fun newScriptDispatcher(): ExecutorCoroutineDispatcher {
    val threads =
        ThreadFactory { task ->
            Thread(null, task, "boundless-js", SCRIPT_STACK_BYTES).apply { isDaemon = true }
        }
    return ThreadPoolExecutor(0, 1, IDLE_SECONDS, TimeUnit.SECONDS, LinkedBlockingQueue(), threads).asCoroutineDispatcher()
}
