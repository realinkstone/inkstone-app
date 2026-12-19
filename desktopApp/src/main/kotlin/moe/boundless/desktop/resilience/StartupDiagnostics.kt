package moe.boundless.desktop.resilience

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit

/** One video adapter as Windows lists it. */
internal data class GpuFacts(
    val name: String,
    val driverVersion: String?,
    val driverDate: String?,
)

/** What Windows says about the machine, from one WMI query. Every field may be missing. */
internal data class MachineFacts(
    val windows: String? = null,
    val cpu: String? = null,
    val ramBytes: Long? = null,
    val gpus: List<GpuFacts> = emptyList(),
    /** True when the query gave no answer: PowerShell is missing, failed or was too slow. */
    val failed: Boolean = false,
)

/** The one PowerShell query for [MachineFacts] and the reading of its answer. */
internal object MachineQuery {
    const val TIMEOUT_SECONDS = 12L

    /** The script, one `key=value` line per fact and one `gpu=name|driver|date` line per adapter. */
    val script: String =
        """
        ${'$'}ErrorActionPreference = 'SilentlyContinue'
        ${'$'}os = Get-CimInstance Win32_OperatingSystem
        ${'$'}cs = Get-CimInstance Win32_ComputerSystem
        ${'$'}cpu = Get-CimInstance Win32_Processor | Select-Object -First 1
        'os=' + ${'$'}os.Caption + ' ' + ${'$'}os.Version + ' build ' + ${'$'}os.BuildNumber
        'cpu=' + ${'$'}cpu.Name.Trim() + ' (' + ${'$'}cpu.NumberOfCores + ' cores, ' + ${'$'}cpu.NumberOfLogicalProcessors + ' threads)'
        'ram=' + ${'$'}cs.TotalPhysicalMemory
        Get-CimInstance Win32_VideoController | ForEach-Object {
            ${'$'}date = if (${'$'}_.DriverDate) { ${'$'}_.DriverDate.ToString('yyyy-MM-dd') } else { '' }
            'gpu=' + ${'$'}_.Name + '|' + ${'$'}_.DriverVersion + '|' + ${'$'}date
        }
        """.trimIndent()

    /** The command line that runs [script] without a profile, a prompt or quoting trouble. */
    fun command(): List<String> =
        listOf(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-ExecutionPolicy",
            "Bypass",
            "-EncodedCommand",
            Base64.getEncoder().encodeToString(script.toByteArray(StandardCharsets.UTF_16LE)),
        )

    fun parse(output: String): MachineFacts {
        var windows: String? = null
        var cpu: String? = null
        var ram: Long? = null
        val gpus = ArrayList<GpuFacts>()
        for (line in output.lineSequence()) {
            val text = line.trim()
            val value = text.substringAfter('=', "").trim()
            when {
                text.startsWith("os=") -> {
                    windows = value.ifBlank { null }
                }

                text.startsWith("cpu=") -> {
                    cpu = value.ifBlank { null }
                }

                text.startsWith("ram=") -> {
                    ram = value.toLongOrNull()
                }

                text.startsWith("gpu=") && value.isNotBlank() -> {
                    val parts = value.split('|')
                    gpus +=
                        GpuFacts(
                            parts[0].trim(),
                            parts.getOrNull(1)?.trim()?.ifBlank { null },
                            parts.getOrNull(2)?.trim()?.ifBlank { null },
                        )
                }
            }
        }
        return MachineFacts(windows, cpu, ram, gpus)
    }

    /** Runs the query and gives its facts, or null when PowerShell is missing, fails or takes longer than [TIMEOUT_SECONDS]. */
    fun run(): MachineFacts? =
        runCatching {
            val process = ProcessBuilder(command()).redirectErrorStream(true).start()
            // Closed at once: a script that waits for input must not wait for ever.
            process.outputStream.close()
            val output = StringBuilder()
            val reader =
                Thread {
                    runCatching { process.inputStream.bufferedReader().forEachLine { output.appendLine(it) } }
                }.apply {
                    isDaemon = true
                    start()
                }
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            reader.join(TimeUnit.SECONDS.toMillis(2))
            parse(output.toString())
        }.getOrNull()
}

/** The facts of this run that need no query. [render] and [scale] are filled in when the window exists. */
internal data class RunFacts(
    val version: String,
    val build: Int,
    val osName: String,
    val osVersion: String,
    val arch: String,
    val java: String,
    val renderRequested: String,
    val decision: RenderDecision,
    val previous: PreviousRun,
    val dataFolder: String,
    val vcRuntime: Map<String, Boolean>,
    val browser: String?,
    val crashFiles: List<String>,
    val renderInUse: String? = null,
    val scale: Float? = null,
)

