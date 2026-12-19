package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.container.CappedSource
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.container.ExpandedSizeException
import moe.boundless.data.backup.format.BackupLibraryRecord
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.json.JsonKind
import moe.boundless.data.backup.json.JsonLimitException
import moe.boundless.data.backup.json.JsonReadException
import moe.boundless.data.backup.json.JsonTokenizer
import okio.IOException
import okio.buffer
import okio.use
import kotlin.time.Clock

/**
 * Reads a Boundless 2 (React Native) backup, versions 1 to 3, or its iCloud `library-snapshot.json`, and writes the
 * canonical payload (backup 8.4). Both are read as a JSON tree under a size cap: Boundless 2 wrote them from memory, so the
 * tree is no larger than what wrote it. What the file holds that has no home here becomes a note.
 */
internal class RnImporter(
    private val clock: Clock = Clock.System,
    private val maxBytes: Long = MAX_BYTES,
) : ForeignImporter {
    override val origin: BackupOrigin = BackupOrigin.Boundless2

    override fun claims(probe: ImportProbe): Boolean = probe.container == ImportContainerKind.Json && (isBackup(probe) || isSnapshot(probe))

    override fun convert(
        input: ImportInput,
        out: BackupWriter,
        report: ImportReport,
    ): Outcome<Unit> {
        val now = clock.now().toEpochMilliseconds()
        val tree =
            when (val read = readTree(input)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val backup = if (RnSnapshot.isSnapshot(tree)) RnSnapshot.toBackup(tree) else tree
        val converted = RnConverter(report, now).convert(backup)
        return out
            .header(converted.exportedAtEpochMillis, importSource = APP_NAME, importNotes = report.notes)
            .flatMap { out.stores(converted.stores) }
            .flatMap { out.library(converted.library.asSequence().map { BackupLibraryRecord(it) }) }
            .flatMap { out.categories(converted.categories.asSequence()) }
            .flatMap { out.history(converted.history.asSequence()) }
            .flatMap { out.downloads(converted.downloads.asSequence()) }
            .flatMap { out.readChapters(converted.readChapters.asSequence()) }
            .flatMap { out.extensionIds(converted.extensionIds.asSequence()) }
            .flatMap { out.repos(converted.repos.asSequence()) }
            .flatMap { out.trackingLinks(converted.trackingLinks.asSequence()) }
    }

    private fun readTree(input: ImportInput): Outcome<JsonObject> {
        val source =
            when (val opened = input.open()) {
                is Outcome.Failure -> return opened
                is Outcome.Success -> opened.value
            }
        return try {
            CappedSource(source, maxBytes).buffer().use { capped ->
                val json = JsonTokenizer(capped)
                if (json.peekKind() != JsonKind.Object) return@use Outcome.Failure(AppError.InvalidInput(RnMessages.NOT_A_BACKUP))
                val tree = json.nextElement() as JsonObject
                json.endDocument()
                Outcome.Success(tree)
            }
        } catch (e: JsonLimitException) {
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE))
        } catch (e: JsonReadException) {
            Outcome.Failure(AppError.InvalidInput(RnMessages.NOT_A_BACKUP))
        } catch (e: ExpandedSizeException) {
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE))
        } catch (e: IOException) {
            Outcome.Failure(ContainerErrors.of(e))
        }
    }

    private fun isBackup(probe: ImportProbe): Boolean {
        val version = probe.version ?: return false
        if (version !in 1..MAX_VERSION) return false
        if (probe.kindOf("stores") == JsonKind.Object || probe.kindOf("extensionIds") == JsonKind.Array) return false
        return listOf("library", "settings", "preferences", "extensions").any { probe.kindOf(it) == JsonKind.Object } ||
            probe.firstHistoryKinds["manga"] == JsonKind.Object
    }

    private fun isSnapshot(probe: ImportProbe): Boolean {
        if (probe.version != 1 || probe.kindOf("exportedAt") != null) return false
        return probe.kindOf("mangaCategoryIds") == JsonKind.Object ||
            probe.kindOf("progress") == JsonKind.Array ||
            probe.firstLibraryKinds.containsKey("sourceId")
    }

    private companion object {
        const val APP_NAME = "Boundless 2"
        const val MAX_VERSION = 3
        const val MAX_BYTES = 64L * 1024 * 1024
    }
}

/** The sentences a reader sees when a Boundless 2 file cannot be converted. */
internal object RnMessages {
    const val NOT_A_BACKUP: String = "That file is not a Boundless 2 backup."
}
