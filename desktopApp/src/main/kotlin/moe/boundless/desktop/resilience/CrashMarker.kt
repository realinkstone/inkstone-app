package moe.boundless.desktop.resilience

import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.util.Properties
import java.util.stream.Collectors

/** What the marker said about the run before this one. */
internal data class PreviousRun(
    /** True when the marker was still there and nothing explains it: the app did not reach its clean exit. */
    val diedUnexpectedly: Boolean,
    /** When and with which version that run started, as the marker recorded it. For a marker that is explained, what explains it. */
    val detail: String?,
) {
    fun describe(): String =
        when {
            !diedUnexpectedly && detail != null -> "ended with the PC, not the app ($detail)"
            !diedUnexpectedly -> "ended cleanly, or there was none"
            detail != null -> "ended unexpectedly ($detail)"
            else -> "ended unexpectedly"
        }
}

/**
 * A file that exists exactly while the app runs. It is written at the start and removed at a clean exit, so a file still there at
 * the next start means the process was killed or crashed: an uncaught native fault, a driver reset, the task manager. The caller
 * claims the single instance first, so the marker of a second launch that hands over its link is never mistaken for a crash. Two
 * markers are not crashes: one older than the last start of Windows (a power loss or a blue screen ended that run, not the app), and
 * one whose process is still alive because it was closing as this one began. [end] leaves a marker that a later run wrote.
 */
internal class CrashMarker(
    private val file: Path,
    private val now: () -> Instant = Instant::now,
    private val pid: () -> Long = { ProcessHandle.current().pid() },
    private val bootedAt: () -> Instant? = { null },
    private val startedAt: (Long) -> Instant? = { null },
) {
    /** Reads what the last run left, then marks this run as started. */
    fun begin(version: String): PreviousRun {
        val previous = judge()
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            val text =
                Properties().apply {
                    setProperty("pid", pid().toString())
                    setProperty("started", now().toString())
                    setProperty("version", version)
                }
            Files.newBufferedWriter(file).use { text.store(it, null) }
        }
        return previous
    }

    /** Marks a clean exit. Safe to call twice. A marker that a later run wrote while this one was closing is that run's, so it stays. */
    fun end() {
        runCatching {
            val owner = runCatching { read()?.getProperty("pid")?.toLongOrNull() }.getOrNull()
            if (owner == null || owner == pid()) Files.deleteIfExists(file)
        }
    }

    private fun read(): Properties? =
        if (Files.exists(file)) Files.newBufferedReader(file).use { Properties().apply { load(it) } } else null

    private fun judge(): PreviousRun {
        if (!Files.exists(file)) return PreviousRun(false, null)
        val text = runCatching { read() }.getOrNull() ?: return PreviousRun(true, null)
        val explained = runCatching { explanation(text) }.getOrNull()
        return if (explained != null) PreviousRun(false, explained) else PreviousRun(true, runCatching { describe(text) }.getOrNull())
    }

    private fun explanation(text: Properties): String? {
        val started = Instant.parse(text.getProperty("started"))
        val boot = bootedAt()
        if (boot != null && started.isBefore(boot.minus(BOOT_SLACK))) return "it started before Windows last did"
        val owner = text.getProperty("pid")?.toLongOrNull()
        if (owner != null && owner != pid()) {
            val begun = startedAt(owner)
            if (begun != null && !begun.isAfter(started)) return "that run was still closing"
        }
        return null
    }

    /** Ends the marker when the JVM shuts down by any ordinary way: exit, the window closing, a log off. A crash never gets here. */
    fun endOnShutdown() {
        Runtime.getRuntime().addShutdownHook(Thread({ end() }, "crash-marker"))
    }

    private fun describe(text: Properties): String {
        val parts =
            listOf("started" to "started", "version" to "version").mapNotNull { (key, label) ->
                text.getProperty(key)?.let { "$label $it" }
            }
        return parts.joinToString(", ")
    }

    companion object {
        /** A run that started before Windows did, give or take the error of the tick count. */
        private val BOOT_SLACK: Duration = Duration.ofSeconds(10)

        /** When the process with id [pid] started, or null when there is no such process or Windows will not say. */
        fun startOf(pid: Long): Instant? = ProcessHandle.of(pid).flatMap { it.info().startInstant() }.orElse(null)
    }
}

/** The `hs_err` files the JVM writes when it dies in native code, and the care of them. */
internal object CrashFiles {
    /** How many of them are kept. */
    const val KEEP = 5

    private fun isCrashFile(path: Path): Boolean {
        val name = path.fileName.toString()
        return name.startsWith("hs_err_") && (name.endsWith(".log") || name.endsWith(".mdmp"))
    }

    /** The crash files in [directory], newest first. */
    fun list(directory: Path): List<Path> =
        runCatching {
            Files.list(directory).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) && isCrashFile(it) }
                    .collect(Collectors.toList())
                    .sortedByDescending { Files.getLastModifiedTime(it) }
            }
        }.getOrDefault(emptyList())

    /** Deletes all but the newest [keep] of them, and returns what it deleted. */
    fun prune(
        directory: Path,
        keep: Int = KEEP,
    ): List<Path> = list(directory).drop(keep).filter { runCatching { Files.deleteIfExists(it) }.getOrDefault(false) }

    /**
     * The JVM writes its file beside the launcher (`$ROOTDIR` of the launcher), which is not the data folder: a per user install is
     * `Programs\Reader`, the data is in `Boundless`. This moves the files over so the owner finds them in one place.
     */
    fun gather(
        from: Path,
        to: Path,
    ) {
        if (runCatching { Files.isSameFile(from, to) }.getOrDefault(false)) return
        for (file in list(from)) {
            runCatching {
                Files.createDirectories(to)
                Files.move(file, to.resolve(file.fileName), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    /** The folder the JVM option points at: the one that holds the launcher of the installed app, or null when not run from an install. */
    fun launcherFolder(properties: Properties = System.getProperties()): Path? =
        properties
            .getProperty("jpackage.app-path")
            ?.takeIf { it.isNotBlank() }
            ?.let {
                runCatching {
                    java.nio.file.Paths
                        .get(it)
                        .parent
                }.getOrNull()
            }
}
