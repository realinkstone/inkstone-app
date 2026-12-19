package moe.boundless.kmp.updates

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Facts about the resolved WorkManager that the app relies on (design risk 3). WorkManager 2.12.0 brings its own tracing call
 * sites while the catalog pins `androidx.tracing` 2.0.4, so a bump of either that drops a method fails here and not on a device.
 */
class WorkManagerContractTest {
    @Test
    fun `the tracing library has every call WorkManager makes through its default tracer`() {
        val trace = Class.forName("androidx.tracing.Trace")
        val string: Class<*> = String::class.java
        val int: Class<*> = Int::class.javaPrimitiveType!!
        val calls: Map<String, List<Class<*>>> =
            mapOf(
                "isEnabled" to emptyList(),
                "beginSection" to listOf(string),
                "endSection" to emptyList(),
                "beginAsyncSection" to listOf(string, int),
                "endAsyncSection" to listOf(string, int),
            )

        for ((name, parameters) in calls) {
            val found = trace.methods.any { it.name == name && it.parameterTypes.toList() == parameters }
            assertTrue(found, "androidx.tracing.Trace.$name$parameters is gone")
        }
    }

    @Test
    fun `the smallest period we register is the smallest WorkManager accepts`() {
        val workManagerMinutes = TimeUnit.MILLISECONDS.toMinutes(PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS)

        assertEquals(workManagerMinutes, SchedulePlanMapping.MIN_REPEAT_MINUTES)
    }

    @Test
    fun `the unmetered request maps to the unmetered network type`() {
        assertEquals(NetworkType.UNMETERED, networkTypeFor(requiresUnmetered = true))
        assertEquals(NetworkType.CONNECTED, networkTypeFor(requiresUnmetered = false))
    }

    @Test
    fun `the worker has the constructor the default WorkManager factory calls`() {
        val constructor = LibraryUpdateWorker::class.java.getDeclaredConstructor(Context::class.java, WorkerParameters::class.java)

        assertTrue(ListenableWorker::class.java.isAssignableFrom(constructor.declaringClass))
    }
}
