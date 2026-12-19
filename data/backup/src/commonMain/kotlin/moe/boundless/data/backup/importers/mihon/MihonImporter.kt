package moe.boundless.data.backup.importers.mihon

import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.format.BackupLibraryRecord
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.format.NodeGauge
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import kotlin.time.Clock

/**
 * Reads a Mihon (or Tachiyomi, or Komikku, or TachiyomiSY) `.tachibk` backup and writes the canonical payload (backup 8.2).
 * The container sniffer calls any file that is not encrypted, zip, gzip or JSON a protobuf, so this importer claims those
 * and refuses the ones that hold no Mihon field. It holds the converted records and writes at the end, so a file that fails
 * half way leaves the writer untouched. It does not produce the release branch's import hints.
 */
internal class MihonImporter(
    private val clock: Clock = Clock.System,
    private val gauge: NodeGauge? = null,
    private val maxMessageBytes: Long = MihonSchema.MAX_MESSAGE_BYTES,
) : ForeignImporter {
    override val origin: BackupOrigin = BackupOrigin.Mihon

    override fun claims(probe: ImportProbe): Boolean = probe.container == ImportContainerKind.Protobuf

    override fun convert(
        input: ImportInput,
        out: BackupWriter,
        report: ImportReport,
    ): Outcome<Unit> {
        val now = clock.now().toEpochMilliseconds()
        return MihonConverter(input, report, now, gauge, maxMessageBytes).convert().flatMap { write(it, out, report, now) }
    }

    private fun write(
        converted: MihonConversion,
        out: BackupWriter,
        report: ImportReport,
        now: Long,
    ): Outcome<Unit> =
        out
            .header(now, importSource = MihonSchema.APP_NAME, importNotes = report.notes)
            .flatMap { out.library(converted.library.asSequence().map { BackupLibraryRecord(it) }) }
            .flatMap { out.categories(converted.categories.asSequence()) }
            .flatMap { out.history(converted.history.asSequence()) }
            .flatMap { out.readChapters(converted.readChapters.asSequence()) }
            .flatMap { out.readNumbers(converted.readNumbers.asSequence()) }
            .flatMap { out.trackingLinks(converted.trackingLinks.asSequence()) }
}
