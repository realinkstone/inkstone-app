package moe.boundless.data.upscale

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

/** [UpscaleStateStore] in a small JSON file, which a clear of the picture cache leaves alone. */
public class FileUpscaleStateStore(
    private val fileSystem: FileSystem,
    private val file: Path,
) : UpscaleStateStore {
    @Serializable
    private data class Stored(
        val msPerTile: Int? = null,
        val gpu: Boolean = false,
        val probeUnfinished: Boolean = false,
    )

    private val json = Json { ignoreUnknownKeys = true }

    private fun read(): Stored = runCatching { json.decodeFromString<Stored>(fileSystem.read(file) { readUtf8() }) }.getOrDefault(Stored())

    private fun write(value: Stored) {
        runCatching {
            file.parent?.let { fileSystem.createDirectories(it) }
            val temporary = file.parent?.resolve("${file.name}.tmp") ?: return
            fileSystem.write(temporary) { writeUtf8(json.encodeToString(Stored.serializer(), value)) }
            fileSystem.atomicMove(temporary, file)
        }
    }

    override suspend fun benchmark(): UpscaleBenchmark? =
        read().let { stored -> stored.msPerTile?.let { UpscaleBenchmark(it, stored.gpu) } }

    override suspend fun saveBenchmark(benchmark: UpscaleBenchmark) {
        write(read().copy(msPerTile = benchmark.msPerTile, gpu = benchmark.gpu))
    }

    override suspend fun gpuProbeUnfinished(): Boolean = read().probeUnfinished

    override suspend fun setGpuProbeUnfinished(started: Boolean) {
        write(read().copy(probeUnfinished = started))
    }
}
