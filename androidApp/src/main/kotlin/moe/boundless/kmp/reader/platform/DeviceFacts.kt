package moe.boundless.kmp.reader.platform

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.kmp.ui.adaptive.WindowWidthClass

/** What the device can say about itself that decides the reader's tier and layout, as plain values so the rules are pure. */
internal data class DeviceFacts(
    /** Total RAM the system reports, or null where it does not say. */
    val totalMemoryBytes: Long?,
    /** The system's own low RAM flag. */
    val lowRamDevice: Boolean,
    /** Battery Saver is on. */
    val batterySaver: Boolean,
    val screenWidthDp: Int,
    val screenHeightDp: Int,
)

/** The decisions made from [DeviceFacts]. */
internal object DeviceRules {
    /**
     * Below this much reported memory a phone counts as short of it (the Flutter `lightBelowBytes`). The system reports a little
     * under what the box says: about 2.8 GB for a 3 GB phone and 3.7 GB for a 4 GB one, so 3 GB phones are Light and 4 GB are not.
     */
    const val LIGHT_BELOW_BYTES: Long = 3200L * 1024 * 1024

    /** The first window height in dp that counts as a tablet height (Material medium), so a phone in landscape is not large. */
    const val LARGE_MIN_HEIGHT_DP: Int = 480

    /** Light for a phone short of memory or in Battery Saver, Standard otherwise. Core count is deliberately not used. */
    fun tier(facts: DeviceFacts): PerformanceTier {
        val memory = facts.totalMemoryBytes
        val short = facts.lowRamDevice || (memory != null && memory < LIGHT_BELOW_BYTES)
        return if (short || facts.batterySaver) PerformanceTier.Light else PerformanceTier.Standard
    }

    /** A tablet, an unfolded foldable or a Mac sized window: at least medium wide and tall enough that it is not a phone turned. */
    fun isLargeWindow(facts: DeviceFacts): Boolean =
        WindowWidthClass.fromWidthDp(facts.screenWidthDp) != WindowWidthClass.Compact && facts.screenHeightDp >= LARGE_MIN_HEIGHT_DP
}

/** Reads the facts from the framework on each call, except the total memory, which cannot change. */
internal class AndroidDeviceFacts(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)
    private val power = appContext.getSystemService(PowerManager::class.java)
    private val totalMemory: Long? by lazy {
        val info = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(info)
        info.totalMem.takeIf { it > 0 }
    }

    /** The facts now. A missing service reads as nothing special. */
    fun read(): DeviceFacts {
        val configuration = appContext.resources.configuration
        return DeviceFacts(
            totalMemoryBytes = totalMemory,
            lowRamDevice = activityManager?.isLowRamDevice == true,
            batterySaver = power?.isPowerSaveMode == true,
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp,
        )
    }
}
