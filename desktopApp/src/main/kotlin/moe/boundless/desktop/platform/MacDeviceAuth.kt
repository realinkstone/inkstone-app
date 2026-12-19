package moe.boundless.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.feature.security.DeviceAuth
import java.util.concurrent.TimeUnit

/**
 * The Mac login password, asked through the system's own password sheet (`osascript` with administrator privileges, which runs
 * nothing but `true`). It is how a forgotten app PIN is recovered on a Mac, where the app has no Touch ID binding. A cancel, a wrong
 * password and a script that cannot run all answer no, so the PIN pad stays the way in.
 */
internal class MacDeviceAuth(
    private val isMac: Boolean = HostOs.current == HostOs.MacOs,
    private val runner: (List<String>, Long) -> Int? = ::runProcess,
) : DeviceAuth {
    override suspend fun biometricName(): String = "Mac password"

    // No biometric is offered: the sheet takes the password, so the PIN pad is not skipped at launch.
    override suspend fun canUseBiometric(): Boolean = false

    override suspend fun authenticate(
        reason: String,
        allowDeviceCredential: Boolean,
    ): Boolean {
        if (!isMac || !allowDeviceCredential) return false
        val prompt =
            reason
                .replace("\\", " ")
                .replace("\"", " ")
                .replace(Regex("[\\r\\n]"), " ")
                .take(MAX_PROMPT)
        val script = "do shell script \"true\" with prompt \"$prompt\" with administrator privileges"
        return withContext(Dispatchers.IO) { runner(listOf("osascript", "-e", script), VERIFY_SECONDS) } == 0
    }

    private companion object {
        const val VERIFY_SECONDS = 120L
        const val MAX_PROMPT = 120
    }
}

private fun runProcess(
    command: List<String>,
    timeoutSeconds: Long,
): Int? =
    runCatching {
        val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        process.outputStream.close()
        if (process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.exitValue()
        } else {
            process.destroyForcibly()
            null
        }
    }.getOrNull()
