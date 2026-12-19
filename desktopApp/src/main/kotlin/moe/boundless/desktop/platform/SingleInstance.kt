package moe.boundless.desktop.platform

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import java.util.HexFormat

/** What this process is, after it asks whether the app is already running. */
internal sealed interface InstanceRole {
    /**
     * This process is the app. [forwarded] delivers each argument a later launch passed (a `boundless://` link from the browser,
     * a file the shell opened) and an empty string for a launch with none, which only asks the window to come forward.
     */
    class Primary(
        val forwarded: Flow<String>,
        private val release: () -> Unit,
    ) : InstanceRole,
        AutoCloseable {
        override fun close() = release()
    }

    /** Another process is the app. Its window was asked to come forward, and this process should exit. */
    data object Secondary : InstanceRole
}

/**
 * One running app per user. The first launch holds a lock file and listens on a loopback port; a later launch finds the lock held,
 * reads the port and a token from the port file, hands over its arguments and exits. A link clicked in a browser opens a new
 * process in Windows, so this is how it reaches the window that is already open.
 *
 * The port belongs to the loopback interface only, and a connection must say the token the first launch wrote, so a web page or
 * another program cannot push a link in. A link that does arrive is still a request, never a command: the app asks before it acts.
 */
internal object SingleInstance {
    private const val GREETING = "boundless-instance-v1"
    private const val CONNECT_TIMEOUT_MILLIS = 1_500
    private const val READ_TIMEOUT_MILLIS = 3_000

    /** Claims the app for this process, or hands [args] to the process that has it. */
    fun claim(
        lockFile: Path,
        portFile: Path,
        args: List<String>,
    ): InstanceRole {
        Files.createDirectories(lockFile.parent)
        val channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val lock: FileLock? =
            try {
                channel.tryLock()
            } catch (e: OverlappingFileLockException) {
                // The same JVM already holds it: a second claim in one process, which a test makes.
                null
            }
        if (lock == null) {
            channel.close()
            forward(portFile, args)
            return InstanceRole.Secondary
        }
        return primary(channel, lock, portFile, args)
    }

    private fun primary(
        channel: FileChannel,
        lock: FileLock,
        portFile: Path,
        args: List<String>,
    ): InstanceRole.Primary {
        val server = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
        val token = HexFormat.of().formatHex(ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes))
        val inbox = Channel<String>(Channel.UNLIMITED)
        args.forEach { inbox.trySend(it) }
        Files.writeString(portFile, "${server.localPort}\n$token\n")
        val listener =
            Thread({ listen(server, token, inbox) }, "boundless-instance").apply {
                isDaemon = true
                start()
            }
        return InstanceRole.Primary(inbox.receiveAsFlow()) {
            runCatching { server.close() }
            listener.interrupt()
            inbox.close()
            runCatching { Files.deleteIfExists(portFile) }
            runCatching { lock.release() }
            runCatching { channel.close() }
        }
    }

    private fun listen(
        server: ServerSocket,
        token: String,
        inbox: Channel<String>,
    ) {
        while (!server.isClosed) {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = READ_TIMEOUT_MILLIS
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                    if (reader.readLine() == GREETING && reader.readLine() == token) {
                        val count = reader.readLine()?.toIntOrNull()?.coerceIn(0, MAX_ARGS) ?: 0
                        if (count == 0) inbox.trySend("")
                        repeat(count) { reader.readLine()?.take(MAX_ARG_LENGTH)?.let(inbox::trySend) }
                    }
                }
            } catch (e: IOException) {
                // A connection that dropped or sent nothing is ignored, and a closed server ends the loop.
            }
        }
    }

    private fun forward(
        portFile: Path,
        args: List<String>,
    ) {
        val lines = runCatching { Files.readAllLines(portFile) }.getOrNull() ?: return
        val port = lines.getOrNull(0)?.toIntOrNull() ?: return
        val token = lines.getOrNull(1) ?: return
        // This process was just started by the user, so Windows lets it hand the right to the window that is already open.
        WindowsChrome.allowAnyProcessToTakeForeground()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MILLIS)
                val out = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                out.write("$GREETING\n$token\n${args.size}\n")
                args.forEach { out.write(it.replace('\n', ' ') + "\n") }
                out.flush()
            }
        } catch (e: IOException) {
            // The first launch is not answering. This process still exits: two apps on one database would be worse.
        }
    }

    private const val BACKLOG = 8
    private const val TOKEN_BYTES = 16
    private const val MAX_ARGS = 8
    private const val MAX_ARG_LENGTH = 4_096
}
