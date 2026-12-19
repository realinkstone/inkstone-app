package moe.boundless.kmp.tts

import android.content.Context
import android.os.ParcelFileDescriptor
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import moe.boundless.data.tts.NeuralPacks
import moe.boundless.data.tts.Pcm
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * The neural voices on Android through sherpa-onnx, the counterpart of the Apple `SwiftNeuralVoice`: each pack (Kokoro, Pocket, Supertonic,
 * or one Piper voice) downloads its files on demand into the app's files, and makes sound one sentence at a time. A pack is installed once
 * its `.complete` marker exists, which is written last, so a stopped download is never taken for a finished one. Piper voices share one
 * espeak data folder, so only the first brings it. One model is held in memory at a time.
 */
internal class AndroidNeuralVoices(
    context: Context,
) {
    private val root = File(context.filesDir, "Voices")
    private val http = OkHttpClient()
    private val lock = Any()
    private var loaded: Pair<String, OfflineTts>? = null

    private fun dir(pack: String) = File(root, pack)

    private fun espeak(): File {
        val kokoro = File(dir(KOKORO), "espeak-ng-data")
        return if (File(kokoro, "phontab").exists()) kokoro else File(root, "espeak-ng-data")
    }

    private fun kind(pack: String) =
        when (pack) {
            KOKORO -> Kind.Kokoro
            POCKET -> Kind.Pocket
            SUPERTONIC -> Kind.Supertonic
            else -> Kind.Piper
        }

    private enum class Kind { Kokoro, Pocket, Supertonic, Piper }

    fun isInstalled(pack: String): Boolean = File(dir(pack), ".complete").exists()

    fun remove(pack: String) {
        synchronized(lock) { if (loaded?.first == pack) loaded = null }
        dir(pack).deleteRecursively()
    }

    // ---- download

    /** Downloads [pack], reporting 0 to 1. Returns null on success or the reason it failed. */
    suspend fun download(
        pack: String,
        onProgress: (Double) -> Unit,
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                val target = dir(pack).apply { mkdirs() }
                when (kind(pack)) {
                    Kind.Pocket -> archive(target, "sherpa-onnx-pocket-tts-int8-2026-01-26", 98_336_520L, onProgress)
                    Kind.Supertonic -> archive(target, "sherpa-onnx-supertonic-3-tts-int8-2026-05-11", 128_774_318L, onProgress)
                    else -> repository(pack, target, onProgress)
                }
                File(target, ".complete").writeText("")
                onProgress(1.0)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "The download failed: ${e.message ?: e::class.simpleName}"
            }
        }

    // One archive from the sherpa-onnx releases: downloaded with a bar that follows its bytes, then unpacked.
    private fun archive(
        target: File,
        name: String,
        size: Long,
        onProgress: (Double) -> Unit,
    ) {
        val temp = File.createTempFile("voice", ".tar.bz2", target.parentFile)
        try {
            fetch("https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$name.tar.bz2", temp) { written ->
                onProgress(minOf(written.toDouble() / size * 0.92, 0.92))
            }
            extract(temp, target)
        } finally {
            temp.delete()
        }
    }

    private class Job(
        val path: String,
        val dest: File,
        val size: Long,
    )

    private suspend fun repository(
        pack: String,
        target: File,
        onProgress: (Double) -> Unit,
    ) {
        val repo = if (pack == KOKORO) KOKORO_REPO else "csukuangfj/vits-piper-${pack.removePrefix("piper-")}"
        val listing = tree(repo, null)
        val names = if (pack == KOKORO) KOKORO_FILES else listOf("${pack.removePrefix("piper-")}.onnx", "tokens.txt")
        val jobs = names.map { n -> Job(n, File(target, n), listing.firstOrNull { it.first == n }?.second ?: 500_000L) }.toMutableList()
        if (pack == KOKORO) {
            tree(repo, "espeak-ng-data").forEach { jobs += Job(it.first, File(target, it.first), it.second) }
        } else if (!File(espeak(), "phontab").exists()) {
            tree(repo, "espeak-ng-data").forEach { jobs += Job(it.first, File(root, it.first), it.second) }
        }
        val total = jobs.sumOf { it.size }.toDouble()
        val done = AtomicLong(0)
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            jobs
                .map { job ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            if (!job.dest.exists()) {
                                job.dest.parentFile?.mkdirs()
                                val temp = File(job.dest.path + ".part")
                                fetch("https://huggingface.co/$repo/resolve/main/${job.path}", temp) { }
                                job.dest.delete()
                                if (!temp.renameTo(job.dest)) throw IOException("Could not keep ${job.path}.")
                            }
                            onProgress(minOf(done.addAndGet(job.size) / total, 0.999))
                        }
                    }
                }.awaitAll()
        }
    }

    private fun tree(
        repo: String,
        path: String?,
    ): List<Pair<String, Long>> {
        val url = "https://huggingface.co/api/models/$repo/tree/main" + (path?.let { "/$it?recursive=true" } ?: "")
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The file list answered ${response.code}.")
            val items = JSONArray(response.body!!.string())
            return (0 until items.length()).mapNotNull { i ->
                val item = items.getJSONObject(i)
                if (item.optString("type") != "file") null else item.getString("path") to item.optLong("size", 1_000L)
            }
        }
    }

    private fun fetch(
        url: String,
        into: File,
        onBytes: (Long) -> Unit,
    ) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The server answered ${response.code}.")
            into.parentFile?.mkdirs()
            var written = 0L
            response.body!!.byteStream().use { input ->
                into.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onBytes(written)
                    }
                }
            }
        }
    }

    private fun extract(
        archive: File,
        destination: File,
    ) {
        val reader = Archive.readNew()
        try {
            Archive.readSupportFilterAll(reader)
            Archive.readSupportFormatTar(reader)
            Archive.readOpenFileName(reader, archive.path.encodeToByteArray(), 65_536L)
            while (true) {
                val entry = Archive.readNextHeader(reader)
                if (entry == 0L) break
                if (ArchiveEntry.filetype(entry) != ArchiveEntry.AE_IFREG) continue
                val name = ArchiveEntry.pathnameUtf8(entry) ?: continue
                // The archives hold one folder; its files go straight into the pack's own.
                val relative = name.substringAfter('/', name)
                if (relative.isEmpty() || relative.contains("..")) continue
                val file = File(destination, relative)
                file.parentFile?.mkdirs()
                ParcelFileDescriptor.open(file, MODE).use { fd -> Archive.readDataIntoFd(reader, fd.fd) }
            }
        } finally {
            runCatching { Archive.readClose(reader) }
            runCatching { Archive.readFree(reader) }
        }
    }

    // ---- synthesis

    /** The sound of [text] by speaker [sid] of [pack] at [speed] times, or empty when the pack cannot be loaded. Blocks. */
    fun synthesize(
        text: String,
        pack: String,
        sid: Int,
        voice: String,
        speed: Float,
    ): Pcm {
        if (!isInstalled(pack)) return Pcm(FloatArray(0), RATE)
        val tts = engine(pack) ?: return Pcm(FloatArray(0), RATE)
        val audio =
            synchronized(lock) {
                when (kind(pack)) {
                    Kind.Pocket -> {
                        var config =
                            GenerationConfig(speed = speed, sid = 0, extra = mapOf("max_reference_audio_len" to "10.0", "seed" to "42"))
                        referenceOf(voice)?.let { (samples, rate) ->
                            config =
                                GenerationConfig(
                                    speed = speed,
                                    sid = 0,
                                    referenceAudio = samples,
                                    referenceSampleRate = rate,
                                    extra = config.extra,
                                )
                        }
                        tts.generateWithConfig(text, config)
                    }

                    Kind.Supertonic -> {
                        tts.generateWithConfig(text, GenerationConfig(speed = speed, sid = sid, numSteps = 5))
                    }

                    else -> {
                        tts.generate(text, sid, speed)
                    }
                }
            }
        return Pcm(audio.samples, audio.sampleRate)
    }

    /** Loads the model of [pack] ahead of the first sentence. */
    fun warmUp(pack: String) {
        if (isInstalled(pack)) engine(pack)
    }

    private fun engine(pack: String): OfflineTts? =
        synchronized(lock) {
            loaded?.takeIf { it.first == pack }?.let { return it.second }
            loaded = null
            val d = dir(pack).path
            val model =
                when (kind(pack)) {
                    Kind.Kokoro -> {
                        OfflineTtsModelConfig(
                            kokoro =
                                OfflineTtsKokoroModelConfig(
                                    model = "$d/model.int8.onnx",
                                    voices = "$d/voices.bin",
                                    tokens = "$d/tokens.txt",
                                    dataDir = espeak().path,
                                    lexicon = "$d/lexicon-us-en.txt,$d/lexicon-zh.txt",
                                ),
                            numThreads = THREADS,
                        )
                    }

                    Kind.Pocket -> {
                        OfflineTtsModelConfig(
                            pocket =
                                OfflineTtsPocketModelConfig(
                                    lmFlow = "$d/lm_flow.int8.onnx",
                                    lmMain = "$d/lm_main.int8.onnx",
                                    encoder = "$d/encoder.onnx",
                                    decoder = "$d/decoder.int8.onnx",
                                    textConditioner = "$d/text_conditioner.onnx",
                                    vocabJson = "$d/vocab.json",
                                    tokenScoresJson = "$d/token_scores.json",
                                ),
                            numThreads = THREADS,
                        )
                    }

                    Kind.Supertonic -> {
                        OfflineTtsModelConfig(
                            supertonic =
                                OfflineTtsSupertonicModelConfig(
                                    durationPredictor = "$d/duration_predictor.int8.onnx",
                                    textEncoder = "$d/text_encoder.int8.onnx",
                                    vectorEstimator = "$d/vector_estimator.int8.onnx",
                                    vocoder = "$d/vocoder.int8.onnx",
                                    ttsJson = "$d/tts.json",
                                    unicodeIndexer = "$d/unicode_indexer.bin",
                                    voiceStyle = "$d/voice.bin",
                                ),
                            numThreads = THREADS,
                        )
                    }

                    Kind.Piper -> {
                        OfflineTtsModelConfig(
                            vits =
                                OfflineTtsVitsModelConfig(
                                    model = "$d/${pack.removePrefix("piper-")}.onnx",
                                    tokens = "$d/tokens.txt",
                                    dataDir = espeak().path,
                                ),
                            numThreads = THREADS,
                        )
                    }
                }
            val made = runCatching { OfflineTts(assetManager = null, config = OfflineTtsConfig(model = model)) }.getOrNull() ?: return null
            loaded = pack to made
            made
        }

    // The recording a Pocket voice speaks in: kept in the pack's folder after the first use. Blocks while it comes down.
    private fun referenceOf(voice: String): Pair<FloatArray, Int>? {
        val file = File(dir(POCKET), "voices/$voice.wav")
        if (!file.exists()) {
            runCatching {
                val temp = File(file.path + ".part")
                fetch("https://huggingface.co/kyutai/tts-voices/resolve/main/vctk/${voice}_023_enhanced.wav", temp) { }
                file.delete()
                temp.renameTo(file)
            }
        }
        return if (file.exists()) readWave(file) else null
    }

    // A 16 bit mono wave file as floats and its sample rate.
    private fun readWave(file: File): Pair<FloatArray, Int>? {
        val bytes = file.readBytes()
        if (bytes.size < 44) return null
        val rate =
            (bytes[24].toInt() and 0xFF) or ((bytes[25].toInt() and 0xFF) shl 8) or ((bytes[26].toInt() and 0xFF) shl 16) or
                ((bytes[27].toInt() and 0xFF) shl 24)
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val id = String(bytes, offset, 4)
            val length =
                (bytes[offset + 4].toInt() and 0xFF) or ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
                    ((bytes[offset + 6].toInt() and 0xFF) shl 16) or ((bytes[offset + 7].toInt() and 0xFF) shl 24)
            if (id == "data") {
                val start = offset + 8
                val count = minOf(length, bytes.size - start) / 2
                val samples =
                    FloatArray(count) { i ->
                        ((bytes[start + 2 * i + 1].toInt() shl 8) or (bytes[start + 2 * i].toInt() and 0xFF)).toShort() /
                            32768f
                    }
                return samples to rate
            }
            offset += 8 + length
        }
        return null
    }

    private companion object {
        const val KOKORO = "kokoro"
        const val POCKET = "pocket"
        const val SUPERTONIC = "supertonic"
        const val KOKORO_REPO = "csukuangfj/kokoro-int8-multi-lang-v1_0"
        val KOKORO_FILES = listOf("tokens.txt", "lexicon-us-en.txt", "lexicon-gb-en.txt", "lexicon-zh.txt", "voices.bin", "model.int8.onnx")
        const val RATE = 24_000
        const val THREADS = 4
        const val PARALLEL = 8
        const val MODE = ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY
    }
}
