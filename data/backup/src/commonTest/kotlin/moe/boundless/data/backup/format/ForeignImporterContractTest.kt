package moe.boundless.data.backup.format

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.importers.ForeignImporter
import moe.boundless.data.backup.importers.ImportContainerKind
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportProbe
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.json.JsonKind
import okio.Buffer
import okio.Path.Companion.toPath
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The importer contract: what a probe tells an importer, and a converter writing through the writer into a readable file. */
class ForeignImporterContractTest {
    // The Boundless 2 test of the Dart `isRnBackup`, asked of the probe instead of a decoded map.
    private class RnLikeImporter : ForeignImporter {
        override val origin: BackupOrigin = BackupOrigin.Boundless2

        override fun claims(probe: ImportProbe): Boolean {
            if (probe.container != ImportContainerKind.Json) return false
            val version = probe.version ?: return false
            if (version !in 1..3) return false
            if (probe.kindOf("stores") == JsonKind.Object || probe.kindOf("extensionIds") == JsonKind.Array) return false
            return listOf("library", "settings", "preferences", "extensions").any { probe.kindOf(it) == JsonKind.Object } ||
                probe.firstHistoryKinds["manga"] == JsonKind.Object
        }

        override fun convert(
            input: ImportInput,
            out: BackupWriter,
            report: ImportReport,
        ): Outcome<Unit> {
            input.ensureActive()
            report.note("2 settings were not imported")
            report.count("titles", 3)
            report.count("titles")
            val header = out.header(at("2026-03-01T00:00:00.000Z"), importSource = "Boundless 2", importNotes = report.notes)
            if (header is Outcome.Failure) return header
            return out.library(sequenceOf(Samples.library))
        }
    }

    private fun claims(json: String): Boolean = RnLikeImporter().claims(readerOf(json).inventory().value().probe())

    @Test
    fun aProbeIsEnoughToRecogniseABoundless2File() {
        assertTrue(claims("""{"version": 3, "library": {"entries": []}}"""))
        assertTrue(claims("""{"version": 1, "settings": {}}"""))
        assertTrue(claims("""{"version": 2, "preferences": {}}"""))
        assertTrue(claims("""{"version": 2, "extensions": {}}"""))
        assertTrue(claims("""{"version": 2, "history": [{"manga": {"id": "1"}}]}"""))
    }

    @Test
    fun aProbeRefusesWhatIsNotBoundless2() {
        assertFalse(claims("""{"version": 4, "library": {}}"""))
        assertFalse(claims("""{"version": 0, "library": {}}"""))
        assertFalse(claims("""{"library": {}}"""))
        assertFalse(claims("""{"version": "2", "library": {}}"""))
        assertFalse(claims("""{"version": 2, "library": {}, "stores": {}}"""))
        assertFalse(claims("""{"version": 2, "library": {}, "extensionIds": []}"""))
        assertFalse(claims("""{"version": 1, "library": [], "history": [{"extensionId": "e"}]}"""))
        assertFalse(claims(ProvisionalBackup.text))
    }

    @Test
    fun theProbeOfAnotherContainerCarriesNoJsonFacts() {
        val probe = ImportProbe(ImportContainerKind.Protobuf)
        assertEquals(ImportContainerKind.Protobuf, probe.container)
        assertEquals(emptyMap(), probe.topLevelKinds)
        assertNull(probe.version)
        assertNull(probe.kindOf("library"))
        assertFalse(RnLikeImporter().claims(probe))
    }

    @Test
    fun aConverterWritesACanonicalFileTheReaderOpensWithItsSourceAndNotes() {
        TempFiles.use { files ->
            val target = files.file("converted.boundlessbk")
            val writer = BackupWriter.create(target, null, null).value()
            val report = ImportReport()
            val input = ImportInput(files.file("original.json"), { Outcome.Success(Buffer().writeUtf8("{}")) })
            RnLikeImporter().convert(input, writer, report).value()
            writer.finish().value()
            assertEquals(listOf("2 settings were not imported"), report.notes)
            assertEquals(mapOf("titles" to 4), report.counters)
            val reader = BackupReader({ PlainContainer().open(target).value() })
            val header = reader.header().value()
            assertEquals("Boundless 2", header.importSource)
            assertEquals(listOf("2 settings were not imported"), reader.inventory().value().notes)
            assertEquals(listOf(Samples.library), reader.library().all())
            assertNull(header.kmpFormat)
        }
    }

    @Test
    fun anImportInputOpensItsBytesAgainForEachPass() {
        val input = ImportInput("x".toPath(), { Outcome.Success(Buffer().writeUtf8("abc")) })
        assertEquals("abc", input.open().value().readUtf8())
        assertEquals("abc", input.open().value().readUtf8())
        assertTrue(input.isActive())
        input.ensureActive()
    }

    @Test
    fun aCancelledImportStopsAtTheNextCheck() {
        var wanted = true
        val input = ImportInput("x".toPath(), { Outcome.Success(Buffer()) }, { wanted })
        input.ensureActive()
        wanted = false
        assertFalse(input.isActive())
        assertFailsWith<CancellationException> { input.ensureActive() }
    }

    @Test
    fun aBlankNoteIsIgnoredAndCountersAdd() {
        val report = ImportReport()
        report.note("")
        report.note("   ")
        report.note("a real note")
        report.count("a")
        report.count("a", 4)
        report.count("b", 2)
        assertEquals(listOf("a real note"), report.notes)
        assertEquals(mapOf("a" to 5, "b" to 2), report.counters)
        assertIs<Map<String, Int>>(report.counters)
    }
}
