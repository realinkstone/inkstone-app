package moe.boundless.kmp.ui.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

/**
 * The OS facts the look reads that Compose does not already provide: battery saver, the thermal status and the high contrast
 * text switch. [changes] listens only while it is collected, so a screen that stops stops listening.
 */
@Immutable
internal data class DeviceSignals(
    /** Whether battery saver is on. */
    val lowPower: Boolean,
    /** The `PowerManager` thermal status, 0 (none) to 6 (shutdown); 0 before Android 10. */
    val thermalStatus: Int,
    /** Whether the accessibility high contrast text setting is on. */
    val highContrast: Boolean,
) {
    /** Reading and watching the signals. */
    companion object {
        // Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED, which the SDK hides.
        private const val HIGH_CONTRAST_KEY = "high_text_contrast_enabled"

        /** The signals now. */
        fun read(context: Context): DeviceSignals =
            DeviceSignals(
                lowPower = readLowPower(context),
                thermalStatus = readThermalStatus(context),
                highContrast = readHighContrast(context),
            )

        /** The signals now and after every change. */
        fun changes(context: Context): Flow<DeviceSignals> {
            val app = context.applicationContext
            return combine(lowPower(app), thermalStatus(app), highContrast(app), ::DeviceSignals).distinctUntilChanged()
        }

        private fun readLowPower(context: Context): Boolean = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

        private fun readThermalStatus(context: Context): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0
            } else {
                0
            }

        // A vendor build can refuse the read; the switch then counts as off.
        private fun readHighContrast(context: Context): Boolean =
            runCatching {
                Settings.Secure.getInt(context.contentResolver, HIGH_CONTRAST_KEY, 0) ==
                    1
            }.getOrDefault(false)

        private fun lowPower(context: Context): Flow<Boolean> =
            callbackFlow {
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            received: Context?,
                            intent: Intent?,
                        ) {
                            trySend(readLowPower(context))
                        }
                    }
                // A protected system broadcast, so the export flag changes nothing; not exported is the safe default.
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                trySend(readLowPower(context))
                awaitClose { context.unregisterReceiver(receiver) }
            }.distinctUntilChanged()

        private fun thermalStatus(context: Context): Flow<Int> =
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.Q
            ) {
                thermalStatusFlow(context)
            } else {
                flowOf(0)
            }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun thermalStatusFlow(context: Context): Flow<Int> =
            callbackFlow {
                val manager = context.getSystemService(PowerManager::class.java)
                val listener = PowerManager.OnThermalStatusChangedListener { status -> trySend(status) }
                manager?.addThermalStatusListener(ContextCompat.getMainExecutor(context), listener)
                trySend(readThermalStatus(context))
                awaitClose { manager?.removeThermalStatusListener(listener) }
            }.distinctUntilChanged()

        private fun highContrast(context: Context): Flow<Boolean> =
            callbackFlow {
                val observer =
                    object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            trySend(readHighContrast(context))
                        }
                    }
                val resolver = context.contentResolver
                resolver.registerContentObserver(Settings.Secure.getUriFor(HIGH_CONTRAST_KEY), false, observer)
                trySend(readHighContrast(context))
                awaitClose { resolver.unregisterContentObserver(observer) }
            }.distinctUntilChanged()
    }
}
