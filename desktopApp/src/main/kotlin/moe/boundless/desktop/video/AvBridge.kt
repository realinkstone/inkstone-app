package moe.boundless.desktop.video

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The C interface of InkAV.swift, the Mac's AVPlayer. */
@Suppress("FunctionName")
internal interface AvBridge : Library {
    fun ink_av_create(): Long

    fun ink_av_destroy(handle: Long)

    fun ink_av_load(
        handle: Long,
        url: String,
        headers: String,
        start: Double,
    )

    fun ink_av_play(
        handle: Long,
        rate: Float,
    )

    fun ink_av_pause(handle: Long)

    fun ink_av_seek(
        handle: Long,
        seconds: Double,
    )

    fun ink_av_set_rate(
        handle: Long,
        rate: Float,
    )

    fun ink_av_state(
        handle: Long,
        out: DoubleArray,
    )

    fun ink_av_set_volume(
        handle: Long,
        volume: Float,
    )

    fun ink_av_pick_route(handle: Long)

    fun ink_av_error(handle: Long): Pointer?

    fun ink_av_free(text: Pointer?)

    fun ink_av_next(
        handle: Long,
        out: IntArray,
    ): Int

    fun ink_av_copy(
        handle: Long,
        buffer: Pointer,
        width: Int,
        height: Int,
    ): Int

    fun ink_av_tracks(
        handle: Long,
        kind: Int,
    ): Pointer

    fun ink_av_select(
        handle: Long,
        kind: Int,
        index: Int,
    )

    companion object {
        private const val NAME = "libinkav.dylib"

        /** The bridge, or null off a Mac or when the library is not with the app. Loaded once. */
        val instance: AvBridge? by lazy { load() }

        private fun load(): AvBridge? {
            if (!System.getProperty("os.name").orEmpty().startsWith("Mac")) return null
            val file = locate() ?: return null
            return runCatching { Native.load(file.absolutePath, AvBridge::class.java) }
                .onFailure { System.err.println("The Mac video engine did not load: ${it.message}") }
                .getOrNull()
        }

        // A packaged app has it in its resources folder; a run from Gradle has it on the classpath, copied out to a temporary file.
        private fun locate(): File? {
            System.getProperty("compose.application.resources.dir")?.let { dir ->
                File(dir, NAME).takeIf { it.isFile }?.let { return it }
            }
            val stream = AvBridge::class.java.getResourceAsStream("/native/$NAME") ?: return null
            val copy = Files.createTempFile("inkav", ".dylib")
            stream.use { Files.copy(it, copy, StandardCopyOption.REPLACE_EXISTING) }
            copy.toFile().deleteOnExit()
            return copy.toFile()
        }

        /** Reads and frees a string the bridge handed out. */
        fun AvBridge.take(text: Pointer?): String? =
            text?.let {
                try {
                    it.getString(0, "UTF-8")
                } finally {
                    ink_av_free(it)
                }
            }
    }
}
