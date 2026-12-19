package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.preferences.ParentalControlsPreferences

/**
 * `parental_controls_store_v1` over [ParentalControlsPreferences]. A backup never carries a PIN, and the lockout fields are dropped
 * on the way in (the sanitizer zeroes them). The reading-hours switch is forced off by [BlobSanitizer] when this device has no PIN
 * and the blob does not ask for a new one, so a file can never close Browse and chapters behind a PIN nobody knows. The keywords stay.
 */
internal class ParentalControlsBlob(
    private val preferences: ParentalControlsPreferences,
    retained: RetainedBlobs,
    private val pin: DevicePin,
) : MappedBlob(StoreKeys.PARENTAL_CONTROLS, retained, FIELDS, dropped = setOf("failedAttempts", "lockedUntilMillis")) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("isReadingHoursEnabled", settings.readingHoursEnabled)
            put("readingHoursStartMinute", settings.startMinute)
            put("readingHoursEndMinute", settings.endMinute)
            put("blockedGenreKeywords", JsonArray(settings.blockedKeywords.map(::JsonPrimitive)))
            if (settings.needsNewPin) put("needsNewPin", true)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = ParentalSettings()
        val incoming = BlobSanitizer.sanitized(key, incoming, pin.hasPin(key))
        val deviceHasPin = pin.hasPin(key)
        preferences.update { current ->
            val restored =
                ParentalSettings(
                    readingHoursEnabled = incoming.flag("isReadingHoursEnabled", defaults.readingHoursEnabled),
                    startMinute = incoming.wholeNumber("readingHoursStartMinute") ?: defaults.startMinute,
                    endMinute = incoming.wholeNumber("readingHoursEndMinute") ?: defaults.endMinute,
                    blockedKeywords =
                        incoming
                            .stringList("blockedGenreKeywords")
                            ?.map { it.trim().lowercase() }
                            ?.filter { it.isNotEmpty() }
                            ?.distinct()
                            ?: emptyList(),
                    needsNewPin = incoming.flag("needsNewPin", defaults.needsNewPin),
                )
            merged(current, restored, deviceHasPin)
        }
    }

    private companion object {
        /**
         * A restore never loosens an active protection: with a PIN on the device or the hours on, the hours that are on stay as they
         * are, the blocklist is the union of both, and the "needs a new PIN" mark of the device stays.
         */
        fun merged(
            current: ParentalSettings,
            restored: ParentalSettings,
            deviceHasPin: Boolean,
        ): ParentalSettings {
            if (!deviceHasPin && !current.readingHoursEnabled) return restored
            val hours = if (current.readingHoursEnabled) current else restored
            return restored.copy(
                readingHoursEnabled = hours.readingHoursEnabled,
                startMinute = hours.startMinute,
                endMinute = hours.endMinute,
                blockedKeywords = (current.blockedKeywords + restored.blockedKeywords).distinct(),
                needsNewPin = current.needsNewPin,
            )
        }

        val FIELDS =
            setOf("isReadingHoursEnabled", "readingHoursStartMinute", "readingHoursEndMinute", "blockedGenreKeywords", "needsNewPin")
    }
}
