@file:OptIn(ExperimentalForeignApi::class)

package app.inkstone.ios

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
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
import platform.darwin.vm_region_recurse_64

/**
 * Notes in the trail how much memory the app holds, so an end with no reason says whether memory was the cause. Two things can run
 * out: the memory iOS counts against the app, and the addresses the app may use. With no addresses left every allocation fails while
 * there is still memory to spare. A note is made each time either passes a level, and whenever [note] is called.
 */
internal object IosMemory {
    private val levels = longArrayOf(750, 1000, 1500, 2000, 2500, 3000, 4000, 5000)
    private val roomLevels = longArrayOf(2000, 1000, 500, 250)
    private var reached = 0
    private var roomReached = 0
    private var mappedNoted = 0L
    private var watching = false

    /** The app's memory as iOS counts it against the app's limit, in MB, or -1 when it cannot be read. */
    fun footprintMb(): Long = taskInfo()?.footprintMb ?: -1L

    fun note(what: String) {
        Breadcrumbs.note("$what: ${footprintMb()} MB in use. ${addressSpace() ?: ""}")
    }

    /**
     * Looks every few seconds. [onHigh] hears when the memory passes [HIGH_MB] or the largest free stretch of addresses falls to
     * [LOW_ROOM_MB], to let go of what can be loaded again.
     */
    fun watch(
        scope: CoroutineScope,
        onHigh: () -> Unit,
    ) {
        if (watching) return
        watching = true
        scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(SAMPLE_MS)
                val memoryHigh = lookAtMemory()
                val roomLow = lookAtRoom()
                if (memoryHigh || roomLow) onHigh()
            }
        }
    }

    // True when the memory in use has just passed a level that calls for letting go.
    private fun lookAtMemory(): Boolean {
        val now = footprintMb()
        val passed = levels.count { now >= it }
        val rose = passed > reached
        if (rose) note("Memory in use passed ${levels[passed - 1]} MB")
        // Well below a level again, so a later climb past it is noted again.
        if (rose || passed + 1 < reached) reached = passed
        return rose && levels[passed - 1] >= HIGH_MB
    }

    // True when the largest free stretch of addresses has just fallen past a level that calls for letting go.
    private fun lookAtRoom(): Boolean {
        val space = addressSpace() ?: return false
        val passed = roomLevels.count { space.largestGapMb <= it }
        val fell = passed > roomReached
        val grew = space.mappedMb >= mappedNoted + MAPPED_STEP_MB
        if (fell || grew) {
            mappedNoted = space.mappedMb
            Breadcrumbs.note("${footprintMb()} MB in use. $space")
        }
        if (fell || passed + 1 < roomReached) roomReached = passed
        return fell && roomLevels[passed - 1] <= LOW_ROOM_MB
    }

    private class TaskInfo(
        val footprintMb: Long,
        val addressEnd: ULong,
    )

    private fun taskInfo(): TaskInfo? =
        memScoped {
            val info = alloc<task_vm_info>()
            val count = alloc<UIntVar>()
            count.value = TASK_VM_INFO_COUNT
            val status = task_info(mach_task_self_, TASK_VM_INFO.toUInt(), info.ptr.reinterpret<IntVar>(), count.ptr)
            if (status == 0) TaskInfo(info.phys_footprint.toLong() / BYTES_PER_MB, info.max_address) else null
        }

    /** What fills the app's addresses, in MB. [largest] names the biggest holders. */
    private class AddressSpace(
        val mappedMb: Long,
        val freeMb: Long,
        val largestGapMb: Long,
        val largest: List<Pair<String, Long>>,
    ) {
        override fun toString(): String =
            "Addresses: $mappedMb MB used, $freeMb free, $largestGapMb in one piece. " + largest.joinToString { (name, mb) -> "$name $mb" }
    }

    // Walks the list of everything mapped into the app. A few thousand short calls, so it stays off the main thread.
    private fun addressSpace(): AddressSpace? {
        val end = taskInfo()?.addressEnd ?: return null
        val byName = HashMap<String, Long>()
        var mapped = 0L
        var largestGap = 0L
        var free = 0L
        var last = FIRST_ADDRESS
        memScoped {
            val address = alloc<ULongVar>()
            val size = alloc<ULongVar>()
            val depth = alloc<UIntVar>()
            val count = alloc<UIntVar>()
            val info = allocArray<IntVar>(REGION_WORDS)
            address.value = FIRST_ADDRESS
            while (true) {
                depth.value = 0u
                count.value = REGION_WORDS.toUInt()
                val status = vm_region_recurse_64(mach_task_self_, address.ptr, size.ptr, depth.ptr, info, count.ptr)
                if (status != 0 || address.value >= end || size.value == 0uL) break
                if (address.value > last) {
                    val gap = (address.value - last).toLong()
                    largestGap = maxOf(largestGap, gap)
                    free += gap
                }
                val bytes = size.value.toLong()
                last = address.value + size.value
                address.value = last
                // The hundreds of GB set aside for the graphics chip and the system's libraries are the same for every app.
                if (bytes >= SYSTEM_BYTES || info[SUBMAP_WORD] != 0) continue
                mapped += bytes
                val name = nameOf(info[TAG_WORD])
                byName[name] = (byName[name] ?: 0L) + bytes
            }
        }
        if (end > last) {
            val gap = (end - last).toLong()
            largestGap = maxOf(largestGap, gap)
            free += gap
        }
        val largest =
            byName.entries
                .sortedByDescending { it.value }
                .take(LARGEST_SHOWN)
                .map { it.key to it.value / BYTES_PER_MB }
        return AddressSpace(mapped / BYTES_PER_MB, free / BYTES_PER_MB, largestGap / BYTES_PER_MB, largest)
    }

    // Apple's numbers for who asked for a stretch of memory, from mach/vm_statistics.h.
    private fun nameOf(tag: Int): String =
        when (tag) {
            in 1..13 -> "malloc"
            21 -> "iokit"
            30 -> "stack"
            51 -> "layers"
            52 -> "cgimage"
            53 -> "webkit"
            63, 64, 65 -> "javascript"
            70 -> "imageio"
            88 -> "iosurface"
            100 -> "gpu"
            246 -> "kotlin"
            else -> "tag$tag"
        }

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val SAMPLE_MS = 5_000L
    private const val HIGH_MB = 2000L
    private const val LOW_ROOM_MB = 1000L
    private const val MAPPED_STEP_MB = 1000L
    private const val LARGEST_SHOWN = 7

    // vm_region_submap_info_64 read as 32-bit words: its length, and where its user_tag and is_submap are.
    private const val REGION_WORDS = 21
    private const val TAG_WORD = 5
    private const val SUBMAP_WORD = 12

    /** Apps are loaded above the first 4 GB. */
    private const val FIRST_ADDRESS = 0x100000000uL

    /** A single region this large is the system's. */
    private const val SYSTEM_BYTES = 32L * 1024 * BYTES_PER_MB
}
