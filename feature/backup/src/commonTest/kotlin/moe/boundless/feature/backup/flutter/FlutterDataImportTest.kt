package moe.boundless.feature.backup.flutter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.preferences.FlutterImportPreferences
import moe.boundless.core.preferences.FlutterImportRecord
import moe.boundless.data.backup.importers.flutter.FlutterAppData
import moe.boundless.data.backup.open.BackupOpener
import moe.boundless.data.testing.FakeBackupCipher
import moe.boundless.data.testing.FakeDownloadQueue
import moe.boundless.data.testing.FakeDownloadStore
import moe.boundless.data.testing.FakeHistoryBackup
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryBackup
import moe.boundless.data.testing.FakeLinkedSources
import moe.boundless.data.testing.FakeNovelMarksBackup
import moe.boundless.data.testing.FakePreferenceBlobs
import moe.boundless.data.testing.FakeSourcesBackup
import moe.boundless.data.testing.FakeTrackingLinks
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.engine.BackupExporter
import moe.boundless.feature.backup.engine.DefaultBackupService
import moe.boundless.feature.backup.engine.RestoreEngine
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class FlutterFiles(
    val prefs: Map<String, String> = emptyMap(),
    val blobs: Map<String, String> = emptyMap(),
) : FlutterAppData {
    override fun isPresent(): Boolean = prefs.isNotEmpty() || blobs.isNotEmpty()

    override fun preference(key: String): String? = prefs[key]

    override fun preferenceKeys(): Set<String> = prefs.keys

    override fun blob(key: String): String? = blobs[key]
}

private class MemoryImportPreferences : FlutterImportPreferences {
    var record = FlutterImportRecord()

    override suspend fun current(): FlutterImportRecord = record

    override suspend fun update(change: (FlutterImportRecord) -> FlutterImportRecord) {
        record = change(record)
    }
}

/** The Flutter version's stores, as they sit in this install's storage, brought over by the ordinary restore engine. */
class FlutterDataImportTest {
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_000_000_000L)
        }

    private val library =
        """{"items":[
            {"extensionId":"ext","mangaId":"m1","sourceLabel":"Source","title":"Berserk","subtitle":"Ongoing","coverUrl":"https://a.example/m1.jpg","imageHeaders":null,
             "genres":["Action"],"contentRating":null,"status":"Ongoing","knownChapterCount":40,"newChapterCount":0,"categoryIds":[],"pinned":false,"linkedSources":[],
             "trackerScore":null,"latestChapterAt":null,"originalCoverUrl":null,"hasCustomCover":false,"addedAt":"2026-01-05T09:30:00.000Z","updatedAt":"2026-02-10T18:45:30.250Z"},
            {"extensionId":"ext","mangaId":"m2","sourceLabel":"Source","title":"Vagabond","subtitle":null,"coverUrl":null,"imageHeaders":null,
             "genres":[],"contentRating":null,"status":null,"knownChapterCount":null,"newChapterCount":0,"categoryIds":[],"pinned":false,"linkedSources":[],
             "trackerScore":null,"latestChapterAt":null,"originalCoverUrl":null,"hasCustomCover":false,"addedAt":"2026-01-06T10:00:00.000Z","updatedAt":"2026-01-06T10:00:00.000Z"}
        ]}"""

    private class Rig(
        dir: Path,
        val library: FakeLibraryBackup,
        val prefs: MemoryImportPreferences,
        val upgrades: IntArray,
        val import: (FlutterAppData?) -> FlutterDataImport,
    )

    private fun rig(dir: Path): Rig {
        val dispatchers = TestDispatcherProvider(Dispatchers.Unconfined)
        val library = FakeLibraryBackup()
        val linked = FakeLinkedSources(library)
        val history = FakeHistoryBackup()
        val tracking = FakeTrackingLinks()
        val sources = FakeSourcesBackup()
        val marks = FakeNovelMarksBackup()
        val blobs = FakePreferenceBlobs()
        val cipher = FakeBackupCipher()
        val downloads = FakeDownloadStore()
        val directories = BackupDirectories(cache = dir / "cache", snapshots = dir / "snapshots")
        val exporter = BackupExporter(library, linked, history, tracking, sources, marks, blobs, blobs.retained, downloads, cipher, clock)
        val engine =
            RestoreEngine(
                library,
                linked,
                history,
                tracking,
                sources,
                marks,
                blobs,
                blobs.retained,
                FakeInstalledSourceRepository(),
                downloads,
                FakeDownloadQueue(downloads),
                FakeLibrary(),
                NoErrorLog,
                dispatchers,
            )
        val service = DefaultBackupService(exporter, BackupOpener(emptyList(), cipher), engine, directories, dispatchers)
        val prefs = MemoryImportPreferences()
        val upgrades = IntArray(1)
        return Rig(dir, library, prefs, upgrades) { data ->
            FlutterDataImport(data, service, directories, prefs, NoErrorLog, clock, dispatchers, onUpgrade = { upgrades[0]++ })
        }
    }

    private fun scratch(block: suspend (Rig) -> Unit) =
        runTest {
            val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-flutter-import-${Random.nextLong().toULong().toString(16)}"
            FileSystem.SYSTEM.createDirectories(dir)
            try {
                block(rig(dir))
            } finally {
                FileSystem.SYSTEM.deleteRecursively(dir)
            }
        }

    @Test
    fun `the library of the Flutter stores is brought over once`() =
        scratch { rig ->
            val import = rig.import(FlutterFiles(blobs = mapOf("library_store_v1" to library)))

            val first = import.runIfNeeded()

            assertEquals(FlutterImportResult.Imported(titles = 2, historyRows = 0), first)
            assertEquals(1, rig.upgrades[0])
            assertEquals(listOf("Berserk", "Vagabond"), rig.library.titles.map { it.title })
            assertTrue(rig.prefs.record.done)
            assertEquals(FlutterImportResult.Skipped, import.runIfNeeded())
        }

    @Test
    fun `a device without the Flutter app has nothing to import and is not marked done`() =
        scratch { rig ->
            assertEquals(FlutterImportResult.NothingToImport, rig.import(null).runIfNeeded())
            assertEquals(FlutterImportResult.NothingToImport, rig.import(FlutterFiles()).runIfNeeded())
            assertEquals(false, rig.prefs.record.done)
            assertEquals(0, rig.upgrades[0])
        }

    @Test
    fun `stores with nothing in them are done and import nothing`() =
        scratch { rig ->
            val result = rig.import(FlutterFiles(prefs = mapOf("library_store_v1" to """{"items":[]}"""))).runIfNeeded()

            assertEquals(FlutterImportResult.NothingToImport, result)
            assertTrue(rig.prefs.record.done)
            assertTrue(rig.library.titles.isEmpty())
        }

    @Test
    fun `a reader can run it again and nothing already here is lost`() =
        scratch { rig ->
            val import = rig.import(FlutterFiles(blobs = mapOf("library_store_v1" to library)))
            import.runIfNeeded()

            val again = import.run()

            assertIs<FlutterImportResult.Imported>(again)
            assertEquals(2, rig.library.titles.size)
        }

    @Test
    fun `a run that gives up after three starts is left alone`() =
        scratch { rig ->
            rig.prefs.record = FlutterImportRecord(done = false, attempts = 3)

            assertEquals(FlutterImportResult.Skipped, rig.import(FlutterFiles(blobs = mapOf("library_store_v1" to library))).runIfNeeded())
        }
}
