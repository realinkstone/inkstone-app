package moe.boundless.feature.backup.flutter

import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.core.preferences.FlutterImportPreferences
import moe.boundless.data.backup.importers.flutter.FlutterAppData
import moe.boundless.data.backup.importers.flutter.FlutterPayload
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.engine.BackupService
import okio.FileSystem
import okio.Path
import kotlin.time.Clock

/** What bringing over the Flutter version's data came to. */
public sealed interface FlutterImportResult {
    /** No Flutter data here, or nothing in it a backup would hold. */
    public data object NothingToImport : FlutterImportResult

    /** It was brought over before, or has failed enough times that it is left alone. */
    public data object Skipped : FlutterImportResult

    public data class Imported(
        val titles: Int,
        val historyRows: Int,
    ) : FlutterImportResult

    public data class Failed(
        val message: String,
    ) : FlutterImportResult
}

/**
 * Brings over what the Flutter version of the app left in this install's storage when this app replaced it under the same id: the
 * library, the history, the sources and the settings. The stores are put together as the backup the Flutter app would have written
 * ([FlutterPayload]) and restored by the ordinary engine, so it merges and never deletes, whatever is here already. It runs once; a
 * run that fails is tried again at the next launch, up to [MAX_ATTEMPTS] times.
 */
public class FlutterDataImport(
    private val data: FlutterAppData?,
    private val backups: BackupService,
    private val directories: BackupDirectories,
    private val preferences: FlutterImportPreferences,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    /** Called as soon as the Flutter data is found: a reader who used the old app has no first run introduction to go through. */
    private val onUpgrade: suspend () -> Unit = {},
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    /** Runs the import when this device has not done it and has Flutter data. Cheap otherwise. */
    public suspend fun runIfNeeded(): FlutterImportResult {
        val record = preferences.current()
        if (record.done || record.attempts >= MAX_ATTEMPTS) return FlutterImportResult.Skipped
        return run()
    }

    /** Runs the import now, whatever it did before: a reader asked for it again. */
    public suspend fun run(): FlutterImportResult {
        val source = data
        if (source == null || !withContext(dispatchers.io) { source.isPresent() }) return FlutterImportResult.NothingToImport
        onUpgrade()
        preferences.update { it.copy(attempts = it.attempts + 1) }
        val text = withContext(dispatchers.io) { FlutterPayload.assemble(source, clock.now().toString()) }
        if (text == null) {
            preferences.update { it.copy(done = true) }
            return FlutterImportResult.NothingToImport
        }
        val file = directories.cache / WORK_DIRECTORY / "flutter-data.json"
        return try {
            write(file, text)
            val result = restoreFrom(file)
            if (result is FlutterImportResult.Imported) preferences.update { it.copy(done = true, attempts = 0) }
            result
        } finally {
            withContext(dispatchers.io) { runCatching { fileSystem.delete(file) } }
        }
    }

    private suspend fun write(
        file: Path,
        text: String,
    ) = withContext(dispatchers.io) {
        fileSystem.createDirectories(file.parent!!)
        fileSystem.write(file) { writeUtf8(text) }
    }

    private suspend fun restoreFrom(file: Path): FlutterImportResult {
        val opened =
            when (val result = backups.open(file, null)) {
                is Outcome.Failure -> return failed("The Flutter data could not be opened: ${result.error.message}")
                is Outcome.Success -> result.value
            }
        val backup =
            when (opened) {
                is OpenResult.Opened -> opened.backup
                OpenResult.PasswordRequired -> return failed("The Flutter data was read as an encrypted backup.")
            }
        try {
            val present = BackupSections.presentIn(backup.inventory.contents).filterNot { it in BackupSections.unavailable }.toSet()
            if (present.isEmpty()) return FlutterImportResult.NothingToImport
            var summary: RestoreSummary? = null
            backups.restore(backup, present).collect { progress -> if (progress is RestoreProgress.Finished) summary = progress.summary }
            val done = summary ?: return failed("The restore did not finish.")
            if (done.wasCancelled) return failed("The restore was cancelled.")
            done.failedSections.firstOrNull()?.let { return failed("The ${it.storedName} section could not be restored.") }
            return FlutterImportResult.Imported(
                titles = done.results[BackupSectionId.LibraryAndCategories]?.added ?: 0,
                historyRows = done.results[BackupSectionId.History]?.added ?: 0,
            )
        } finally {
            backup.close()
        }
    }

    private fun failed(message: String): FlutterImportResult.Failed {
        errorLog.record("Bringing over the Flutter data: $message", LogLevel.Error)
        return FlutterImportResult.Failed(message)
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val WORK_DIRECTORY = "flutter-import"
    }
}
