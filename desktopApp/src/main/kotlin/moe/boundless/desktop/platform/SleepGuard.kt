package moe.boundless.desktop.platform

import com.sun.jna.Library
import com.sun.jna.Native
import java.util.concurrent.Executors

/**
 * Keeps the screen on while a comic is being read with Keep Screen On or an auto scroll running. Windows ties the request to the
 * thread that makes it, so one thread of its own makes every request and lives as long as the app. A Mac runs `caffeinate`, which
 * also ends by itself when this process does.
 */
internal object SleepGuard {
    private interface Kernel : Library {
        // The name is the one the native library exports, so it cannot follow the naming rule.
        @Suppress("ktlint:standard:function-naming")
        fun SetThreadExecutionState(flags: Int): Int
    }

    private val onWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")
    private val kernel: Kernel? by lazy { if (onWindows) runCatching { Native.load("kernel32", Kernel::class.java) }.getOrNull() else null }
    private val onMac = HostOs.current == HostOs.MacOs
    private var caffeinate: Process? = null
    private val worker = Executors.newSingleThreadExecutor { task -> Thread(task, "sleep-guard").apply { isDaemon = true } }

    /** Holds the display awake while [awake], and lets it sleep again when not. */
    fun hold(awake: Boolean) {
        if (onMac) worker.execute { holdMac(awake) }
        if (!onWindows) return
        worker.execute {
            runCatching { kernel?.SetThreadExecutionState(if (awake) CONTINUOUS or DISPLAY_REQUIRED else CONTINUOUS) }
        }
    }

    // Only the worker thread calls this.
    private fun holdMac(awake: Boolean) {
        if (!awake) {
            caffeinate?.destroy()
            caffeinate = null
        } else if (caffeinate?.isAlive != true) {
            val pid = ProcessHandle.current().pid().toString()
            caffeinate = runCatching { ProcessBuilder("/usr/bin/caffeinate", "-d", "-w", pid).start() }.getOrNull()
        }
    }

    private const val CONTINUOUS = 0x80000000.toInt()
    private const val DISPLAY_REQUIRED = 0x00000002
}
