package moe.boundless.data.backup.importers.paperback

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import okio.FileSystem
import okio.IOException
import okio.openZip
import kotlin.time.Clock

/**
 * Reads a Paperback `.pas4` archive and writes the canonical payload (backup 8.3). The container sniffer calls any zip a
 * zip, so this importer claims those and refuses the ones that hold no Paperback entry. The archive is opened as a file
 * system and one entry is read at a time, never the archive as bytes.
 */
internal class PaperbackImporter(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val clock: Clock = Clock.System,
    private val maxEntryBytes: Long = PaperbackSchema.MAX_ENTRY_BYTES,
) : ForeignImporter {
    override val origin: BackupOrigin = BackupOrigin.Paperback

    override fun claims(probe: ImportProbe): Boolean =
        probe.container == ImportContainerKind.Zip && probe.zipEntries.none { it.endsWith(".db") }

    override fun convert(
        input: ImportInput,
        out: BackupWriter,
        report: ImportReport,
    ): Outcome<Unit> {
        val now = clock.now().toEpochMilliseconds()
        val zip =
            try {
                fileSystem.openZip(input.path)
            } catch (e: IOException) {
                return Outcome.Failure(AppError.InvalidInput(PaperbackMessages.NOT_A_ZIP))
            }
        val converted =
            try {
                PaperbackConverter(input, zip, report, now, maxEntryBytes).convert()
            } catch (e: IOException) {
                Outcome.Failure(ContainerErrors.of(e))
            } finally {
                zip.close()
            }
        return converted.flatMap { write(it, out, report, now) }
    }

    private fun write(
        converted: PaperbackConversion,
        out: BackupWriter,
        report: ImportReport,
        now: Long,
    ): Outcome<Unit> =
        out
            .header(now, importSource = PaperbackSchema.APP_NAME, importNotes = report.notes)
            .flatMap { out.library(converted.library.asSequence()) }
            .flatMap { out.categories(converted.categories.asSequence()) }
            .flatMap { out.history(converted.history.asSequence()) }
            .flatMap { out.readChapters(converted.readChapters.asSequence()) }
            .flatMap { out.readNumbers(converted.readNumbers.asSequence()) }
}
