package moe.boundless.feature.backup.icloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.preferences.ICloudPreferences
import moe.boundless.data.library.ReadingHistory
import okio.FileSystem
import okio.Path
import kotlin.random.Random
import kotlin.time.Clock

/** What this device is called until the reader renames it, and the kind of device it is, for the others to draw an icon. */
public class ICloudDeviceIdentity {
    /** `iPhone`, `iPad` or `Mac`. The platform sets it once at launch. */
    public var defaultName: String = "Device"

    /** `ios` or `macos`. */
    public var platform: String = "ios"
}

/** What a device was last reading. */
public data class DeviceReading(
    val sourceId: String,
    val mangaId: String,
    val chapterId: String,
    val title: String,
    val chapterLabel: String,
    /** How far into the chapter, 0 to 1. */
    val progress: Double,
    val isNovel: Boolean,
)

/** Another device that has written to the app's iCloud container. */
public data class ICloudDevice(
    val id: String,
    val name: String,
    val platform: String,
    val updatedAtEpochMillis: Long,
    val latest: DeviceReading?,
)

/**
 * The devices that share the owner's iCloud Drive (the Flutter `recent-<device>.json` files): each device writes a small file with its
 * name and what it read last, on every chapter change, without touching the library snapshot; the others read it for the list on the
 * iCloud Sync page. Reading position itself travels in the snapshot, so a file here is only ever shown, never merged.
 */
