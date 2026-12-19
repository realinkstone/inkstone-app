package moe.boundless.feature.backup.icloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.testing.FakeICloudPreferences
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.TestDispatcherProvider
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class SharedContainer : ICloudContainer {
    val files = LinkedHashMap<String, ByteArray>()
    val modified = HashMap<String, Long>()
    var clock = 0L

    override suspend fun isAvailable(): Boolean = true

    override suspend fun list(): Outcome<List<ICloudFile>> =
        Outcome.Success(files.map { (name, bytes) -> ICloudFile(name, bytes.size.toLong(), modified[name]) })

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> {
        files[name] = FileSystem.SYSTEM.read(local) { readByteArray() }
        modified[name] = ++clock
        return Outcome.Success(Unit)
    }

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> {
        val bytes = files[name] ?: return Outcome.Failure(AppError.NotFound("missing"))
        FileSystem.SYSTEM.write(into) { write(bytes) }
        return Outcome.Success(Unit)
    }

    override suspend fun delete(name: String): Outcome<Unit> {
        files.remove(name)
        return Outcome.Success(Unit)
    }

    override val changes: Flow<List<ICloudFile>> = MutableStateFlow(emptyList())
}

class ICloudDevicesTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path =
        (FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-devices-${Random.nextLong().toULong()}").also {
            fileSystem.createDirectories(it)
        }
    private val container = SharedContainer()
    private val clock =
        object : Clock {
            var millis = 5_000L

            override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
        }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private fun record(
        title: String,
        chapter: String,
        at: Long,
        progress: Double = 0.4,
    ) = HistoryRecord(
        series = SeriesRef("src", "m-$title"),
        chapterId = chapter,
        sourceLabel = "Source",
        title = title,
        chapterLabel = "Chapter $chapter",
        chapterIndex = 0,
        chapterNumber = 1.0,
        progressFraction = progress,
        timeReadMs = 0,
        isNovel = false,
        timestampEpochMillis = at,
        updatedAtEpochMillis = at,
        coverUrl = null,
    )

    private fun device(
        id: String,
        name: String,
        platform: String,
        history: FakeReadingHistory = FakeReadingHistory(),
    ): Pair<ICloudDevices, FakeReadingHistory> {
        val identity =
            ICloudDeviceIdentity().also {
                it.defaultName = name
                it.platform = platform
            }
        var counter = 0
        val devices =
            ICloudDevices(
                container = container,
                preferences = FakeICloudPreferences(),
                history = history,
                identity = identity,
                workDir = temp / id,
                clock = clock,
                errorLog = InMemoryErrorLog(),
                dispatchers = TestDispatcherProvider(Dispatchers.Unconfined),
                fileSystem = fileSystem,
                newId = { "$id${counter++}" },
            )
        return devices to history
    }

    @Test
    fun aDevicePublishesItsNameAndNewestChapterAndTheOtherSeesIt() =
        runTest {
            val (phone, history) = device("phone", "iPhone", "ios")
            history.seed(record("Alpha", "7", at = 100), record("Beta", "2", at = 200))
            assertTrue(phone.pushRecent() is Outcome.Success)
            assertEquals(listOf("recent-phone0.json"), container.files.keys.toList())

            val (mac, _) = device("mac", "Mac", "macos")
            mac.refresh()
            val seen = mac.devices.value.single()
            assertEquals("iPhone", seen.name)
            assertEquals("ios", seen.platform)
            assertEquals(5_000L, seen.updatedAtEpochMillis)
            assertEquals("Beta", seen.latest?.title)
            assertEquals("2", seen.latest?.chapterId)
            assertEquals("Chapter 2", seen.latest?.chapterLabel)
        }

    @Test
    fun aFileThatWouldSayTheSameIsNotWrittenAgainButAChapterIsWritten() =
        runTest {
            val (phone, history) = device("phone", "iPhone", "ios")
            history.seed(record("Alpha", "7", at = 100))
            phone.pushRecent()
            clock.millis = 9_000
            phone.pushRecent()
            assertEquals(1L, container.modified["recent-phone0.json"], "nothing new to say, so nothing written")

            history.seed(record("Beta", "2", at = 200))
            phone.pushRecent()
            assertEquals(2L, container.modified["recent-phone0.json"])
        }

    @Test
    fun aDeviceDoesNotListItself() =
        runTest {
            val (phone, history) = device("phone", "iPhone", "ios")
            history.seed(record("Alpha", "1", at = 100))
            phone.pushRecent()
            phone.refresh()
            assertTrue(phone.devices.value.isEmpty())
        }

    @Test
    fun theListFollowsTheFilesNewestFirstAndDropsADeviceWhoseFileIsGone() =
        runTest {
            val (phone, ph) = device("phone", "iPhone", "ios")
            ph.seed(record("Alpha", "1", at = 100))
            phone.pushRecent()
            clock.millis = 9_000
            val (pad, pd) = device("pad", "iPad", "ios")
            pd.seed(record("Gamma", "3", at = 300))
            pad.pushRecent()

            val (mac, _) = device("mac", "Mac", "macos")
            mac.refresh()
            assertEquals(listOf("iPad", "iPhone"), mac.devices.value.map { it.name })

            container.files.remove("recent-phone0.json")
            mac.refresh()
            assertEquals(listOf("iPad"), mac.devices.value.map { it.name })
        }

    @Test
    fun aDeviceWithNothingReadYetShowsNoChapter() =
        runTest {
            val (phone, _) = device("phone", "iPhone", "ios")
            phone.pushRecent()
            val (mac, _) = device("mac", "Mac", "macos")
            mac.refresh()
            assertNull(
                mac.devices.value
                    .single()
                    .latest,
            )
        }

    @Test
    fun aFileThatIsNotADeviceFileIsIgnoredAndOneThatCannotBeReadIsSkipped() =
        runTest {
            container.files["library-snapshot.boundlessbk"] = byteArrayOf(1, 2, 3)
            container.files["recent-broken.json"] = "{not json".encodeToByteArray()
            val (mac, _) = device("mac", "Mac", "macos")
            mac.refresh()
            assertTrue(mac.devices.value.isEmpty())
        }

    @Test
    fun theOwnNameIsTheReadersChoiceElseWhatTheDeviceIs() =
        runTest {
            val (phone, _) = device("phone", "iPhone", "ios")
            assertEquals("iPhone", phone.ownName())
        }
}