/** The text of `startup.txt`, which the owner asks the user for. */
internal object StartupReport {
    private const val GIB = 1024.0 * 1024 * 1024

    fun render(
        run: RunFacts,
        machine: MachineFacts?,
        at: Instant,
    ): String =
        buildString {
            appendLine("Reader startup diagnostics")
            appendLine("Written: $at")
            appendLine("App: Inkstone ${run.version} (build ${run.build})")
            appendLine("Windows: ${machine?.windows ?: "${run.osName} ${run.osVersion}"} (${run.arch})")
            appendLine("CPU: ${machine?.cpu ?: "not read"}")
            appendLine("Memory: ${machine?.ramBytes?.let { "%.1f GB".format(it / GIB) } ?: "not read"}")
            if (machine == null) {
                appendLine("GPU: not read yet")
            } else if (machine.failed) {
                appendLine("GPU: could not be read (PowerShell or WMI did not answer)")
            } else if (machine.gpus.isEmpty()) {
                appendLine("GPU: none listed")
            } else {
                machine.gpus.forEach {
                    appendLine(
                        "GPU: ${it.name}, driver ${it.driverVersion ?: "unknown"}, dated ${it.driverDate ?: "unknown"}",
                    )
                }
            }
            appendLine("Render API asked of Skiko: ${run.renderRequested}")
            appendLine("Render API in use: ${run.renderInUse ?: "the window is not open yet"}")
            appendLine("Rendering: ${RenderMode.describe(run.decision)}")
            appendLine("Java: ${run.java}")
            appendLine("Display scale: ${run.scale?.let { "%.2f".format(it) } ?: "not read yet"}")
            appendLine(
                "Visual C++ runtime: ${run.vcRuntime.entries.joinToString(", ") { "${it.key} ${if (it.value) "present" else "MISSING"}" }}",
            )
            appendLine("Browser for the human check: ${run.browser ?: "none found (Edge or Chrome)"}")
            appendLine("Last run: ${run.previous.describe()}")
            appendLine("Crash files: ${if (run.crashFiles.isEmpty()) "none" else run.crashFiles.joinToString(", ")}")
            appendLine("Data folder: ${run.dataFolder}")
        }

    /** The text the Copy diagnostics row puts on the clipboard: the report, then the end of the error journal. */
    fun forClipboard(
        report: String,
        journalTail: List<String>,
    ): String =
        buildString {
            append(report.trimEnd())
            appendLine()
            appendLine()
            appendLine("Error journal, last ${journalTail.size} lines")
            if (journalTail.isEmpty()) appendLine("(empty)") else journalTail.forEach { appendLine(it) }
        }

    /** The last [count] non empty lines of the journal file at [journal], or none when it cannot be read. */
    fun journalTail(
        journal: Path,
        count: Int = 40,
    ): List<String> =
        runCatching {
            Files.readAllLines(journal, StandardCharsets.UTF_8).filter { it.isNotBlank() }.takeLast(count)
        }.getOrDefault(emptyList())
}

/**
 * Keeps `logs/startup.txt` current: it is written at once with what needs no query, and written again when the machine query,
 * run on a thread of its own, answers, and when the window knows its render API and scale. A failed write is ignored.
 */
internal class StartupDiagnostics(
    private val file: Path,
    initial: RunFacts,
    private val clock: () -> Instant = Instant::now,
) {
    private var run = initial
    private var machine: MachineFacts? = null

    /** The report as it stands. */
    @Synchronized
    fun text(): String = StartupReport.render(run, machine, clock())

    @Synchronized
    fun update(change: (RunFacts) -> RunFacts) {
        run = change(run)
        write()
    }

    @Synchronized
    fun machine(facts: MachineFacts?) {
        machine = facts ?: MachineFacts(failed = true)
        write()
    }

    @Synchronized
    fun write() {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(temp, StartupReport.render(run, machine, clock()))
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Asks Windows about the machine on a thread of its own and writes the answer into the file; the window never waits for it. */
    fun queryInBackground(query: () -> MachineFacts? = MachineQuery::run) {
        Thread({ machine(runCatching { query() }.getOrNull()) }, "startup-diagnostics").apply {
            isDaemon = true
            start()
        }
    }
}
