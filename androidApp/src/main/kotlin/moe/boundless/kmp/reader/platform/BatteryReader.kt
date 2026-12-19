package moe.boundless.kmp.reader.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import moe.boundless.feature.reader.rules.BatteryProbe
import moe.boundless.feature.reader.rules.BatteryReading

/** Where the battery comes from. A device with no battery answers null from [read]. */
internal interface BatterySource {
    /** The level and whether it is charging now, or null when there is none to read. */
    fun read(): BatteryReading?

    /** Fires when the charging state changes. */
    fun changes(): Flow<Unit>
}

/**
 * The only place the reader talks to the battery. Any failure, or a device that reports none, reads as null so the information bar
 * leaves it out. One failure is transient, so [BatteryProbe] gives up only after three in a row and then probes every ten minutes.
 */
internal class BatteryReader(
    private val source: BatterySource,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private val probe = BatteryProbe()

    /** True once repeated failures say there is no battery to read. */
    val unavailable: Boolean get() = probe.unavailable

    /** The battery now, or null while it is unreadable or waiting for the next probe. */
    fun read(): BatteryReading? {
        val at = now()
        if (!probe.shouldRead(at)) return null
        val reading =
            try {
                source.read()
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                if (failure is CancellationException) throw failure
                null
            }
        return probe.record(reading, at)
    }

    /** Fires when the charging state changes. Never errors. */
    val changes: Flow<Unit>
        get() =
            try {
                source.changes().catch { failure -> if (failure is CancellationException) throw failure }
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                if (failure is CancellationException) throw failure
                emptyFlow()
            }
}

/** [BatterySource] over `BatteryManager`: the capacity property and the plug broadcasts. */
internal class AndroidBatterySource(
    context: Context,
) : BatterySource {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(BatteryManager::class.java)

    override fun read(): BatteryReading? {
        val battery = manager ?: return null
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level !in 0..MAX_LEVEL) return null
        return BatteryReading(level, charging = battery.isCharging)
    }

    override fun changes(): Flow<Unit> =
        callbackFlow {
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context?,
                        intent: Intent?,
                    ) {
                        trySend(Unit)
                    }
                }
            val filter =
                IntentFilter().apply {
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                }
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            awaitClose { appContext.unregisterReceiver(receiver) }
        }

    private companion object {
        const val MAX_LEVEL = 100
    }
}
