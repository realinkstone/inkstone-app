@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package moe.boundless.core.js

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import platform.darwin.TASK_VM_INFO
import platform.darwin.TASK_VM_INFO_COUNT
import platform.darwin.mach_task_self_
import platform.darwin.task_info
import platform.darwin.task_vm_info
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.native.Platform
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

private const val SCRIPT_CHARS = 190 * 1024
private const val ROUNDS = 800
private const val WARM_UP_ROUNDS = 20
private const val MAX_GROWTH_BYTES = 40L * 1024 * 1024

// The footprint (resident plus compressed pages) is the figure iOS jetsam judges. Resident size is no use here, because the
// system compresses leaked pages at random.
private fun physicalFootprintBytes(): Long =
    memScoped {
        val info = alloc<task_vm_info>()
        val count = alloc<UIntVar>()
        count.value = TASK_VM_INFO_COUNT
        val status = task_info(mach_task_self_, TASK_VM_INFO.toUInt(), info.ptr.reinterpret<IntVar>(), count.ptr)
        check(status == 0) { "task_info failed with $status" }
        info.phys_footprint.toLong()
    }

/**
 * Port of jscore_string_release_test.dart. A JavaScriptCore string that is created and never released pins its text for
 * good, and the Flutter engine once grew 96 to 147 MB over these rounds; a runtime that releases every string grows a few.
 */
class JavaScriptCoreStringReleaseTest {
    @Test
    fun `evaluating a large script repeatedly does not leak the script string`() =
        // 800 evaluations of a 190 KB script are slow on a machine busy with other builds, so the one minute default is not enough.
        runTest(timeout = 5.minutes) {
            if (Platform.osFamily != OsFamily.MACOSX) return@runTest
            val runtime =
                assertIs<Outcome.Success<JsRuntime>>(
                    JavaScriptCoreRuntimeFactory(Dispatchers.Default).create(JsRuntimeOptions()),
                ).value

            // Incompressible content, so a leak cannot hide in the compressor.
            val random = Random(7)
            val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
            val body = CharArray(SCRIPT_CHARS) { alphabet[random.nextInt(alphabet.length)] }.concatToString()
            val script = "var __payload = '$body'; __payload.length;"
            repeat(WARM_UP_ROUNDS) { runtime.evaluate(script, "warmup.js") }

            val before = physicalFootprintBytes()
            repeat(ROUNDS) {
                val result = assertIs<Outcome.Success<String?>>(runtime.evaluate(script, "payload.js"))
                assertEquals("$SCRIPT_CHARS", result.value)
            }
            val growth = physicalFootprintBytes() - before

            assertTrue(growth < MAX_GROWTH_BYTES, "footprint grew ${growth / (1024 * 1024)} MB over $ROUNDS evaluates")
            runtime.close()
        }
}
