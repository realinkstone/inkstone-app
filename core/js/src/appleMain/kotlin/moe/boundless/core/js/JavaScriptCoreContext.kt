@file:OptIn(ExperimentalForeignApi::class)

package moe.boundless.core.js

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import platform.JavaScriptCore.JSContextGroupCreate
import platform.JavaScriptCore.JSContextGroupRef
import platform.JavaScriptCore.JSContextGroupRelease
import platform.JavaScriptCore.JSEvaluateScript
import platform.JavaScriptCore.JSGlobalContextCreateInGroup
import platform.JavaScriptCore.JSGlobalContextRef
import platform.JavaScriptCore.JSGlobalContextRelease
import platform.JavaScriptCore.JSObjectGetProperty
import platform.JavaScriptCore.JSStringRelease
import platform.JavaScriptCore.JSValueIsNull
import platform.JavaScriptCore.JSValueIsObject
import platform.JavaScriptCore.JSValueIsString
import platform.JavaScriptCore.JSValueIsUndefined
import platform.JavaScriptCore.JSValueRef
import platform.JavaScriptCore.JSValueRefVar
import platform.JavaScriptCore.JSValueToObject
import platform.JavaScriptCore.JSValueToStringCopy

private const val NOT_STARTED = "The JavaScript engine could not start."
private const val CLOSED = "The JavaScript runtime is closed."
private const val UNREADABLE = "The script could not be read."
private const val NO_JOBS = "The JavaScript engine does not run promise jobs."
private const val DEFAULT_FAILURE = "The script failed."

// Both scripts below leave nothing behind: the probe deletes its global, the drain only queues and runs an empty job.
private const val PROBE_SETUP = "globalThis.__boundlessJobs = 0; Promise.resolve().then(function () { globalThis.__boundlessJobs = 1 }); 0"
private const val PROBE_READ = "globalThis.__boundlessJobs"
private const val PROBE_CLEANUP = "delete globalThis.__boundlessJobs"
private const val DRAIN = "Promise.resolve().then(function () {}); 0"

private fun failure(message: String): Outcome.Failure = Outcome.Failure(AppError.Source(message))

/**
 * One JavaScriptCore context in a context group of its own, so it has a heap and a garbage collector of its own too.
 * Not thread safe: the runtime that owns it calls it one evaluation at a time, from any thread.
 *
 * Every JSString this class creates or copies out of a value is released before the call returns.
 */
internal class JavaScriptCoreContext private constructor(
    private var group: JSContextGroupRef?,
    private var live: JSGlobalContextRef?,
) : ScriptContext {
    // Promise jobs run when JavaScriptCore releases its API lock, which is the end of an evaluation. If a probe at open
    // time finds they do not, each evaluation is followed by an empty one that does the draining.
    private var drainsAfterEvaluate = false

    override fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        val context = live ?: return failure(CLOSED)
        val outcome = evaluateIn(context, script, sourceName)
        if (drainsAfterEvaluate) evaluateIn(context, DRAIN, "drain.js")
        return outcome
    }

    override fun release() {
        val context = live
        live = null
        if (context != null) JSGlobalContextRelease(context)
        val owner = group
        group = null
        if (owner != null) JSContextGroupRelease(owner)
    }

    private fun evaluateIn(
        context: JSGlobalContextRef,
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        val source = newJsString(script) ?: return failure(UNREADABLE)
        val label = newJsString(sourceName)
        try {
            return memScoped {
                val thrown = alloc<JSValueRefVar>()
                thrown.value = null
                val value = JSEvaluateScript(context, source, null, label, 1, thrown.ptr)
                val error = thrown.value
                if (error != null) failure(describe(context, error)) else textOf(context, value)
            }
        } finally {
            releaseJsString(source)
            releaseJsString(label)
        }
    }

    // undefined and null are null, anything else is its JavaScript string form, so a number reads as JavaScript prints it.
    private fun textOf(
        context: JSGlobalContextRef,
        value: JSValueRef?,
    ): Outcome<String?> {
        if (value == null || JSValueIsUndefined(context, value) || JSValueIsNull(context, value)) return Outcome.Success(null)
        return memScoped {
            val thrown = alloc<JSValueRefVar>()
            thrown.value = null
            val copy = JSValueToStringCopy(context, value, thrown.ptr)
            if (copy == null) {
                val error = thrown.value
                failure(if (error != null) describe(context, error) else UNREADABLE)
            } else {
                try {
                    Outcome.Success<String?>(readJsString(copy))
                } finally {
                    JSStringRelease(copy)
                }
            }
        }
    }

    // What was thrown as text, then its stack when it has one. An Error reads "Name: message", anything else as itself.
    private fun describe(
        context: JSGlobalContextRef,
        thrown: JSValueRef,
    ): String {
        val summary = stringify(context, thrown)?.takeIf { it.isNotBlank() } ?: DEFAULT_FAILURE
        val stack = stackOf(context, thrown)
        return if (stack.isNullOrBlank()) summary else "$summary\n$stack"
    }

    private fun stringify(
        context: JSGlobalContextRef,
        value: JSValueRef,
    ): String? {
        val copy = JSValueToStringCopy(context, value, null) ?: return null
        try {
            return readJsString(copy)
        } finally {
            JSStringRelease(copy)
        }
    }

    private fun stackOf(
        context: JSGlobalContextRef,
        thrown: JSValueRef,
    ): String? {
        if (!JSValueIsObject(context, thrown)) return null
        val error = JSValueToObject(context, thrown, null) ?: return null
        val key = newJsString("stack") ?: return null
        try {
            val stack = JSObjectGetProperty(context, error, key, null) ?: return null
            return if (JSValueIsString(context, stack)) stringify(context, stack) else null
        } finally {
            releaseJsString(key)
        }
    }

    private fun textOfScript(script: String): String? {
        val context = live ?: return null
        val outcome = evaluateIn(context, script, "probe.js")
        return if (outcome is Outcome.Success) outcome.value else null
    }

    // Risk 1 of the design: the contract needs jobs to have run when evaluate returns, and only this engine can say.
    private fun promiseJobsProblem(): String? {
        textOfScript(PROBE_SETUP)
        if (textOfScript(PROBE_READ) != "1") {
            drainsAfterEvaluate = true
            textOfScript(DRAIN)
        }
        val runs = textOfScript(PROBE_READ) == "1"
        textOfScript(PROBE_CLEANUP)
        return if (runs) null else NO_JOBS
    }

    companion object {
        /** A new context, checked to run promise jobs, or the reason it could not be made. */
        fun open(): Outcome<JavaScriptCoreContext> {
            val group = JSContextGroupCreate() ?: return failure(NOT_STARTED)
            val context = JSGlobalContextCreateInGroup(group, null)
            if (context == null) {
                JSContextGroupRelease(group)
                return failure(NOT_STARTED)
            }
            val opened = JavaScriptCoreContext(group, context)
            val problem = opened.promiseJobsProblem()
            if (problem != null) {
                opened.release()
                return failure(problem)
            }
            return Outcome.Success(opened)
        }
    }
}
