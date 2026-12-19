package moe.boundless.feature.backup.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.RestorePreview
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.core.preferences.backup.PreferenceBlobs
import moe.boundless.core.preferences.backup.RetainedBlobs
import moe.boundless.data.backup.format.BackupReader
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.backup.history.HistoryBackup
import moe.boundless.data.library.backup.history.TrackingLinks
import moe.boundless.data.library.backup.library.LibraryBackup
import moe.boundless.data.reader.backup.NovelMarksBackup
import moe.boundless.data.sources.backup.SourcesBackup
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Previews and restores the sections of an opened backup (backup design 6). Data merges, settings replace and nothing is ever
 * deleted. Each section is its own unit: one transaction for the records, one write per store, and a section that fails does not
 * stop the next. The records first, then the settings, and the network last.
 */
internal class RestoreEngine(
    private val library: LibraryBackup,
    private val linkedSources: LinkedSources,
    private val history: HistoryBackup,
    private val tracking: TrackingLinks,
    private val sources: SourcesBackup,
    private val novelMarks: NovelMarksBackup,
    private val blobs: PreferenceBlobs,
    private val retained: RetainedBlobs,
    private val installed: InstalledSourceRepository,
    private val downloads: DownloadStore,
    private val downloadQueue: DownloadQueue,
    private val titles: LibraryRepository,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
) {
    private val stores = StoreApplier(blobs, retained, novelMarks)

    suspend fun preview(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Outcome<RestorePreview> =
        withContext(dispatchers.io) {
            val reader = backup.reader()
            try {
                val context = contextOf(backup, reader)
                val present = BackupSections.presentIn(backup.inventory.contents).toSet()
                val result = LinkedHashMap<BackupSectionId, SectionPreview>()
                for (id in ORDER) {
                    if (id !in selection) continue
                    currentCoroutineContext().ensureActive()
                    if (id !in present) {
                        result[id] = SectionPreview()
                        continue
                    }
                    when (val preview = sectionOf(id, context).preview()) {
                        is Outcome.Failure -> return@withContext preview
                        is Outcome.Success -> result[id] = preview.value
                    }
                }
                Outcome.Success(RestorePreview(result))
            } finally {
                reader.close()
            }
        }

    fun restore(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Flow<RestoreProgress> =
        channelFlow {
            val reader = backup.reader()
            try {
                val context = contextOf(backup, reader)
                val present = BackupSections.presentIn(backup.inventory.contents).toSet()
                val results = LinkedHashMap<BackupSectionId, SectionResult>()
                for (id in ORDER) {
                    if (id !in selection) continue
                    currentCoroutineContext().ensureActive()
                    if (id !in present) {
                        results[id] = SectionResult.Skipped()
                        send(RestoreProgress.SectionFinished(id, results.getValue(id)))
                        continue
                    }
                    val section = sectionOf(id, context)
                    send(RestoreProgress.SectionStarted(id, section.total()))
                    val result = run(section, this)
                    results[id] = result
                    report(id, result)
                    send(RestoreProgress.SectionFinished(id, result))
                }
                if (BackupSectionId.LibraryAndCategories in results || BackupSectionId.History in results) fillMedium(reader)
                send(RestoreProgress.Finished(RestoreSummary(results, backup.notes)))
            } finally {
                reader.close()
            }
        }

    private suspend fun run(
        section: SectionRestore,
        scope: ProducerScope<RestoreProgress>,
    ): SectionResult =
        withContext(dispatchers.io) {
            val throttle = Throttle()
            try {
                section.apply(
                    onProgress = { done -> if (throttle.ready()) scope.trySend(RestoreProgress.SectionProgress(section.id, done)) },
                    isActive = { isActive },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorLog.record("Restore of ${section.id.storedName} failed: ${e.message}", LogLevel.Error)
                SectionResult.Failed(BackupMessages.sectionFailed(BackupSections.of(section.id).label))
            }
        }

    private fun report(
        id: BackupSectionId,
        result: SectionResult,
    ) {
        val label = BackupSections.of(id).label
        when {
            result is SectionResult.Failed -> {
                errorLog.record("Restore of $label failed. ${result.message}", LogLevel.Error)
            }

            result.failedRecords > 0 -> {
                errorLog.record(
                    "Restore skipped ${result.failedRecords} records in $label that could not be read. " +
                        "The first problem was ${result.firstProblem ?: "unknown"}.",
                    LogLevel.Warning,
                )
            }
        }
    }

    private fun contextOf(
        backup: OpenedBackup,
        reader: BackupReader,
    ): RestoreContext = RestoreContext(reader, backup.inventory.contents.payloadSizes, backup.header.exportedAtEpochMillis)

    private fun sectionOf(
        id: BackupSectionId,
        context: RestoreContext,
    ): SectionRestore =
        when (id) {
            BackupSectionId.LibraryAndCategories -> LibrarySection(context, library, linkedSources, stores)
            BackupSectionId.History -> HistorySection(context, history)
            BackupSectionId.TrackingLinks -> TrackingSection(context, tracking)
            BackupSectionId.ExtensionsAndRepos -> SourcesSection(context, sources)
            BackupSectionId.Downloads -> DownloadsSection(context, downloads, downloadQueue, installed, titles)
            else -> SettingsSection(id, context, stores)
        }

    // Titles the file did not say the medium of get the one of their installed source, or Novel when a history row of the title
    // is a novel. Best effort: the library works without it, so a failure is logged and nothing more.
    private suspend fun fillMedium(reader: BackupReader) {
        withContext(dispatchers.io) {
            val media = LinkedHashMap<String, SourceMedium>()
            for (source in installed.installed.first()) media[source.id] = source.medium
            (reader.history() as? Outcome.Success)?.value?.forEach { row ->
                if (row.isNovel) media["${row.series.sourceId}:${row.series.mangaId}"] = SourceMedium.Novel
            }
            val filled = library.fillMedium(media)
            if (filled is Outcome.Failure) {
                errorLog.record(
                    "Restore could not set the type of some titles. ${filled.error.message}",
                    LogLevel.Warning,
                )
            }
        }
    }

    /** Lets a progress report through at most every 100 ms. */
    private class Throttle {
        private var mark = TimeSource.Monotonic.markNow()
        private var first = true

        fun ready(): Boolean {
            if (first || mark.elapsedNow() >= 100.milliseconds) {
                first = false
                mark = TimeSource.Monotonic.markNow()
                return true
            }
            return false
        }
    }

    private companion object {
        // Records first, then the settings, then the network.
        val ORDER: List<BackupSectionId> =
            listOf(
                BackupSectionId.LibraryAndCategories,
                BackupSectionId.History,
                BackupSectionId.TrackingLinks,
                BackupSectionId.LibraryPreferences,
                BackupSectionId.Appearance,
                BackupSectionId.ReadingPreferences,
                BackupSectionId.ContentRatingRules,
                BackupSectionId.ParentalControls,
                BackupSectionId.AppLock,
                BackupSectionId.DownloadPreferences,
                BackupSectionId.LibraryUpdateSettings,
                BackupSectionId.OtherSettings,
                BackupSectionId.ExtensionsAndRepos,
                BackupSectionId.Downloads,
            )
    }
}
