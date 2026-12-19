package moe.boundless.core.diagnostics

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock
import kotlin.time.Instant

/** What the system said about how the last run ended, when the platform says anything (Android does; Apple tells later, through MetricKit). */
public data class OsExit(
    /** A sentence: the reason, the signal, the memory the app held. */
    val description: String,
    /** True for a crash or a hang, false for a quiet reclaim such as a background kill. */
    val severe: Boolean,
    /** More the system kept, such as the stack of a hang, or null. */
    val detail: String? = null,
)

/** How the last run of the app ended, as the sentinel file saw it. */
public data class PreviousRun(
    /** The last state the app wrote: foreground, background or exit. */
    val state: String,
    val startedAtEpochMillis: Long,
    val lastSeenEpochMillis: Long,
) {
    /** The app was in front when it ended with no goodbye: a crash, the system killing it, or being closed from the app switcher. */
    val endedWhileOpen: Boolean get() = state == FOREGROUND

    internal companion object {
        const val FOREGROUND = "foreground"
        const val BACKGROUND = "background"
        const val EXIT = "exit"
    }
}

/**
 * Finds out that the last run ended badly, which no log line can: a process that is killed cannot write. A small sentinel file says
 * whether the app was in front ("foreground"), behind other apps ("background") or finished ("exit"). At launch a sentinel still
 * saying "foreground" means the run ended with no goodbye. [report] then writes one Error Log entry with what the system said (when it
 * says), when the app was last seen, and the last steps the app took (the [FileBreadcrumbs] trail): the line a report was missing.
 */
public class CrashWatch(
    private val fileSystem: FileSystem,
    private val file: Path,
    private val clock: Clock,
    private val log: ErrorLog,
    private val trail: FileBreadcrumbs,
) {
    /**
     * Reads how the last run ended and marks this run. Call once at launch, before [report]. [inFront] is false when the process was
     * started with no screen (background work): ending then is not a crash of anything the reader was using.
     */
    public fun begin(inFront: Boolean = true): PreviousRun? {
        val previous = read()
        started = clock.now().toEpochMilliseconds()
        write(if (inFront) PreviousRun.FOREGROUND else PreviousRun.BACKGROUND, started, started)
        return previous
    }

    /** Writes the Error Log entry for the end of the last run, if it ended badly. [os] is what the system said about it, or null. */
    public fun report(
        previous: PreviousRun?,
        os: OsExit? = null,
    ) {
        if (previous == null) return
        if (os == null && !previous.endedWhileOpen) return
        val open = previous.endedWhileOpen
        val steps =
            trail.since(previous.startedAtEpochMillis).joinToString("\n") { "  ${timeOf(it.epochMillis)} ${it.text}" }
        val message =
            buildString {
                if (os != null) {
                    append("The system ended the app: ${os.description}. ")
                    append(if (open) "It was open at the time" else "It was in the background")
                } else {
                    append(
                        "The app ended while it was open, with no reason given. A crash inside a system library, the system running out of memory or closing the app from the app switcher all look like this",
                    )
                }
                append(" (last seen ${stamp(previous.lastSeenEpochMillis)}, running since ${stamp(previous.startedAtEpochMillis)}).")
                append(if (steps.isEmpty()) "\nNo steps were noted in that run." else "\nWhat the app was doing:\n$steps")
                os?.detail?.let { append("\n").append(it) }
            }
        log.record(message, if (open || os?.severe == true) LogLevel.Error else LogLevel.Warning)
    }

    /** The app came to the front. */
    public fun foreground(): Unit = write(PreviousRun.FOREGROUND, started, clock.now().toEpochMilliseconds())

    /** The app went behind other apps: if the system ends it now, that is not a crash. */
    public fun background(): Unit = write(PreviousRun.BACKGROUND, started, clock.now().toEpochMilliseconds())

    /** The app is finishing normally (desktop close, an exit the app chose). */
    public fun exit(): Unit = write(PreviousRun.EXIT, started, clock.now().toEpochMilliseconds())

    private var started: Long = clock.now().toEpochMilliseconds()

    private fun read(): PreviousRun? =
        try {
            if (!fileSystem.exists(file)) {
                null
            } else {
                val parts = fileSystem.read(file) { readUtf8() }.trim().split(' ')
                PreviousRun(parts[0], parts[1].toLong(), parts[2].toLong())
            }
        } catch (_: Exception) {
            null
        }

    private fun write(
        state: String,
        startedAt: Long,
        seenAt: Long,
    ) {
        try {
            fileSystem.createDirectories(file.parent ?: return)
            fileSystem.write(file) { writeUtf8("$state $startedAt $seenAt") }
        } catch (_: IOException) {
            // Without the sentinel the next launch just cannot tell; nothing else depends on it.
        }
    }

    private fun timeOf(epochMillis: Long): String = stamp(epochMillis).substringAfter(' ').removeSuffix(" UTC")

    private fun stamp(epochMillis: Long): String =
        Instant
            .fromEpochMilliseconds(epochMillis)
            .toString()
            .replace('T', ' ')
            .substringBefore('.')
            .removeSuffix("Z") + " UTC"
}
