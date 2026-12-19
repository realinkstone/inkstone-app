package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.ExportDirection
import moe.boundless.core.model.downloads.ExportOrder
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.core.model.downloads.NovelExportFormat

internal class DataStoreDownloadPreferences(
    private val store: DataStore<Preferences>,
) : DownloadPreferences {
    // Other keys share this file, so without this an unrelated write would wake the download queue.
    override val settings: Flow<DownloadSettings> = store.data.map { it.toDownloadSettings() }.distinctUntilChanged()

    override suspend fun update(change: (DownloadSettings) -> DownloadSettings) {
        // The change is applied to the value read inside the edit, so two writers of different fields cannot lose each other's.
        store.edit { preferences ->
            val current = preferences.toDownloadSettings()
            val next = change(current).bounded()
            preferences.setIfChanged(AHEAD, current.downloadAhead, next.downloadAhead)
            preferences.setIfChanged(AUTO_NEW, current.autoDownloadNewChapters, next.autoDownloadNewChapters)
            preferences.setIfChanged(WIFI_ONLY_AUTO, current.wifiOnlyForAutoDownloads, next.wifiOnlyForAutoDownloads)
            preferences.setIfChanged(EXPORT_FORMAT, current.exportFormat.storedName, next.exportFormat.storedName)
            preferences.setIfChanged(NOVEL_EXPORT_FORMAT, current.novelExportFormat.storedName, next.novelExportFormat.storedName)
            preferences.setIfChanged(EXPORT_DIRECTION, current.exportDirection.storedName, next.exportDirection.storedName)
            preferences.setIfChanged(EXPORT_ORDER, current.exportOrder.storedName, next.exportOrder.storedName)
            preferences.setIfChanged(EXPORT_METADATA, current.exportIncludeMetadata, next.exportIncludeMetadata)
            preferences.setIfChanged(THREADS, current.pageThreads, next.pageThreads)
            preferences.setIfChanged(REQUEST_DELAY, current.requestDelayMs, next.requestDelayMs)
            preferences.setIfChanged(RETRIES, current.retryCount, next.retryCount)
            preferences.setIfChanged(RETRY_DELAY, current.retryDelayMs, next.retryDelayMs)
            preferences.setIfChanged(CHAPTER_DELAY, current.chapterDelaySeconds, next.chapterDelaySeconds)
            preferences.setIfChanged(METERED, current.meteredPolicy.storedName, next.meteredPolicy.storedName)
            preferences.setIfChanged(ACTIVE_SERIES, current.maxActiveSeries, next.maxActiveSeries)
            preferences.setIfChanged(SCOPE, current.autoDownloadScope.storedName, next.autoDownloadScope.storedName)
            preferences.setIfChanged(AUTO_RETRY, current.autoRetryFailed, next.autoRetryFailed)
            preferences.setIfChanged(AUTO_RETRY_ATTEMPTS, current.autoRetryAttempts, next.autoRetryAttempts)
        }
    }

    private fun Preferences.toDownloadSettings(): DownloadSettings {
        val defaults = DownloadSettings()
        val values = asMap()
        return DownloadSettings(
            downloadAhead = values[AHEAD] as? Int ?: defaults.downloadAhead,
            autoDownloadNewChapters = values[AUTO_NEW] as? Boolean ?: defaults.autoDownloadNewChapters,
            wifiOnlyForAutoDownloads = values[WIFI_ONLY_AUTO] as? Boolean ?: defaults.wifiOnlyForAutoDownloads,
            exportFormat = ComicExportFormat.of(values[EXPORT_FORMAT] as? String, defaults.exportFormat),
            novelExportFormat = NovelExportFormat.of(values[NOVEL_EXPORT_FORMAT] as? String, defaults.novelExportFormat),
            exportDirection = ExportDirection.of(values[EXPORT_DIRECTION] as? String, defaults.exportDirection),
            exportOrder = ExportOrder.of(values[EXPORT_ORDER] as? String, defaults.exportOrder),
            exportIncludeMetadata = values[EXPORT_METADATA] as? Boolean ?: defaults.exportIncludeMetadata,
            pageThreads = values[THREADS] as? Int ?: defaults.pageThreads,
            requestDelayMs = values[REQUEST_DELAY] as? Int ?: defaults.requestDelayMs,
            retryCount = values[RETRIES] as? Int ?: defaults.retryCount,
            retryDelayMs = values[RETRY_DELAY] as? Int ?: defaults.retryDelayMs,
            chapterDelaySeconds = values[CHAPTER_DELAY] as? Int ?: defaults.chapterDelaySeconds,
            meteredPolicy = MeteredPolicy.of(values[METERED] as? String, defaults.meteredPolicy),
            maxActiveSeries = values[ACTIVE_SERIES] as? Int ?: defaults.maxActiveSeries,
            autoDownloadScope = AutoDownloadScope.of(values[SCOPE] as? String, defaults.autoDownloadScope),
            autoRetryFailed = values[AUTO_RETRY] as? Boolean ?: defaults.autoRetryFailed,
            autoRetryAttempts = values[AUTO_RETRY_ATTEMPTS] as? Int ?: defaults.autoRetryAttempts,
        ).bounded()
    }

    private companion object {
        val AHEAD = intPreferencesKey("download_ahead")
        val AUTO_NEW = booleanPreferencesKey("download_auto_new_chapters")
        val WIFI_ONLY_AUTO = booleanPreferencesKey("download_wifi_only_auto")
        val EXPORT_FORMAT = stringPreferencesKey("download_export_format")
        val NOVEL_EXPORT_FORMAT = stringPreferencesKey("download_novel_export_format")
        val EXPORT_DIRECTION = stringPreferencesKey("download_export_direction")
        val EXPORT_ORDER = stringPreferencesKey("download_export_order")
        val EXPORT_METADATA = booleanPreferencesKey("download_export_metadata")
        val THREADS = intPreferencesKey("download_page_threads")
        val REQUEST_DELAY = intPreferencesKey("download_request_delay_ms")
        val RETRIES = intPreferencesKey("download_retry_count")
        val RETRY_DELAY = intPreferencesKey("download_retry_delay_ms")
        val CHAPTER_DELAY = intPreferencesKey("download_chapter_delay_seconds")
        val METERED = stringPreferencesKey("download_metered_policy")
        val ACTIVE_SERIES = intPreferencesKey("download_max_active_series")
        val SCOPE = stringPreferencesKey("download_auto_scope")
        val AUTO_RETRY = booleanPreferencesKey("download_auto_retry_failed")
        val AUTO_RETRY_ATTEMPTS = intPreferencesKey("download_auto_retry_attempts")
    }
}
