package moe.boundless.desktop.platform.discord

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import moe.boundless.desktop.platform.HostOs

/**
 * One open end of a named pipe. Nothing here ever blocks: a read on a synchronous pipe handle holds up a write on the same handle, so
 * a caller asks [available] first and reads only what is there. A broken or closed pipe is [available] of -1, not an exception.
 */
internal interface PipeConnection : AutoCloseable {
    /** The bytes waiting to be read, 0 when none, or -1 once the pipe is closed or broken. */
    fun available(): Int

    /** Exactly [count] bytes that are waiting, or null when fewer are there or the read fails. */
    fun read(count: Int): ByteArray?

    /** Writes all of [bytes] and says whether it did. */
    fun write(bytes: ByteArray): Boolean

    override fun close()
}

/** Where Discord's pipes are opened from: the real thing on Windows, a fake in a test. */
internal interface PipeConnector {
    /** The pipe named [name], or null when there is none: Discord is not running, which is not an error. */
    fun open(name: String): PipeConnection?

    /** Whether a pipe named [name] exists, without connecting to it. */
    fun exists(name: String): Boolean
}

/** The connector of a host with no named pipes: Discord is never there. */
internal object NoPipes : PipeConnector {
    override fun open(name: String): PipeConnection? = null

    override fun exists(name: String): Boolean = false
}

/** Named pipes through the Windows API (`\\.\pipe\name`). */
internal object WindowsPipes : PipeConnector {
    private const val GENERIC_READ = 0x80000000.toInt()
    private const val GENERIC_WRITE = 0x40000000
    private const val OPEN_EXISTING = 3
    private const val ERROR_FILE_NOT_FOUND = 2
    private const val ERROR_PATH_NOT_FOUND = 3
    private const val WAIT_MILLIS = 1

    /** The connector this host can use. */
    fun forHost(): PipeConnector = if (HostOs.current == HostOs.Windows) this else NoPipes

    override fun open(name: String): PipeConnection? {
        val handle =
            runCatching {
                Kernel32.INSTANCE.CreateFile(name, GENERIC_READ or GENERIC_WRITE, 0, null, OPEN_EXISTING, 0, null)
            }.getOrNull()
        return if (handle == null || handle == WinBase.INVALID_HANDLE_VALUE) null else HandlePipe(handle)
    }

    // WaitNamedPipe does not connect: it answers true for a pipe with a free instance, and fails with "file not found" for none.
    override fun exists(name: String): Boolean =
        runCatching {
            Kernel32.INSTANCE.WaitNamedPipe(name, WAIT_MILLIS) ||
                Native.getLastError().let { it != ERROR_FILE_NOT_FOUND && it != ERROR_PATH_NOT_FOUND }
        }.getOrDefault(false)
}

/** A pipe handle, as a client opened it or as a server accepted a client on it. */
internal class HandlePipe(
    private val handle: WinNT.HANDLE,
) : PipeConnection {
    private val kernel = Kernel32.INSTANCE

    @Volatile
    private var open = true

    override fun available(): Int {
        if (!open) return -1
        val ready = IntByReference()
        return if (kernel.PeekNamedPipe(handle, null, 0, null, ready, null)) ready.value else -1
    }

    override fun read(count: Int): ByteArray? {
        val out = ByteArray(count)
        var got = 0
        while (got < count) {
            val waiting = available()
            if (waiting <= 0) return null
            val chunk = ByteArray(minOf(waiting, count - got))
            val read = IntByReference()
            if (!kernel.ReadFile(handle, chunk, chunk.size, read, null) || read.value <= 0) return null
            System.arraycopy(chunk, 0, out, got, read.value)
            got += read.value
        }
        return out
    }

    override fun write(bytes: ByteArray): Boolean {
        if (!open) return false
        var sent = 0
        while (sent < bytes.size) {
            val chunk = if (sent == 0) bytes else bytes.copyOfRange(sent, bytes.size)
            val written = IntByReference()
            if (!kernel.WriteFile(handle, chunk, chunk.size, written, null) || written.value <= 0) return false
            sent += written.value
        }
        return true
    }

    override fun close() {
        if (!open) return
        open = false
        kernel.CloseHandle(handle)
    }
}
