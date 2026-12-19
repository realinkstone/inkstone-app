package moe.boundless.data.backup.open

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.container.ContainerKind
import moe.boundless.data.backup.container.ContainerSniffer
import moe.boundless.data.backup.container.EncryptedContainer
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.format.BackupInventory
import moe.boundless.data.backup.format.BackupReader
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import okio.BufferedSource
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.use
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/**
 * Turns a file the reader picked into an [OpenedBackup] (backup design 3.1 and 8.1): decides what it is from its first bytes,
 * asks for a password when it is encrypted, decrypts, converts another app's file to the canonical payload in a temporary file,
 * and reads the envelope and the inventory, so a damaged file fails here and not half way through a restore. Blocking: run it
 * on the IO dispatcher. Nothing it makes outlives a failed open, and an opened backup removes its files when it is closed.
 */
public class BackupOpener(
    private val importers: List<ForeignImporter>,
    private val cipher: BackupCipher?,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    private val plain = PlainContainer(fileSystem)

    /**
     * Opens [file]. [workDir] holds the temporary files; [password] is null until the reader was asked, and a wrong one is a
     * failure that leaves nothing behind. [isActive] lets a long conversion stop when the reader cancels.
     */
    public fun open(
        file: Path,
        password: String?,
        workDir: Path,
        isActive: () -> Boolean = { true },
    ): Outcome<OpenResult> {
        val temps = ArrayList<Path>()
        val result =
            try {
                openInside(file, password, workDir, temps, isActive)
            } catch (e: CancellationException) {
                discardAll(temps)
                throw e
            } catch (e: IOException) {
                Outcome.Failure(AppError.Storage(ContainerErrors.UNREADABLE))
            }
        val kept = (result as? Outcome.Success)?.value is OpenResult.Opened
        if (!kept) discardAll(temps)
        return result
    }

    private fun openInside(
        file: Path,
        password: String?,
        workDir: Path,
        temps: MutableList<Path>,
        isActive: () -> Boolean,
    ): Outcome<OpenResult> {
        val metadata = fileSystem.metadataOrNull(file)
        if (metadata == null || !metadata.isRegularFile) return Outcome.Failure(AppError.NotFound(ContainerErrors.UNREADABLE))
        fileSystem.createDirectories(workDir)
        var payload = file
        when (val unpacked = SumizuriContainer.unpackIfPacked(fileSystem, file) { tempIn(workDir, "sumizuri").also { temps += it } }) {
            is Outcome.Failure -> return unpacked
            is Outcome.Success -> unpacked.value?.let { payload = it }
        }
        val container = containerOf(payload)
        if (container == ContainerKind.Encrypted) {
            if (password == null) return Outcome.Success(OpenResult.PasswordRequired)
            val sealer = cipher ?: return Outcome.Failure(AppError.InvalidInput(OpenMessages.NO_CIPHER))
            val target = tempIn(workDir, "decrypted")
            temps += target
            val opened = EncryptedContainer(sealer, fileSystem).open(payload, target, password)
            if (opened is Outcome.Failure) return opened
            payload = target
        }
        return when (val kind = innerKindOf(payload)) {
            is Inner.Failed -> {
                Outcome.Failure(kind.error)
            }

            is Inner.Kind -> {
                when (kind.kind) {
                    ContainerKind.Json -> {
                        openJson(payload, file, workDir, temps, isActive)
                    }

                    ContainerKind.Zip -> {
                        convert(
                            payload,
                            ImportContainerKind.Zip,
                            ImportProbe(ImportContainerKind.Zip, zipEntries = zipEntriesOf(payload)),
                            workDir,
                            temps,
                            isActive,
                        )
                    }

                    ContainerKind.Gzip, ContainerKind.Protobuf -> {
                        convert(payload, ImportContainerKind.Protobuf, ImportProbe(ImportContainerKind.Protobuf), workDir, temps, isActive)
                    }

                    ContainerKind.Encrypted -> {
                        Outcome.Failure(AppError.InvalidInput(ContainerErrors.DAMAGED))
                    }
                }
            }
        }
    }

    // The names of the files in the zip at [payload], or none when it cannot be listed (the importer then reports the damage).
    private fun zipEntriesOf(payload: Path): List<String> =
        try {
            val zip = fileSystem.openZip(payload)
            try {
                zip
                    .listRecursively("/".toPath())
                    .map { it.name }
                    .take(MAX_ZIP_NAMES)
                    .toList()
            } finally {
                zip.close()
            }
        } catch (e: IOException) {
            emptyList()
        }

    // What the file is once any encryption is off: a zip, JSON or protobuf. A gzip layer is looked through.
    private fun innerKindOf(payload: Path): Inner {
        val outer = containerOf(payload)
        if (outer != ContainerKind.Gzip) return Inner.Kind(outer)
        return when (val stream = plain.open(payload)) {
            is Outcome.Failure -> {
                Inner.Failed(stream.error)
            }

            is Outcome.Success -> {
                try {
                    stream.value.use { Inner.Kind(ContainerSniffer.sniff(it)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Inner.Failed(ContainerErrors.of(e))
                }
            }
        }
    }

    private fun openJson(
        payload: Path,
        original: Path,
        workDir: Path,
        temps: MutableList<Path>,
        isActive: () -> Boolean,
    ): Outcome<OpenResult> {
        val first = readerOver(payload, null)
        val inventory =
            when (val scanned = first.inventory()) {
                is Outcome.Failure -> {
                    first.close()
                    return scanned
                }

                is Outcome.Success -> {
                    scanned.value
                }
            }
        first.close()
        val probe = inventory.probe(ImportContainerKind.Json)
        if (importers.any { it.claims(probe) }) return convert(payload, ImportContainerKind.Json, probe, workDir, temps, isActive)
        val header =
            when (val checked = readerOver(payload, inventory).header()) {
                is Outcome.Failure -> return checked
                is Outcome.Success -> checked.value
            }
        val origin =
            when {
                header.kmpFormat != null -> BackupOrigin.BoundlessKmp
                containerOf(original) == ContainerKind.Json -> BackupOrigin.LegacyJson
                else -> BackupOrigin.Boundless
            }
        val opened = OpenedBackup(origin, header, emptyList(), inventory, { readerOver(payload, inventory) }, { discardAll(temps) })
        return Outcome.Success(OpenResult.Opened(opened))
    }

    private fun convert(
        payload: Path,
        kind: ImportContainerKind,
        probe: ImportProbe,
        workDir: Path,
        temps: MutableList<Path>,
        isActive: () -> Boolean,
    ): Outcome<OpenResult> {
        val importer =
            importers.firstOrNull { it.claims(probe) }
                ?: return Outcome.Failure(AppError.InvalidInput(OpenMessages.NOT_A_KNOWN_BACKUP))
        val target = tempIn(workDir, "converted")
        temps += target
        val writer =
            when (val created = BackupWriter.create(target, null, null)) {
                is Outcome.Failure -> return created
                is Outcome.Success -> created.value
            }
        val report = ImportReport()
        val input = ImportInput(payload, { plain.open(payload) }, isActive)
        val converted =
            try {
                importer.convert(input, writer, report)
            } catch (e: CancellationException) {
                writer.abort()
                throw e
            }
        if (converted is Outcome.Failure) {
            writer.abort()
            return converted
        }
        val finished = writer.finish()
        if (finished is Outcome.Failure) return finished
        val reader = readerOver(target, null)
        val inventory =
            when (val scanned = reader.inventory()) {
                is Outcome.Failure -> {
                    reader.close()
                    return scanned
                }

                is Outcome.Success -> {
                    scanned.value
                }
            }
        val header =
            when (val checked = reader.header()) {
                is Outcome.Failure -> {
                    reader.close()
                    return checked
                }

                is Outcome.Success -> {
                    checked.value
                }
            }
        reader.close()
        val opened =
            OpenedBackup(importer.origin, header, inventory.notes, inventory, { readerOver(target, inventory) }, { discardAll(temps) })
        return Outcome.Success(OpenResult.Opened(opened))
    }

    private fun readerOver(
        path: Path,
        known: BackupInventory?,
    ): BackupReader = BackupReader(openStream = { streamOf(path) }, knownInventory = known)

    private fun streamOf(path: Path): BufferedSource =
        when (val opened = plain.open(path)) {
            is Outcome.Success -> opened.value
            is Outcome.Failure -> throw IOException(opened.error.message)
        }

    private fun containerOf(path: Path): ContainerKind = fileSystem.source(path).buffer().use { ContainerSniffer.sniff(it) }

    private fun tempIn(
        dir: Path,
        label: String,
    ): Path = dir / "$label-${Random.nextLong().toULong().toString(RADIX)}.tmp"

    private fun discardAll(paths: List<Path>) {
        for (path in paths) {
            try {
                fileSystem.delete(path, mustExist = false)
            } catch (ignored: IOException) {
                // A leftover temp file is swept at the next start.
            }
        }
    }

    private sealed interface Inner {
        data class Kind(
            val kind: ContainerKind,
        ) : Inner

        data class Failed(
            val error: AppError,
        ) : Inner
    }

    private companion object {
        const val RADIX = 36
        const val MAX_ZIP_NAMES = 10_000
    }
}

internal object OpenMessages {
    const val NOT_A_KNOWN_BACKUP: String =
        "That file is not a backup Inkstone reads: Inkstone, Boundless, Sumizuri, Mihon, Tachiyomi, Mangayomi or Paperback."
    const val NO_CIPHER: String = "This device cannot open encrypted backups."
}
