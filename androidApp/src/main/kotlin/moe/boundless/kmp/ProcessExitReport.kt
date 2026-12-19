package moe.boundless.kmp

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.system.OsConstants
import androidx.annotation.RequiresApi
import moe.boundless.core.diagnostics.OsExit

/**
 * Why Android last ended this app. A crash inside a native library, an out of memory kill and a hang leave no line of their own (the
 * process is gone before it could write one), so the reader's report said nothing. Android keeps the reason for each recent exit; the
 * newest abnormal one since the last launch is handed to the crash watcher, which writes it with what the app was doing.
 */
internal object ProcessExitReport {
    fun latest(context: Context): OsExit? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val seen = prefs.getLong(KEY_LAST, 0L)
            val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXITS).filter { it.timestamp > seen }
            exits.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong(KEY_LAST, it).apply() }
            val exit = exits.filter { nameOf(it.reason) != null }.maxByOrNull { it.timestamp } ?: return null
            val extra = exits.count { nameOf(it.reason) != null } - 1
            OsExit(
                description =
                    buildString {
                        append(nameOf(exit.reason))
                        signalOf(exit)?.let { append(", signal ").append(it) }
                        if (exit.rss > 0) append(", ").append(exit.rss / KB_PER_MB).append(" MB in use")
                        if (!exit.description.isNullOrBlank()) append(" (").append(exit.description).append(")")
                        if (extra >
                            0
                        ) {
                            append("; ")
                                .append(extra)
                                .append(" other abnormal exit")
                                .append(
                                    if (extra ==
                                        1
                                    ) {
                                        ""
                                    } else {
                                        "s"
                                    },
                                ).append(" since the last launch")
                        }
                    },
                severe = exit.reason in SEVERE,
                detail = traceOf(exit),
            )
        } catch (_: Exception) {
            // A report that cannot be read is no reason to stop the app from starting.
            null
        }
    }

    /** The reasons a reader's report needs to hear about; a normal exit, the user's force stop and an update are not among them. */
    internal fun nameOf(reason: Int): String? =
        when (reason) {
            ApplicationExitInfo.REASON_CRASH -> "a crash (an exception nothing caught)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "a native crash (inside a system library, for example the PDF renderer)"
            ApplicationExitInfo.REASON_ANR -> "the app stopped responding (ANR)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "killed for low memory"
            ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "it failed to start"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "it used too many resources"
            else -> null
        }

    private val SEVERE =
        setOf(
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
        )

    @RequiresApi(Build.VERSION_CODES.R)
    private fun signalOf(exit: ApplicationExitInfo): String? {
        if (exit.reason != ApplicationExitInfo.REASON_SIGNALED && exit.reason != ApplicationExitInfo.REASON_CRASH_NATIVE) return null
        return when (exit.status) {
            OsConstants.SIGSEGV -> "SIGSEGV (invalid memory access)"
            OsConstants.SIGABRT -> "SIGABRT (aborted)"
            OsConstants.SIGKILL -> "SIGKILL (killed, usually for memory)"
            OsConstants.SIGBUS -> "SIGBUS"
            OsConstants.SIGFPE -> "SIGFPE"
            OsConstants.SIGILL -> "SIGILL"
            else -> exit.status.toString()
        }
    }

    // A hang's stack shows what the main thread was doing. A native crash's trace is a binary tombstone, not text, so it is left out.
    @RequiresApi(Build.VERSION_CODES.R)
    private fun traceOf(exit: ApplicationExitInfo): String? {
        if (exit.reason != ApplicationExitInfo.REASON_ANR) return null
        return runCatching {
            exit.traceInputStream?.bufferedReader()?.use { reader ->
                val text = CharArray(TRACE_CHARS)
                val read = reader.read(text)
                if (read <= 0) null else "Hang trace:\n" + String(text, 0, read)
            }
        }.getOrNull()
    }

    private const val PREFS = "process_exit_report"
    private const val KEY_LAST = "last_seen"
    private const val MAX_EXITS = 8
    private const val KB_PER_MB = 1024L
    private const val TRACE_CHARS = 3000
}