public class ICloudDevices internal constructor(
    private val container: ICloudContainer,
    private val preferences: ICloudPreferences,
    private val history: ReadingHistory,
    private val identity: ICloudDeviceIdentity,
    private val workDir: Path,
    private val clock: Clock,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val newId: () -> String = {
        Random.nextBytes(ID_BYTES).joinToString("") { (it.toInt() and BYTE_MASK).toString(HEX).padStart(2, '0') }
    },
) {
    private val lock = Mutex()
    private val known = MutableStateFlow<Map<String, ICloudDevice>>(emptyMap())
    private val seen = HashMap<String, Long?>()
    private var sequence = 0

    // What this device's file said when it was last written, without the time, so a file that would say the same is not written again.
    private var lastShape: String? = null

    private val listing = MutableStateFlow<List<ICloudDevice>>(emptyList())

    /** The other devices, newest first, as of the last time the container was read. */
    public val devices: StateFlow<List<ICloudDevice>> get() = listing

    /** The name this device goes by for the others: the reader's choice, else what the device is. */
    public suspend fun ownName(): String = preferences.current().deviceName ?: identity.defaultName

    /** What the device is called when the reader has not named it. */
    public fun defaultName(): String = identity.defaultName

    /** What kind of device this is, for the icon. */
    public val ownPlatform: String get() = identity.platform

    /** Writes this device's file: its name and the newest chapters it read. */
    public suspend fun pushRecent(): Outcome<Unit> =
        lock.withLock {
            withContext(dispatchers.io) {
                val id = deviceId()
                val rows =
                    history.records
                        .first()
                        .filter { it.chapterId.isNotEmpty() }
                        .take(MAX_ROWS)
                        .map {
                            ReadingDto(
                                it.series.sourceId,
                                it.series.mangaId,
                                it.chapterId,
                                it.title,
                                it.chapterLabel,
                                it.progressFraction,
                                it.isNovel,
                                it.timestampEpochMillis,
                            )
                        }
                val name = ownName()

                fun fileAt(updatedAt: Long) =
                    RecentFile(
                        v = 1,
                        deviceId = id,
                        deviceName = name,
                        platform = identity.platform,
                        updatedAt = updatedAt,
                        history = rows,
                    )
                val shape = JSON.encodeToString(RecentFile.serializer(), fileAt(0L))
                if (shape == lastShape) return@withContext Outcome.Success(Unit)
                val file = fileAt(clock.now().toEpochMilliseconds())
                val local = workDir / "recent-${sequence++}.json"
                try {
                    fileSystem.createDirectories(workDir)
                    fileSystem.write(local) { writeUtf8(JSON.encodeToString(RecentFile.serializer(), file)) }
                    container.upload(local, nameOf(id)).also { if (it is Outcome.Success) lastShape = shape }
                } finally {
                    runCatching { fileSystem.delete(local, mustExist = false) }
                }
            }
        }

    /**
     * Reads the other devices' files that changed since the last read. [files] is the container's listing as the platform just gave
     * it, or null to ask for it. A file that cannot be read is left out and tried again on the next change.
     */
    public suspend fun refresh(files: List<ICloudFile>? = null) {
        lock.withLock {
            withContext(dispatchers.io) {
                val listed =
                    files ?: when (val result = container.list()) {
                        is Outcome.Success -> result.value
                        is Outcome.Failure -> return@withContext
                    }
                val own = nameOf(deviceId())
                val recent = listed.filter { it.name != own && isRecent(it.name) }
                var changed = false
                for (file in recent) {
                    if (seen.containsKey(file.name) && seen[file.name] == file.modifiedAtEpochMillis) continue
                    val device = read(file.name) ?: continue
                    known.update { it + (device.id to device) }
                    seen[file.name] = file.modifiedAtEpochMillis
                    changed = true
                }
                // A device whose file is gone from the container is gone from the list.
                val present = recent.mapTo(HashSet()) { it.name }
                val stale = seen.keys.filter { it !in present }
                if (stale.isNotEmpty()) {
                    stale.forEach(seen::remove)
                    known.update { all -> all.filterKeys { id -> nameOf(id) in present } }
                    changed = true
                }
                if (changed) listing.value = known.value.values.sortedByDescending { it.updatedAtEpochMillis }
            }
        }
    }

    private suspend fun read(name: String): ICloudDevice? {
        val local = workDir / "device-${sequence++}.json"
        return try {
            fileSystem.createDirectories(workDir)
            if (container.download(name, local) is Outcome.Failure) return null
            val file = JSON.decodeFromString(RecentFile.serializer(), fileSystem.read(local) { readUtf8() })
            val latest = file.history.firstOrNull()
            ICloudDevice(
                id = file.deviceId.ifEmpty { name },
                name = file.deviceName.ifBlank { "Device" },
                platform = file.platform,
                updatedAtEpochMillis = file.updatedAt,
                latest =
                    latest?.let {
                        DeviceReading(
                            it.sourceId,
                            it.mangaId,
                            it.chapterId,
                            it.title,
                            it.chapterLabel,
                            it.progress,
                            it.isNovel,
                        )
                    },
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            errorLog.record("A device file in iCloud could not be read: ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
            null
        } finally {
            runCatching { fileSystem.delete(local, mustExist = false) }
        }
    }

    private suspend fun deviceId(): String {
        preferences.current().deviceId?.let { return it }
        val created = newId()
        preferences.update { if (it.deviceId == null) it.copy(deviceId = created) else it }
        return preferences.current().deviceId ?: created
    }

    @Serializable
    private class ReadingDto(
        val sourceId: String,
        val mangaId: String,
        val chapterId: String,
        val title: String,
        val chapterLabel: String,
        val progress: Double,
        val isNovel: Boolean,
        val readAt: Long,
    )

    @Serializable
    private class RecentFile(
        val v: Int,
        val deviceId: String,
        val deviceName: String,
        val platform: String,
        val updatedAt: Long,
        val history: List<ReadingDto>,
    )

    internal companion object {
        const val PREFIX = "recent-"
        private const val MAX_ROWS = 5
        private const val ID_BYTES = 8
        private const val HEX = 16
        private const val BYTE_MASK = 0xFF
        private val JSON = Json { ignoreUnknownKeys = true }

        fun nameOf(deviceId: String): String = "$PREFIX$deviceId.json"

        fun isRecent(name: String): Boolean = name.startsWith(PREFIX) && name.endsWith(".json")
    }
}
