package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.core.preferences.reader.text

/** `download_preferences_store_v1` over [DownloadPreferences]: all thirteen fields, under the Flutter names. */
internal class DownloadPreferencesBlob(
    private val preferences: DownloadPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.DOWNLOAD_PREFERENCES, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("downloadAhead", settings.downloadAhead)
            put("autoDownloadNewChapters", settings.autoDownloadNewChapters)
            put("wifiOnlyForAutoDownloads", settings.wifiOnlyForAutoDownloads)
            put("exportFormat", settings.exportFormat.storedName)
            put("exportIncludeMetadata", settings.exportIncludeMetadata)
            put("pageThreads", settings.pageThreads)
            put("requestDelayMs", settings.requestDelayMs)
            put("retryCount", settings.retryCount)
            put("retryDelayMs", settings.retryDelayMs)
            put("chapterDelaySeconds", settings.chapterDelaySeconds)
            put("meteredPolicy", settings.meteredPolicy.storedName)
            put("maxActiveSeries", settings.maxActiveSeries)
            put("autoDownloadScope", settings.autoDownloadScope.storedName)
        }
    }

    // The store bounds every number itself, so a hand edited file cannot start the engine with nonsense.
    override suspend fun apply(incoming: JsonObject) {
        val defaults = DownloadSettings()
        // Only the fields the Flutter store had are in a backup; everything else on this device stays as it is.
        preferences.update {
            it.copy(
                downloadAhead = incoming.wholeNumber("downloadAhead") ?: defaults.downloadAhead,
                autoDownloadNewChapters = incoming.flag("autoDownloadNewChapters", defaults.autoDownloadNewChapters),
                wifiOnlyForAutoDownloads = incoming.flag("wifiOnlyForAutoDownloads", defaults.wifiOnlyForAutoDownloads),
                exportFormat = ComicExportFormat.of(incoming.text("exportFormat"), defaults.exportFormat),
                exportIncludeMetadata = incoming.flag("exportIncludeMetadata", defaults.exportIncludeMetadata),
                pageThreads = incoming.wholeNumber("pageThreads") ?: defaults.pageThreads,
                requestDelayMs = incoming.wholeNumber("requestDelayMs") ?: defaults.requestDelayMs,
                retryCount = incoming.wholeNumber("retryCount") ?: defaults.retryCount,
                retryDelayMs = incoming.wholeNumber("retryDelayMs") ?: defaults.retryDelayMs,
                chapterDelaySeconds = incoming.wholeNumber("chapterDelaySeconds") ?: defaults.chapterDelaySeconds,
                meteredPolicy = MeteredPolicy.of(incoming.text("meteredPolicy"), defaults.meteredPolicy),
                maxActiveSeries = incoming.wholeNumber("maxActiveSeries") ?: defaults.maxActiveSeries,
                autoDownloadScope = AutoDownloadScope.of(incoming.text("autoDownloadScope"), defaults.autoDownloadScope),
            )
        }
    }

    private companion object {
        val FIELDS =
            setOf(
                "downloadAhead",
                "autoDownloadNewChapters",
                "wifiOnlyForAutoDownloads",
                "exportFormat",
                "exportIncludeMetadata",
                "pageThreads",
                "requestDelayMs",
                "retryCount",
                "retryDelayMs",
                "chapterDelaySeconds",
                "meteredPolicy",
                "maxActiveSeries",
                "autoDownloadScope",
            )
    }
}
