package moe.boundless.desktop.resilience

import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartupDiagnosticsTest {
    private val at = Instant.parse("2026-10-28T10:00:00Z")

    private fun facts(
        previous: PreviousRun = PreviousRun(false, null),
        runtime: Map<String, Boolean> = mapOf("vcruntime140.dll" to true, "vcruntime140_1.dll" to true, "msvcp140.dll" to true),
    ) = RunFacts(
        version = "3.4.2",
        build = 171,
        osName = "Windows 11",
        osVersion = "10.0",
        arch = "amd64",
        java = "17.0.20 (Eclipse Adoptium), OpenJDK 64-Bit Server VM",
        renderRequested = "DIRECT3D",
        decision = RenderDecision(false, RenderReason.Off),
        previous = previous,
        dataFolder = "C:\\Users\\a\\AppData\\Local\\Boundless",
        vcRuntime = runtime,
        browser = "C:\\Edge\\msedge.exe",
        crashFiles = listOf("hs_err_9.log"),
    )

    @Test
    fun `the machine query answer is read into windows, cpu, memory and every adapter`() {
        val answer =
            """
            os=Microsoft Windows 11 Home 10.0.26200 build 26200
            cpu=Intel(R) Core(TM) i7 (8 cores, 16 threads)
            ram=17179869184
            gpu=NVIDIA GeForce RTX 3060|31.0.15.5222|2024-05-02
            gpu=Intel(R) UHD Graphics|31.0.101.2127|
            """.trimIndent()

        val machine = MachineQuery.parse(answer)

        assertEquals("Microsoft Windows 11 Home 10.0.26200 build 26200", machine.windows)
        assertEquals(17179869184L, machine.ramBytes)
        assertEquals(
            listOf(
                GpuFacts("NVIDIA GeForce RTX 3060", "31.0.15.5222", "2024-05-02"),
                GpuFacts("Intel(R) UHD Graphics", "31.0.101.2127", null),
            ),
            machine.gpus,
        )
    }

    @Test
    fun `noise and empty lines in the answer are ignored`() {
        val machine = MachineQuery.parse("\nwarning: something\nram=notanumber\ngpu=\n")

        assertNull(machine.ramBytes)
        assertTrue(machine.gpus.isEmpty())
    }

    @Test
    fun `the query runs without a profile and hands its script over encoded`() {
        val command = MachineQuery.command()

        assertEquals("powershell.exe", command.first())
        assertTrue("-NoProfile" in command && "-NonInteractive" in command && "-EncodedCommand" in command)
        assertTrue(MachineQuery.script.contains("Win32_VideoController"))
    }

    @Test
    fun `the report names every fact the owner asks for`() {
        val machine =
            MachineFacts(
                windows = "Microsoft Windows 11 Home 10.0.26200 build 26200",
                cpu = "Intel i7",
                ramBytes = 17179869184L,
                gpus = listOf(GpuFacts("NVIDIA GeForce RTX 3060", "31.0.15.5222", "2024-05-02")),
            )

        val text = StartupReport.render(facts().copy(renderInUse = "DIRECT3D", scale = 2f), machine, at)

        for (
        expected in
        listOf(
            "Boundless 3.4.2 (build 171)",
            "build 26200",
            "CPU: Intel i7",
            "16.0 GB",
            "NVIDIA GeForce RTX 3060, driver 31.0.15.5222, dated 2024-05-02",
            "Render API asked of Skiko: DIRECT3D",
            "Render API in use: DIRECT3D",
            "Java: 17.0.20",
            "Display scale: 2.00",
            "vcruntime140.dll present",
            "msvcp140.dll present",
            "msedge.exe",
            "Last run: ended cleanly",
            "hs_err_9.log",
        )
        ) {
            assertTrue(expected in text, "the report has $expected")
        }
    }

    @Test
    fun `a missing runtime file and a crashed last run are plain in the report`() {
        val text =
            StartupReport.render(
                facts(PreviousRun(true, "started 2026-10-28T09:00:00Z"), mapOf("vcruntime140.dll" to false)),
                null,
                at,
            )

        assertTrue("vcruntime140.dll MISSING" in text)
        assertTrue("Last run: ended unexpectedly (started 2026-10-28T09:00:00Z)" in text)
        assertTrue("GPU: not read yet" in text)
        assertTrue("the window is not open yet" in text)
    }

    @Test
    fun `a machine query that failed says so`() {
        val text = StartupReport.render(facts(), MachineFacts(failed = true), at)

        assertTrue("could not be read" in text)
    }

    @Test
    fun `the file is written at once and again when the query answers`() {
        val file = Files.createTempDirectory("startup").resolve("logs").resolve("startup.txt")
        val diagnostics = StartupDiagnostics(file, facts(), clock = { at })

        diagnostics.write()
        assertTrue("GPU: not read yet" in Files.readString(file))

        diagnostics.machine(MachineFacts(gpus = listOf(GpuFacts("Radeon", "24.1", "2024-01-01"))))
        assertTrue("Radeon, driver 24.1" in Files.readString(file))

        diagnostics.update { it.copy(renderInUse = "SOFTWARE_COMPAT") }
        assertTrue("Render API in use: SOFTWARE_COMPAT" in Files.readString(file))
    }

    @Test
    fun `the background query never blocks the caller and its answer reaches the file`() {
        val file = Files.createTempDirectory("startup").resolve("startup.txt")
        val diagnostics = StartupDiagnostics(file, facts(), clock = { at })
        val release = java.util.concurrent.CountDownLatch(1)
        val done = java.util.concurrent.CountDownLatch(1)

        diagnostics.queryInBackground {
            release.await()
            MachineFacts(cpu = "slow cpu").also { done.countDown() }
        }
        // The caller is here while the query still waits.
        assertFalse(Files.exists(file) && "slow cpu" in Files.readString(file))
        release.countDown()
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline && !(Files.exists(file) && "slow cpu" in Files.readString(file))) Thread.sleep(20)
        assertTrue("slow cpu" in Files.readString(file))
    }

    @Test
    fun `a query that throws ends as an unanswered one and the thread does not die with an exception`() {
        val file = Files.createTempDirectory("startup").resolve("startup.txt")
        val diagnostics = StartupDiagnostics(file, facts(), clock = { at })
        val uncaught =
            java.util.concurrent.atomic
                .AtomicReference<Throwable>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught.set(error) }
        try {
            diagnostics.queryInBackground { error("powershell is not there") }
            val deadline = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < deadline &&
                !(Files.exists(file) && "could not be read" in Files.readString(file))
            ) {
                Thread.sleep(20)
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }

        assertTrue("GPU: could not be read" in Files.readString(file))
        assertEquals(null, uncaught.get())
    }

    @Test
    fun `the clipboard text is the report and the last forty lines of the journal`() {
        val journal = Files.createTempDirectory("journal").resolve("error_log.jsonl")
        Files.write(journal, (1..60).map { "{\"n\":$it}" })

        val tail = StartupReport.journalTail(journal)
        val text = StartupReport.forClipboard("Boundless startup diagnostics\nApp: x", tail)

        assertEquals(40, tail.size)
        assertEquals("{\"n\":21}", tail.first())
        assertEquals("{\"n\":60}", tail.last())
        assertTrue(text.startsWith("Boundless startup diagnostics"))
        assertTrue("Error journal, last 40 lines" in text)
        assertNotNull(Regex("""\{"n":60\}""").find(text))
    }

    @Test
    fun `a journal that does not exist gives an empty tail and a readable text`() {
        val tail = StartupReport.journalTail(Files.createTempDirectory("none").resolve("missing.jsonl"))

        assertTrue(tail.isEmpty())
        assertTrue("(empty)" in StartupReport.forClipboard("report", tail))
    }
}
