package moe.boundless.data.backup.importers.mihon

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.container.ExpandedSizeException
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.format.NodeGauge
import moe.boundless.data.backup.format.value
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.mihonImporterModule
import moe.boundless.data.backup.importers.proto.TestProtoWriter
import moe.boundless.data.backup.json.JsonKind
import okio.Buffer
import okio.BufferedSource
import okio.EOFException
import okio.ForwardingSource
import okio.IOException
import okio.Path.Companion.toPath
import okio.buffer
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The importer around the converter: what it claims, how it fails, how it is wired. */
class MihonImporterTest {
    private fun sample(): ByteArray =
        backupBytes(
            sources = listOf(sourceMessage("Asura Scans", ASURA)),
            manga =
                listOf(
                    mangaMessage(
                        source = ASURA,
                        url = "/a",
                        title = "A",
                        chapters = listOf(chapterMessage("/a/1", read = true, number = 1f)),
                        history = listOf(historyMessage("/a/1", 1784102719368L, 5)),
                    ),
                ),
        )

    private fun brokenAfter(
        bytes: ByteArray,
        failure: IOException,
    ): BufferedSource =
        object : ForwardingSource(Buffer().write(bytes)) {
            private var served = false

            override fun read(
                sink: Buffer,
                byteCount: Long,
            ): Long {
                if (served) throw failure
                served = true
                return super.read(sink, minOf(byteCount, 6))
            }
        }.buffer()

    @Test
    fun claimsOnlyTheProtobufContainerAndIsMihon() {
        val importer = MihonImporter()
        assertEquals(BackupOrigin.Mihon, importer.origin)
        assertTrue(importer.claims(ImportProbe(ImportContainerKind.Protobuf)))
        assertFalse(importer.claims(ImportProbe(ImportContainerKind.Zip)))
        assertFalse(
            importer.claims(ImportProbe(ImportContainerKind.Json, topLevelKinds = mapOf("version" to JsonKind.Number), version = 1)),
        )
    }

    @Test
    fun aTruncatedFileIsNotABackupAndLeavesNoFile() {
        val whole = sample()
        converting(whole.copyOf(whole.size - 3)) { c ->
            assertEquals(AppError.InvalidInput(MihonMessages.NOT_A_BACKUP), assertIs<Outcome.Failure>(c.outcome).error)
            assertTrue(c.leftOver.isEmpty(), "left ${c.leftOver}")
        }
    }

    @Test
    fun aBrokenStreamIsDamagedNotNotABackup() {
        for (failure in listOf(EOFException("source exhausted prematurely"), IOException("bad gzip"))) {
            convertingFrom({ brokenAfter(sample(), failure) }) { c ->
                assertEquals(AppError.InvalidInput(ContainerErrors.DAMAGED), assertIs<Outcome.Failure>(c.outcome).error)
                assertTrue(c.leftOver.isEmpty())
            }
        }
    }

    @Test
    fun aStreamPastTheExpandedCapIsTooLarge() {
        convertingFrom({ brokenAfter(sample(), ExpandedSizeException(10)) }) { c ->
            assertEquals(AppError.InvalidInput(ContainerErrors.TOO_LARGE), assertIs<Outcome.Failure>(c.outcome).error)
        }
    }

    @Test
    fun aFileThatCannotBeOpenedIsThatFailure() {
        TempFiles.use { files ->
            val writer = BackupWriter.create(files.file("out.boundlessbk"), null, null).value()
            val gone = AppError.NotFound("The file is gone.")
            val input = ImportInput("x".toPath(), { Outcome.Failure(gone) })
            assertEquals(Outcome.Failure(gone), MihonImporter().convert(input, writer, ImportReport()))
            writer.abort()
        }
    }

    @Test
    fun aCancelledImportStopsAndIsNotAFailureValue() {
        assertFailsWith<CancellationException> {
            convertingFrom({ Buffer().write(sample()) }, active = { false }) { error("not reached") }
        }
    }

    @Test
    fun theSameFileConvertsToTheSameRecordsEveryTime() {
        var first: List<Any> = emptyList()
        converting(sample()) { c -> first = listOf(c.library, c.categories, c.history, c.readMarks, c.readNumbers, c.links, c.fileNotes) }
        converting(sample()) { c ->
            assertEquals(first, listOf(c.library, c.categories, c.history, c.readMarks, c.readNumbers, c.links, c.fileNotes))
        }
    }

    @Test
    fun theGaugeSeesOneMangaMessageAtATime() {
        val gauge = NodeGauge()
        val manga = (0 until 5).map { mangaMessage(source = ASURA, url = "/m/$it", title = "T$it") }
        converting(backupBytes(manga = manga), gauge = gauge) { c -> assertEquals(5, c.library.size) }
        assertEquals(5L, gauge.built)
        assertEquals(1L, gauge.peakLive)
        assertEquals(0L, gauge.live)
    }

    @Test
    fun aMangaTooLargeToHoldIsCountedUnreadableAndTheRestStillConverts() {
        val bytes =
            TestProtoWriter()
                .bytes(1, ByteArray(500))
                .message(1, mangaMessage(source = ASURA, url = "/ok", title = "Fine"))
                .build()
        converting(bytes, maxMessageBytes = 400) { c ->
            assertEquals(listOf("Fine"), c.library.map { it.title })
            assertTrue(c.report.notes.contains("1 unreadable entries"))
        }
    }

    @Test
    fun theModuleBindsTheImporterAmongTheOthersWithoutOverridingThem() {
        val other =
            object : ForeignImporter {
                override val origin: BackupOrigin = BackupOrigin.Paperback

                override fun claims(probe: ImportProbe): Boolean = false

                override fun convert(
                    input: ImportInput,
                    out: BackupWriter,
                    report: ImportReport,
                ): Outcome<Unit> = Outcome.Success(Unit)
            }
        val otherModule: Module = module { single { other } bind ForeignImporter::class }
        val koin = koinApplication { modules(mihonImporterModule, otherModule) }.koin
        val importers = koin.getAll<ForeignImporter>()
        assertEquals(setOf(BackupOrigin.Mihon, BackupOrigin.Paperback), importers.map { it.origin }.toSet())
        assertTrue(importers.any { it is MihonImporter })
    }
}
