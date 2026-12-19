package moe.boundless.desktop.resilience

import com.sun.jna.Library
import com.sun.jna.Native
import java.time.Instant

/**
 * When Windows last started, from the tick count the kernel keeps (it includes the time the PC slept). The crash marker uses it to
 * tell a run that was cut short by a power loss or a blue screen from one the app itself lost. Null when it cannot be read.
 */
internal object BootTime {
    private interface Kernel : Library {
        // The name is the one the native library exports, so it cannot follow the naming rule.
        @Suppress("ktlint:standard:function-naming")
        fun GetTickCount64(): Long
    }

    fun lastBoot(now: Instant = Instant.now()): Instant? =
        runCatching {
            if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
            now.minusMillis(Native.load("kernel32", Kernel::class.java).GetTickCount64())
        }.getOrNull()
}
