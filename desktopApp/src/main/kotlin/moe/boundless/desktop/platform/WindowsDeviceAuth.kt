package moe.boundless.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.feature.security.DeviceAuth
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.TimeUnit

/** What the Windows Hello check said, as the words the script prints. */
internal enum class HelloAvailability {
    Available,
    NotAvailable,
    ;

    internal companion object {
        /** The availability in the [output] of the script: anything but a clear "Available" counts as not available. */
        fun parse(output: String): HelloAvailability =
            if (output.lineSequence().any { it.trim() == "AVAILABILITY=Available" }) Available else NotAvailable

        /** Whether the [output] of the verify script says the owner proved who they are. */
        fun verified(output: String): Boolean = output.lineSequence().any { it.trim() == "RESULT=Verified" }
    }
}

/** Runs a PowerShell script and returns what it printed, or null when it could not run in time. */
internal fun interface ScriptRunner {
    fun run(
        script: String,
        timeoutSeconds: Long,
    ): String?
}

/** Runs the script with Windows PowerShell, which ships with Windows and can call the Windows Runtime. */
internal object PowerShellRunner : ScriptRunner {
    override fun run(
        script: String,
        timeoutSeconds: Long,
    ): String? {
        val encoded = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
        return runCatching {
            val process =
                ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded)
                    .redirectErrorStream(false)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            process.outputStream.close()
            captureWithin(process, timeoutSeconds)
        }.getOrNull()
    }
}

/** What [process] printed, or null when it did not end within [timeoutSeconds] (it is killed then). The output is read on its own thread. */
internal fun captureWithin(
    process: Process,
    timeoutSeconds: Long,
): String? {
    val text = StringBuilder()
    val reader =
        Thread {
            runCatching { process.inputStream.bufferedReader().forEachLine { synchronized(text) { text.appendLine(it) } } }
        }.apply {
            isDaemon = true
            start()
        }
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return null
    }
    reader.join(TimeUnit.SECONDS.toMillis(READ_GRACE_SECONDS))
    return synchronized(text) { text.toString() }
}

private const val READ_GRACE_SECONDS = 2L

/**
 * The Windows Hello of this PC (face, fingerprint or the Windows PIN), asked through the Windows Runtime `UserConsentVerifier`. The
 * call is made by a short PowerShell script because the JVM has no binding for it. A PC with no Hello set up, a script that cannot
 * run and a prompt that is cancelled all answer no, so the PIN pad stays the way in.
 */
internal class WindowsDeviceAuth(
    private val runner: ScriptRunner = PowerShellRunner,
    private val isWindows: Boolean = HostOs.current == HostOs.Windows,
    private val remembered: Path? = null,
) : DeviceAuth {
    private var cached: HelloAvailability? = null

    override suspend fun biometricName(): String = if (isWindows) "Windows Hello" else "Biometrics"

    override suspend fun canUseBiometric(): Boolean = availability() == HelloAvailability.Available

    // Hello covers the Windows PIN and password as well, so the same prompt serves a forgotten app PIN.
    override suspend fun authenticate(
        reason: String,
        allowDeviceCredential: Boolean,
    ): Boolean {
        if (!isWindows) return false
        val message = reason.replace("'", "''").replace(Regex("[\\r\\n]"), " ")
        val output = withContext(Dispatchers.IO) { runner.run(verifyScript(message), VERIFY_SECONDS) } ?: return false
        return HelloAvailability.verified(output)
    }

    private suspend fun availability(): HelloAvailability {
        cached?.let { return it }
        if (!isWindows) return HelloAvailability.NotAvailable
        // The check takes a second, and the window is covered until the lock has read its settings, so a launch uses what the last
        // run found and looks again in the background. Only the very first run waits for the script.
        readRemembered()?.let { remembered ->
            cached = remembered
            Thread { refresh() }.apply { isDaemon = true }.start()
            return remembered
        }
        return withContext(Dispatchers.IO) { refresh() } ?: HelloAvailability.NotAvailable
    }

    // A script that did not run is not remembered, so the next ask tries again.
    private fun refresh(): HelloAvailability? {
        val found = runner.run(CHECK_SCRIPT, CHECK_SECONDS)?.let(HelloAvailability::parse) ?: return null
        cached = found
        remember(found)
        return found
    }

    private fun readRemembered(): HelloAvailability? =
        remembered?.let { file ->
            runCatching { HelloAvailability.valueOf(Files.readString(file).trim()) }.getOrNull()
        }

    private fun remember(value: HelloAvailability) {
        remembered?.let { file -> runCatching { Files.writeString(file, value.name) } }
    }

    private companion object {
        const val CHECK_SECONDS = 15L
        const val VERIFY_SECONDS = 180L

        val PRELUDE =
            """
            ${'$'}ProgressPreference = 'SilentlyContinue'
            [void][Windows.Security.Credentials.UI.UserConsentVerifier,Windows.Security.Credentials.UI,ContentType=WindowsRuntime]
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            ${'$'}asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
            """

        val CHECK_SCRIPT: String =
            PRELUDE.trimIndent() +
                """

                ${'$'}op = [Windows.Security.Credentials.UI.UserConsentVerifier]::CheckAvailabilityAsync()
                ${'$'}t = ${'$'}asTask.MakeGenericMethod([Windows.Security.Credentials.UI.UserConsentVerifierAvailability]).Invoke(${'$'}null, @(${'$'}op))
                [void]${'$'}t.Wait(10000)
                Write-Output ('AVAILABILITY=' + ${'$'}t.Result)
                """.trimIndent()

        fun verifyScript(message: String): String =
            PRELUDE.trimIndent() +
                """

                ${'$'}op = [Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('$message')
                ${'$'}t = ${'$'}asTask.MakeGenericMethod([Windows.Security.Credentials.UI.UserConsentVerificationResult]).Invoke(${'$'}null, @(${'$'}op))
                [void]${'$'}t.Wait(170000)
                Write-Output ('RESULT=' + ${'$'}t.Result)
                """.trimIndent()
    }
}
