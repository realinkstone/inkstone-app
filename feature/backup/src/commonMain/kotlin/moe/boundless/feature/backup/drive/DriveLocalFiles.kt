package moe.boundless.feature.backup.drive

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.local.LocalPack
import moe.boundless.data.local.LocalPackRestore
import okio.FileSystem
import okio.IOException
import okio.Path

/** How many titles of Local Files there are, and about how many bytes they take. */
public data class LocalFilesSummary(
    val titles: Int,
    val bytes: Long,
)

/** What a pass over the local files did: [done] moved, [unchanged] left as they were, [failed] that did not, with the first reason. */
public data class LocalSyncReport(
    val done: Int,
    val unchanged: Int,
    val failed: Int,
    val firstError: String?,
)

/**
 * The files of Local Files in the reader's Google Drive folder, beside the backup: one zip per title and a small list that says
 * which zip is which title and what it was when it was written. A title whose signature has not changed is not sent again; a restore
 * only adds titles this device does not have. Each zip is made in the work folder and removed whatever happens.
 */
internal class DriveLocalFiles(
    private val pack: LocalPack,
    private val store: DriveStore,
    private val workDir: Path,
    private val errorLog: ErrorLog,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    suspend fun onDevice(): LocalFilesSummary {
        val entries = pack.entries()
        return LocalFilesSummary(entries.size, entries.sumOf { it.bytes })
    }

    /** What the list in Drive says, or null when there is none or it cannot be read. */
    suspend fun inDrive(): LocalFilesSummary? {
        val manifest = (readManifest() as? Outcome.Success)?.value ?: return null
        if (manifest.titles.isEmpty()) return null
        return LocalFilesSummary(manifest.titles.size, manifest.titles.sumOf { it.bytes })
    }

    suspend fun backUp(progress: (String) -> Unit): Outcome<LocalSyncReport> {
        val previous =
            when (val read = readManifest()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val entries = pack.entries()
        val kept = ArrayList<Title>()
        var done = 0
        var unchanged = 0
        var failed = 0
        var firstError: String? = null
        for ((index, entry) in entries.withIndex()) {
            val file = fileNameOf(entry.id)
            val old = previous.titles.firstOrNull { it.id == entry.id && it.file == file }
            if (old != null && old.signature == entry.signature) {
                kept += old
                unchanged += 1
                continue
            }
            progress("Local files ${index + 1} of ${entries.size}: ${entry.title}")
            Breadcrumbs.note("Drive: packing and sending a Local Files title (${entry.bytes / (1024 * 1024)} MB)")
            val target = tempFile()
            try {
                val packed = pack.pack(entry.id, target)
                val sent = if (packed is Outcome.Success) store.upload(target, file) else packed
                if (sent is Outcome.Failure) {
                    failed += 1
                    if (firstError == null) firstError = "${entry.title}: ${sent.error.message}"
                    errorLog.record("Local files to Google Drive: ${entry.title}: ${sent.error.message}", LogLevel.Warning)
                    if (old != null) kept += old
                } else {
                    done += 1
                    kept += Title(entry.id, entry.title, entry.bytes, entry.signature, file)
                }
            } finally {
                discard(target)
            }
        }
        if (kept != previous.titles) {
            val list = tempFile()
            try {
                fileSystem.write(list) { writeUtf8(JSON.encodeToString(Manifest.serializer(), Manifest(titles = kept))) }
                val sent = store.upload(list, MANIFEST_NAME)
                if (sent is Outcome.Failure) {
                    return Outcome.Failure(
                        AppError.Storage("Could not update the Local Files list in Google Drive: ${sent.error.message}"),
                    )
                }
            } finally {
                discard(list)
            }
        }
        return Outcome.Success(LocalSyncReport(done, unchanged, failed, firstError))
    }

    suspend fun restore(progress: (String) -> Unit): Outcome<LocalSyncReport> {
        val manifest =
            when (val read = readManifest()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        var done = 0
        var unchanged = 0
        var failed = 0
        var firstError: String? = null
        for ((index, title) in manifest.titles.withIndex()) {
            if (pack.has(title.id)) {
                unchanged += 1
                continue
            }
            progress("Local files ${index + 1} of ${manifest.titles.size}: ${title.title}")
            Breadcrumbs.note("Drive: fetching and unpacking a Local Files title (${title.bytes / (1024 * 1024)} MB)")
            val target = tempFile()
            try {
                val fetched = store.download(title.file, target)
                val result = if (fetched is Outcome.Success) pack.restore(target) else fetched
                when {
                    result is Outcome.Failure -> {
                        failed += 1
                        if (firstError == null) firstError = "${title.title}: ${result.error.message}"
                        errorLog.record("Local files from Google Drive: ${title.title}: ${result.error.message}", LogLevel.Warning)
                    }

                    result is Outcome.Success && result.value == LocalPackRestore.AlreadyHere -> {
                        unchanged += 1
                    }

                    else -> {
                        done += 1
                    }
                }
            } finally {
                discard(target)
            }
        }
        return Outcome.Success(LocalSyncReport(done, unchanged, failed, firstError))
    }

    private suspend fun readManifest(): Outcome<Manifest> {
        val target = tempFile()
        try {
            return when (val fetched = store.download(MANIFEST_NAME, target)) {
                is Outcome.Failure -> {
                    if (fetched.error is AppError.NotFound) Outcome.Success(Manifest()) else fetched
                }

                is Outcome.Success -> {
                    try {
                        Outcome.Success(JSON.decodeFromString(Manifest.serializer(), fileSystem.read(target) { readUtf8() }))
                    } catch (_: Exception) {
                        Outcome.Failure(AppError.InvalidInput("The Local Files list in Google Drive could not be read."))
                    }
                }
            }
        } finally {
            discard(target)
        }
    }

    private fun tempFile(): Path {
        fileSystem.createDirectories(workDir)
        return workDir / "drive-local-${kotlin.random.Random.nextLong().toULong().toString(16)}.tmp"
    }

    private fun discard(path: Path) {
        try {
            fileSystem.delete(path, mustExist = false)
        } catch (e: IOException) {
            errorLog.record("A temporary Drive file could not be removed: ${e.message ?: e}", LogLevel.Warning)
        }
    }

    @Serializable
    private data class Manifest(
        val version: Int = 1,
        val titles: List<Title> = emptyList(),
    )

    @Serializable
    private data class Title(
        val id: String,
        val title: String,
        val bytes: Long,
        val signature: String,
        val file: String,
    )

    private companion object {
        const val MANIFEST_NAME = "boundless-local-files.json"
        val JSON = Json { ignoreUnknownKeys = true }

        /** A stable name for a title's zip: a 64 bit FNV-1a hash of its id, so any id is a safe file name. */
        fun fileNameOf(id: String): String {
            var hash = 0xcbf29ce484222325uL
            for (byte in id.encodeToByteArray()) hash = (hash xor byte.toUByte().toULong()) * 0x100000001b3uL
            return "boundless-local-${hash.toString(16)}.zip"
        }
    }
}
