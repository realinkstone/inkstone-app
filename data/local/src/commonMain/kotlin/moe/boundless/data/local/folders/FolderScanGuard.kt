package moe.boundless.data.local.folders

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.random.Random

/**
 * Keeps one file, or one folder, from ending the app at every start. A scan can die in native code (a damaged archive, a huge listing),
 * which no catch can stop and which leaves no line in any log. So each step of a scan first writes a small marker naming the folder and
 * the file, and removes it when the step returns. A marker left by an earlier run means that run died inside the step: from then on that
 * file is skipped (until it changes), or, for a step that was not about one file, that folder is paused until it is scanned by hand. The
 * Error Log says which one it was, so the app keeps starting and every other folder and file keeps working.
 */
internal class FolderScanGuard(
    private val stateDir: Path,
    private val errorLog: ErrorLog,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val token: String = Random.nextLong().toULong().toString(HEX),
) {
    private val gate = Mutex()
    private var loaded = false
    private var steps = 0

    /** Refused files as `folderId`, `sourceKey`, `fingerprint`; a folder that was paused has an empty key. */
    private val refused = LinkedHashSet<Triple<String, String, String>>()

    suspend fun isFolderPaused(folderId: String): Boolean =
        gate.withLock {
            load()
            refused.any { it.first == folderId && it.second.isEmpty() }
        }

    suspend fun isFileRefused(
        folderId: String,
        sourceKey: String,
        fingerprint: String,
    ): Boolean =
        gate.withLock {
            load()
            refused.any { it.first == folderId && it.second == sourceKey && it.third == fingerprint }
        }

    /** A scan by hand lifts the pause of its folder. A refused file stays refused until it changes. */
    suspend fun forgiveFolder(folderId: String) {
        gate.withLock {
            load()
            if (refused.removeAll { it.first == folderId && it.second.isEmpty() }) save()
        }
    }

    /** Marks a step as running. [sourceKey] and [fingerprint] name the file, or are empty for a step on the whole folder. */
    suspend fun enter(
        folderId: String,
        sourceKey: String,
        fingerprint: String,
        what: String,
    ): Path? =
        gate.withLock {
            load()
            Breadcrumbs.note("Folder scan step: $what")
            steps += 1
            val marker = stateDir / "$STEP_PREFIX$token-$steps"
            try {
                fileSystem.createDirectories(stateDir)
                fileSystem.write(marker) { writeUtf8(listOf(folderId, sourceKey, fingerprint, what).joinToString("\n")) }
                marker
            } catch (_: IOException) {
                null
            }
        }

    fun leave(marker: Path?) {
        if (marker == null) return
        try {
            fileSystem.delete(marker, mustExist = false)
        } catch (_: IOException) {
            // A marker that stays would skip a good file at the next start; nothing more can be done here.
        }
    }

    /** Reads the refused list and turns the markers of runs that died into refusals. Under [gate]. */
    private fun load() {
        if (loaded) return
        loaded = true
        try {
            if (!fileSystem.exists(stateDir)) return
            val list = stateDir / REFUSED_FILE
            if (fileSystem.exists(list)) {
                for (line in fileSystem.read(list) { readUtf8() }.lineSequence()) {
                    val parts = line.split('\t')
                    if (parts.size == REFUSED_FIELDS) refused += Triple(parts[0], parts[1], parts[2])
                }
            }
            var added = false
            for (marker in fileSystem.list(stateDir)) {
                if (!marker.name.startsWith(STEP_PREFIX) || marker.name.startsWith("$STEP_PREFIX$token-")) continue
                val lines = runCatching { fileSystem.read(marker) { readUtf8() } }.getOrNull()?.lines().orEmpty()
                runCatching { fileSystem.delete(marker, mustExist = false) }
                if (lines.size < MARKER_FIELDS || lines[0].isBlank()) continue
                val (folderId, key, fingerprint, what) = lines
                if (refused.add(Triple(folderId, key, fingerprint))) {
                    added = true
                    errorLog.record(
                        if (key.isEmpty()) {
                            "The app was stopped while it did this in a watched folder: $what. " +
                                "That folder is paused; scan it by hand to try again. The other folders are not affected."
                        } else {
                            "The app was stopped while it did this with a file in a watched folder: $what. " +
                                "That file is skipped until it changes; everything else is not affected."
                        },
                        LogLevel.Error,
                    )
                }
            }
            if (added) save()
        } catch (_: IOException) {
            // With no state folder there is nothing to guard against.
        }
    }

    private fun save() {
        try {
            fileSystem.createDirectories(stateDir)
            val text = refused.joinToString("\n") { "${it.first}\t${it.second}\t${it.third}" }
            fileSystem.write(stateDir / REFUSED_FILE) { writeUtf8(text) }
        } catch (_: IOException) {
            // The refusal still holds for this run.
        }
    }

    private companion object {
        const val STEP_PREFIX = "step-"
        const val REFUSED_FILE = "refused.txt"
        const val REFUSED_FIELDS = 3
        const val MARKER_FIELDS = 4
        const val HEX = 16
    }
}
