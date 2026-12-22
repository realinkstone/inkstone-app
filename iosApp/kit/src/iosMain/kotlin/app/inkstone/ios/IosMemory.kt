@file:OptIn(ExperimentalForeignApi::class)

package app.inkstone.ios

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.boundless.core.common.Breadcrumbs
import platform.darwin.TASK_VM_INFO
import platform.darwin.TASK_VM_INFO_COUNT
import platform.darwin.mach_task_self_
import platform.darwin.task_info
import platform.darwin.task_vm_info

/**
 * Notes in the trail how much memory the app holds, so an end with no reason says whether memory was the cause. A note is made
 * each time the amount first passes a level, and whenever [note] is called.
 */
internal object IosMemory {
    private val levels = longArrayOf(750, 1000, 1500, 2000, 2500, 3000, 4000, 5000)
    private var reached = 0
    private var watching = false

    /** The app's memory as iOS counts it against the app's limit, in MB, or -1 when it cannot be read. */
    fun footprintMb(): Long =
        memScoped {
            val info = alloc<task_vm_info>()
            val count = alloc<UIntVar>()
            count.value = TASK_VM_INFO_COUNT
            val status = task_info(mach_task_self_, TASK_VM_INFO.toUInt(), info.ptr.reinterpret<IntVar>(), count.ptr)
            if (status == 0) info.phys_footprint.toLong() / BYTES_PER_MB else -1L
        }

    fun note(what: String) {
        Breadcrumbs.note("$what: ${footprintMb()} MB in use")
    }

    /** Looks every few seconds. [onHigh] hears when the amount passes [HIGH_MB], to let go of what can be loaded again. */
    fun watch(
        scope: CoroutineScope,
        onHigh: () -> Unit,
    ) {
        if (watching) return
        watching = true
        scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(SAMPLE_MS)
                val now = footprintMb()
                val passed = levels.count { now >= it }
                if (passed > reached) {
                    Breadcrumbs.note("Memory in use passed ${levels[passed - 1]} MB ($now MB)")
                    if (levels[passed - 1] >= HIGH_MB) onHigh()
                }
                // Well below a level again, so a later climb past it is noted again.
                if (passed > reached || passed + 1 < reached) reached = passed
            }
        }
    }

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val SAMPLE_MS = 10_000L
    private const val HIGH_MB = 2000L
}
