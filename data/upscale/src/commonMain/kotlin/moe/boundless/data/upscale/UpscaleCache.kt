package moe.boundless.data.upscale

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/** What the upscaler learned about a source the last time it opened one: its size, and why it made no output when it did not. */
@Serializable
public data class UpscaleSourceInfo(
    val width: Int? = null,
    val height: Int? = null,
    val skip: UpscaleSkip? = null,
)

/**
 * The disk cache of upscaled pictures, one JPEG for each source address under [root], which the system may purge because every entry can
 * be made again. The listing of the folder is read once into memory, so a row that is being drawn can ask whether a picture is there
 * ([lookup]) and be answered in the same frame. Beside the outputs, `sources.json` remembers the size of each source and any reason it was
 * skipped, so a cover that is already sharp is not downloaded and decoded in every session just to learn that again.
 */
public class UpscaleCache(
    private val fileSystem: FileSystem,
    private val root: Path,
    private val clock: () -> Long,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private class Entry(
        var bytes: Long,
        var usedAt: Long,
    )

    private val lock = Mutex()
    private val outputs = HashMap<String, Entry>()
    private var sources = HashMap<String, UpscaleSourceInfo>()
    private var loaded = false
    private val json = Json { ignoreUnknownKeys = true }

    public val isLoaded: Boolean get() = loaded

    private val dir: Path get() = root / DIR_NAME

    /** Reads the folder. Safe to call again; later calls do nothing. */
    public suspend fun ensureLoaded() {
        if (loaded) return
        lock.withLock {
            if (loaded) return
            runCatching {
                fileSystem.createDirectories(dir)
                for (path in fileSystem.list(dir)) {
                    val name = path.name
                    if (!name.endsWith(EXTENSION)) {
                        if (name.endsWith(".tmp")) fileSystem.delete(path)
                        continue
                    }
                    val meta = fileSystem.metadataOrNull(path) ?: continue
                    outputs[name.removeSuffix(EXTENSION)] = Entry(meta.size ?: 0L, meta.lastModifiedAtMillis ?: 0L)
                }
                val file = dir / SOURCES
                if (fileSystem.exists(file)) {
                    val text = fileSystem.read(file) { readUtf8() }
                    sources = HashMap(json.decodeFromString<Map<String, UpscaleSourceInfo>>(text))
                }
            }
            loaded = true
        }
    }

    /** The upscaled copy of [url], or null: none yet, or the listing has not been read. Counts as a use. */
    public fun lookup(url: String): Path? {
        if (!loaded) return null
        val key = keyFor(url)
        val entry = outputs[key] ?: return null
        entry.usedAt = clock()
        return fileOf(key)
    }

    public fun sourceInfo(url: String): UpscaleSourceInfo? = sources[keyFor(url)]

    /** Keeps [bytes] as the upscaled copy of [url] and returns where it is. Past the limit the least recently used copies go. */
    public suspend fun write(
        url: String,
        bytes: ByteArray,
    ): Path? {
        ensureLoaded()
        return lock.withLock {
            val key = keyFor(url)
            val target = fileOf(key)
            val temporary = dir / "$key.tmp"
            val ok =
                runCatching {
                    fileSystem.createDirectories(dir)
                    fileSystem.write(temporary) { write(bytes) }
                    fileSystem.atomicMove(temporary, target)
                }.isSuccess
            if (!ok) {
                runCatching { fileSystem.delete(temporary) }
                return@withLock null
            }
            outputs[key] = Entry(bytes.size.toLong(), clock())
            trim()
            target
        }
    }

    public suspend fun recordSource(
        url: String,
        info: UpscaleSourceInfo,
    ) {
        ensureLoaded()
        lock.withLock {
            if (sources.size >= MAX_SOURCE_ENTRIES) sources.clear()
            sources[keyFor(url)] = info
            saveSources()
        }
    }

    /** Drops the copy of [url], e.g. when it failed to decode, so the original is shown. */
    public suspend fun remove(url: String) {
        ensureLoaded()
        lock.withLock {
            val key = keyFor(url)
            if (outputs.remove(key) != null) runCatching { fileSystem.delete(fileOf(key)) }
        }
    }

    public suspend fun sizeBytes(): Long {
        ensureLoaded()
        return lock.withLock { outputs.values.sumOf { it.bytes } }
    }

    public suspend fun clear() {
        ensureLoaded()
        lock.withLock {
            for (key in outputs.keys) runCatching { fileSystem.delete(fileOf(key)) }
            outputs.clear()
            sources.clear()
            runCatching { fileSystem.delete(dir / SOURCES) }
        }
    }

    private fun trim() {
        var total = outputs.values.sumOf { it.bytes }
        if (total <= maxBytes) return
        val goal = maxBytes * TRIM_TO / 100
        // Pairs, not the map's own entries: Kotlin/Native throws when an entry is read after its key was removed.
        for ((key, entry) in outputs.map { it.key to it.value }.sortedBy { it.second.usedAt }) {
            if (total <= goal) break
            runCatching { fileSystem.delete(fileOf(key)) }
            outputs.remove(key)
            total -= entry.bytes
        }
    }

    private fun saveSources() {
        runCatching {
            fileSystem.createDirectories(dir)
            val temporary = dir / "$SOURCES.tmp"
            fileSystem.sink(temporary).buffer().use { it.writeUtf8(json.encodeToString(sources)) }
            fileSystem.atomicMove(temporary, dir / SOURCES)
        }
    }

    private fun fileOf(key: String): Path = dir / "$key$EXTENSION"

    public companion object {
        /** Part of every key: bumped when the model or the output format changes, so old outputs stop matching instead of being reused. */
        public const val KEY_VERSION: String = "animevideov3-x2-v1"
        public const val DEFAULT_MAX_BYTES: Long = 512L * 1024 * 1024
        private const val MAX_SOURCE_ENTRIES = 5000
        private const val TRIM_TO = 90
        private const val DIR_NAME = "upscaled"
        private const val EXTENSION = ".jpg"
        private const val SOURCES = "sources.json"

        public fun keyFor(url: String): String = "$KEY_VERSION|$url".encodeUtf8().sha1().hex()
    }
}
