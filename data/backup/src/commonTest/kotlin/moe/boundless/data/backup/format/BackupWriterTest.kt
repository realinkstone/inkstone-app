package moe.boundless.data.backup.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.FlutterTime
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.backup.container.TempFiles
import okio.FileSystem
import okio.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BackupWriterTest {
    private val exportedAt = at("2026-02-10T18:45:30.250Z")

    private fun BackupWriter.writeAll() {
        header(exportedAt).value()
        stores(mapOf("a" to Json.parseToJsonElement("""{"k":1}""") as JsonObject)).value()
        library(sequenceOf(Samples.library)).value()
        categories(sequenceOf(Samples.category)).value()
        history(sequenceOf(Samples.history)).value()
        readChapters(sequenceOf(Samples.marks)).value()
        readNumbers(sequenceOf(Samples.numbers)).value()
        extensionIds(sequenceOf("ext", "other")).value()
        repos(sequenceOf(Samples.repo)).value()
        trackingLinks(sequenceOf(Samples.link)).value()
        boundlessKmp(98_765L).value()
    }

    @Test
    fun writesCompactJsonInTheKeyOrderOfBackupFive() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.writeAll()
            writer.finish().value()
            val expected =
                """{"version":1,"exportedAt":"2026-02-10T18:45:30.250Z","stores":{"a":{"k":1}},"library":[${Samples.LIBRARY_JSON}],""" +
                    """"categories":[${Samples.CATEGORY_JSON}],"history":[${Samples.HISTORY_JSON}],""" +
                    """"readChapters":{"mihon-7|/m/a":["c1","c2"]},"readNumbers":{"mihon-7|/m/a":[1000,2500]},""" +
                    """"extensionIds":["ext","other"],"repos":[${Samples.REPO_JSON}],"trackingLinks":[${Samples.LINK_JSON}],""" +
                    """"boundlessKmp":{"format":1,"historyBankedMs":98765}}"""
            assertEquals(expected, inflatedText(target))
        }
    }

    @Test
    fun theFileIsGzipAndTheReaderTakesItBack() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            BackupWriter.create(target, null, null).value().also {
                it.writeAll()
                it.finish().value()
            }
            val bytes = files.read(target)
            assertEquals(0x1F, bytes[0].toInt() and 0xFF)
            assertEquals(0x8B, bytes[1].toInt() and 0xFF)
            val reader =
                BackupReader({
                    moe.boundless.data.backup.container
                        .PlainContainer()
                        .open(target)
                        .value()
                })
            assertEquals(1, reader.header().value().kmpFormat)
            assertEquals(listOf(Samples.library), reader.library().all())
            assertEquals(listOf(Samples.category), reader.categories().value())
            assertEquals(listOf(Samples.history), reader.history().all())
            assertEquals(listOf(Samples.marks), reader.readMarks().all())
            assertEquals(listOf(Samples.numbers), reader.importedNumbers().all())
            assertEquals(listOf("ext", "other"), reader.extensionIds().value())
            assertEquals(listOf(Samples.repo), reader.repos().value())
            assertEquals(listOf(Samples.link), reader.trackingLinks().all())
            assertEquals(98_765L, reader.historyBankedMs().value())
            assertEquals(0, reader.report.totalSkipped)
        }
    }

    @Test
    fun writesIntegersWithoutAFractionAndKeepsLongExtremes() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt).value()
            val extreme = Samples.history.copy(timeReadMs = Long.MAX_VALUE, chapterIndex = Int.MIN_VALUE)
            writer.history(sequenceOf(extreme)).value()
            writer.readNumbers(sequenceOf(Samples.numbers.copy(numberKeys = listOf(Long.MIN_VALUE, Long.MAX_VALUE)))).value()
            writer.finish().value()
            val text = inflatedText(target)
            assertTrue(""""timeReadMs":9223372036854775807""" in text)
            assertTrue(""""chapterIndex":-2147483648""" in text)
            assertTrue("[-9223372036854775808,9223372036854775807]" in text)
            assertFalse(".0," in text.substringAfter("\"timeReadMs\""), "an int field must not carry a fraction")
        }
    }

    @Test
    fun writesTimesAsUtcWithAZ() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(at("2026-02-10T18:45:30.250+05:30")).value()
            writer.finish().value()
            assertTrue(""""exportedAt":"2026-02-10T13:15:30.250Z"""" in inflatedText(target))
            assertEquals("2026-02-10T13:15:30.250Z", FlutterTime.format(at("2026-02-10T18:45:30.250+05:30")))
        }
    }

    @Test
    fun aHistoryRowWithoutAChapterIdIsWrittenWithANull() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt).value()
            writer.history(sequenceOf(Samples.history.copy(chapterId = BackupHistory.NO_CHAPTER_ID))).value()
            writer.finish().value()
            assertTrue(""""chapterId":null""" in inflatedText(target))
        }
    }

    @Test
    fun aNumberThatIsNotFiniteIsWrittenAsNullAndReadAsMissing() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt).value()
            val odd: HistoryRecord = Samples.history.copy(chapterNumber = Double.NaN, progressFraction = Double.POSITIVE_INFINITY)
            writer.history(sequenceOf(odd)).value()
            writer.finish().value()
            val text = inflatedText(target)
            assertTrue(""""chapterNumber":null,"progressFraction":null""" in text)
            val read = readerOf(text).history().all().single()
            assertEquals(null, read.chapterNumber)
            assertEquals(0.0, read.progressFraction)
        }
    }

    @Test
    fun keepsTheRawLinkedSourcesOfARecordAndDropsABadOne() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt).value()
            val broken = BackupLibraryRecord(Samples.entry.copy(series = SeriesRef("e", "broken")), "not json")
            val notArray = BackupLibraryRecord(Samples.entry.copy(series = SeriesRef("e", "object")), "{}")
            val none = BackupLibraryRecord(Samples.entry.copy(series = SeriesRef("e", "none")), null)
            writer.library(sequenceOf(Samples.library, broken, notArray, none)).value()
            writer.finish().value()
            val read = readerOf(inflatedText(target)).library().all()
            assertEquals(listOf(Samples.LINKED_SOURCES, null, null, null), read.map { it.linkedSourcesJson })
        }
    }

    @Test
    fun aConverterWritesItsSourceItsNotesAndItsDownloads() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt, importSource = "Boundless 2", importNotes = listOf("a note", "another")).value()
            writer.downloads(sequenceOf(Samples.download)).value()
            writer.finish().value()
            val text = inflatedText(target)
            assertTrue(""""importSource":"Boundless 2","importNotes":["a note","another"]""" in text)
            assertTrue(""""downloads":[${Samples.DOWNLOAD_JSON}]""" in text)
            val reader = readerOf(text)
            assertEquals("Boundless 2", reader.header().value().importSource)
            assertEquals(listOf("a note", "another"), reader.inventory().value().notes)
            assertEquals(1, reader.downloadCount().value())
        }
    }

    @Test
    fun writesEmptyStoresWhenAPartAfterThemIsWrittenAndWhenNothingElseIs() {
        TempFiles.use { files ->
            val first = files.file("a.boundlessbk")
            BackupWriter.create(first, null, null).value().also {
                it.header(exportedAt).value()
                it.library(emptySequence()).value()
                it.finish().value()
            }
            assertEquals("""{"version":1,"exportedAt":"2026-02-10T18:45:30.250Z","stores":{},"library":[]}""", inflatedText(first))
            val second = files.file("b.boundlessbk")
            BackupWriter.create(second, null, null).value().also {
                it.header(exportedAt).value()
                it.finish().value()
            }
            assertEquals("""{"version":1,"exportedAt":"2026-02-10T18:45:30.250Z","stores":{}}""", inflatedText(second))
        }
    }

    @Test
    fun refusesPartsOutOfOrderOrTwice() {
        TempFiles.use { files ->
            val writer = BackupWriter.create(files.file("out"), null, null).value()
            assertIs<Outcome.Failure>(writer.library(emptySequence()), "before the header")
            writer.header(exportedAt).value()
            assertIs<Outcome.Failure>(writer.header(exportedAt), "a second header")
            writer.history(emptySequence()).value()
            assertIs<Outcome.Failure>(writer.library(emptySequence()), "library after history")
            assertIs<Outcome.Failure>(writer.history(emptySequence()), "history twice")
            assertIs<Outcome.Failure>(writer.stores(emptyMap()), "stores after history")
            assertEquals(
                "The parts of a backup file are written once each, in order.",
                (writer.library(emptySequence()) as Outcome.Failure).error.message,
            )
            writer.finish().value()
        }
    }

    @Test
    fun refusesToFinishWithoutAHeaderAndLeavesNothingBehind() {
        TempFiles.use { files ->
            val target = files.file("out")
            val writer = BackupWriter.create(target, null, null).value()
            assertIs<Outcome.Failure>(writer.finish())
            assertEquals(emptyList(), FileSystem.SYSTEM.list(files.dir))
        }
    }

    @Test
    fun theTargetAppearsOnlyAtFinishAndNoTempFileRemains() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt).value()
            writer.library(sequenceOf(Samples.library)).value()
            assertFalse(files.exists(target), "the target must not exist before finish")
            assertEquals(1, FileSystem.SYSTEM.list(files.dir).size, "one temp file while writing")
            writer.finish().value()
            assertEquals(listOf(target), FileSystem.SYSTEM.list(files.dir))
        }
    }

    @Test
    fun abortRemovesTheTempFilesAndLeavesNoTarget() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, null, "secret").let { it as? Outcome.Failure }
            assertIs<Outcome.Failure>(writer, "a password needs a cipher")
            val real = BackupWriter.create(target, TestCipher(), "secret").value()
            real.header(exportedAt).value()
            real.abort()
            real.abort()
            assertEquals(emptyList(), FileSystem.SYSTEM.list(files.dir))
            assertIs<Outcome.Failure>(real.library(emptySequence()), "a closed writer refuses more")
            assertIs<Outcome.Failure>(real.finish())
        }
    }

    @Test
    fun aWriterCannotBeUsedAfterItFinished() {
        TempFiles.use { files ->
            val writer = BackupWriter.create(files.file("out"), null, null).value()
            writer.header(exportedAt).value()
            writer.finish().value()
            assertIs<Outcome.Failure>(writer.library(emptySequence()))
            assertIs<Outcome.Failure>(writer.finish())
            writer.abort()
            assertTrue(files.exists(files.file("out")), "abort after finish must not remove the finished file")
        }
    }

    @Test
    fun sealsWithTheCipherWhenAPasswordIsGiven() {
        TempFiles.use { files ->
            val plainTarget = files.file("plain.boundlessbk")
            BackupWriter.create(plainTarget, null, null).value().also {
                it.writeAll()
                it.finish().value()
            }
            val sealedTarget = files.file("sealed.boundlessbk")
            val cipher = TestCipher()
            BackupWriter.create(sealedTarget, cipher, "correct horse").value().also {
                it.writeAll()
                it.finish().value()
            }
            assertEquals(
                listOf("plain.boundlessbk", "sealed.boundlessbk"),
                FileSystem.SYSTEM
                    .list(files.dir)
                    .map { it.name }
                    .sorted(),
            )
            val opened = files.file("opened.gz")
            cipher.open(sealedTarget, opened, "correct horse").value()
            // The encrypted plaintext is the gzip bytes of the same document.
            assertEquals(0x1F, files.read(opened)[0].toInt() and 0xFF)
            assertEquals(inflatedText(plainTarget), inflatedText(opened))
            assertIs<Outcome.Failure>(cipher.open(sealedTarget, files.file("wrong.gz"), "wrong password"))
        }
    }

    @Test
    fun aCipherFailureFailsTheFinishAndLeavesNoFile() {
        TempFiles.use { files ->
            val target = files.file("out.boundlessbk")
            val writer = BackupWriter.create(target, TestCipher(failSealing = true), "pw").value()
            writer.header(exportedAt).value()
            val failure = writer.finish()
            assertEquals(AppError.Storage("The cipher failed."), (failure as Outcome.Failure).error)
            assertEquals(emptyList(), FileSystem.SYSTEM.list(files.dir))
        }
    }

    @Test
    fun refusesAPasswordWithoutACipherAndAnEmptyPassword() {
        TempFiles.use { files ->
            val noCipher = BackupWriter.create(files.file("a"), null, "pw")
            assertEquals("This device cannot encrypt backups.", noCipher.failureMessage())
            val empty = BackupWriter.create(files.file("b"), TestCipher(), "")
            assertEquals("Choose a password to encrypt the backup.", empty.failureMessage())
            assertEquals(emptyList(), FileSystem.SYSTEM.list(files.dir))
        }
    }

    @Test
    fun replacesAFileAlreadyAtTheTarget() {
        TempFiles.use { files ->
            val target = files.write("out.boundlessbk", "old".encodeToByteArray())
            BackupWriter.create(target, null, null).value().also {
                it.header(exportedAt).value()
                it.finish().value()
            }
            assertTrue(inflatedText(target).startsWith("""{"version":1"""))
        }
    }

    @Test
    fun createsTheFolderOfTheTarget() {
        TempFiles.use { files ->
            val target: Path = files.dir / "cache" / "backup" / "out.boundlessbk"
            BackupWriter.create(target, null, null).value().also {
                it.header(exportedAt).value()
                it.finish().value()
            }
            assertTrue(files.exists(target))
        }
    }

    @Test
    fun aSequenceThatFailsLeavesTheCallerToAbort() {
        TempFiles.use { files ->
            val target = files.file("out")
            val writer = BackupWriter.create(target, null, null).value()
            writer.header(exportedAt).value()
            val failing = sequence<BackupLibraryRecord> { throw IllegalStateException("the database failed") }
            val thrown = runCatching { writer.library(failing) }.exceptionOrNull()
            assertIs<IllegalStateException>(thrown)
            writer.abort()
            assertEquals(emptyList(), FileSystem.SYSTEM.list(files.dir))
        }
    }
}
