package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.core.preferences.reader.text

/**
 * `app_lock_store_v1` over [AppLockPreferences]. A backup never carries a PIN, and the lockout fields are dropped on the way in
 * (the sanitizer zeroes them), so a file can neither lock the owner out nor leave a timer behind. `isEnabled` is forced off by
 * [BlobSanitizer] when this device has no PIN and the blob does not ask for a new one, so a restore can never lock the owner out.
 */
internal class AppLockBlob(
    private val preferences: AppLockPreferences,
    retained: RetainedBlobs,
    private val pin: DevicePin,
) : MappedBlob(StoreKeys.APP_LOCK, retained, FIELDS, dropped = setOf("failedAttempts", "lockedUntilMillis")) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("isEnabled", settings.isEnabled)
            put("useFaceOrTouchId", settings.useBiometric)
            put("graceMinutes", settings.graceMinutes)
            put("hideInAppSwitcher", settings.hideInAppSwitcher)
            put("screenshotPolicy", settings.screenshotPolicy.storedName)
            if (settings.needsNewPin) put("needsNewPin", true)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = AppLockSettings()
        val incoming = BlobSanitizer.sanitized(key, incoming, pin.hasPin(key))
        preferences.update { current ->
            val restored =
                AppLockSettings(
                    isEnabled = incoming.flag("isEnabled", defaults.isEnabled),
                    useBiometric = incoming.flag("useFaceOrTouchId", defaults.useBiometric),
                    graceMinutes =
                        incoming
                            .wholeNumber(
                                "graceMinutes",
                            )?.takeIf { it in AppLockSettings.GRACE_CHOICES } ?: defaults.graceMinutes,
                    hideInAppSwitcher = incoming.flag("hideInAppSwitcher", defaults.hideInAppSwitcher),
                    screenshotPolicy = ScreenshotPolicy.of(incoming.text("screenshotPolicy"), defaults.screenshotPolicy),
                    needsNewPin = incoming.flag("needsNewPin", defaults.needsNewPin),
                )
            merged(current, restored)
        }
    }

    private companion object {
        /**
         * A restore never loosens a lock that is on: it stays on with the biometric choice of the device, the shorter Lock After,
         * the stricter screenshot policy, the switcher cover when either has it, and the "needs a new PIN" mark of the device.
         */
        fun merged(
            current: AppLockSettings,
            restored: AppLockSettings,
        ): AppLockSettings {
            if (!current.isEnabled) return restored
            return restored.copy(
                isEnabled = true,
                useBiometric = current.useBiometric,
                graceMinutes =
                    if (strictness(restored.graceMinutes) < strictness(current.graceMinutes)) {
                        restored.graceMinutes
                    } else {
                        current.graceMinutes
                    },
                hideInAppSwitcher = current.hideInAppSwitcher || restored.hideInAppSwitcher,
                screenshotPolicy =
                    if (restored.screenshotPolicy.ordinal > current.screenshotPolicy.ordinal) {
                        restored.screenshotPolicy
                    } else {
                        current.screenshotPolicy
                    },
                needsNewPin = current.needsNewPin,
            )
        }

        // Lower is stricter: Always, then the minutes, and Never last.
        fun strictness(grace: Int): Int =
            when (grace) {
                AppLockSettings.GRACE_ALWAYS -> -1
                AppLockSettings.GRACE_NEVER -> Int.MAX_VALUE
                else -> grace
            }

        val FIELDS = setOf("isEnabled", "useFaceOrTouchId", "graceMinutes", "hideInAppSwitcher", "screenshotPolicy", "needsNewPin")
    }
}
