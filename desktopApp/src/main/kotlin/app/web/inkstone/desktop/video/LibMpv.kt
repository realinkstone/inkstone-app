package app.web.inkstone.desktop.video

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import moe.boundless.desktop.platform.HostOs
import java.io.File

/**
 * The parts of libmpv's C API (client.h and render.h) the player uses, loaded through JNA. Handles are plain pointers; uint64_t is
 * Long and size_t is written by hand where a pointer to one is needed.
 */
@Suppress("FunctionName")
internal interface LibMpv : Library {
    fun mpv_client_api_version(): Long

    fun mpv_error_string(error: Int): String?

    fun mpv_free(data: Pointer?)

    fun mpv_create(): Pointer?

    fun mpv_initialize(ctx: Pointer): Int

    fun mpv_terminate_destroy(ctx: Pointer)

    fun mpv_set_option_string(
        ctx: Pointer,
        name: String,
        data: String,
    ): Int

    /** [args] ends with a null, as C wants it. */
    fun mpv_command_async(
        ctx: Pointer,
        replyUserdata: Long,
        args: Array<String?>,
    ): Int

    fun mpv_get_property_string(
        ctx: Pointer,
        name: String,
    ): Pointer?

    fun mpv_observe_property(
        ctx: Pointer,
        replyUserdata: Long,
        name: String,
        format: Int,
    ): Int

    fun mpv_request_log_messages(
        ctx: Pointer,
        minLevel: String,
    ): Int

    fun mpv_wait_event(
        ctx: Pointer,
        timeout: Double,
    ): Pointer

    fun mpv_wakeup(ctx: Pointer)

    /** [res] receives the context; [params] is an array of mpv_render_param ending with type 0. */
    fun mpv_render_context_create(
        res: PointerByReference,
        mpv: Pointer,
        params: Pointer,
    ): Int

    fun mpv_render_context_set_update_callback(
        ctx: Pointer,
        callback: UpdateCallback?,
        callbackCtx: Pointer?,
    )

    fun mpv_render_context_update(ctx: Pointer): Long

    fun mpv_render_context_render(
        ctx: Pointer,
        params: Pointer,
    ): Int

    fun mpv_render_context_free(ctx: Pointer)

    /** mpv_render_update_fn: called on one of mpv's threads when a frame is due. It must not call into mpv. */
    interface UpdateCallback : Callback {
        fun invoke(ctx: Pointer?)
    }

    companion object {
        // LC_NUMERIC in the C headers of each system.
        private const val LC_NUMERIC_MAC = 4
        private const val LC_NUMERIC_LINUX = 1

        /**
         * mpv will not start while numbers are written the local way (a comma for the point), and the JVM takes the locale of
         * the environment. Windows keeps the C locale in mpv's own runtime, so only Mac and Linux need this.
         */
        fun useCNumbers() {
            val category =
                when (HostOs.current) {
                    HostOs.MacOs -> LC_NUMERIC_MAC
                    HostOs.Linux -> LC_NUMERIC_LINUX
                    else -> return
                }
            runCatching { Native.load("c", LibC::class.java).setlocale(category, "C") }
        }

        // mpv_format
        const val FORMAT_NONE = 0
        const val FORMAT_STRING = 1
        const val FORMAT_FLAG = 3
        const val FORMAT_INT64 = 4
        const val FORMAT_DOUBLE = 5

        // mpv_event_id
        const val EVENT_NONE = 0
        const val EVENT_SHUTDOWN = 1
        const val EVENT_LOG_MESSAGE = 2
        const val EVENT_START_FILE = 6
        const val EVENT_END_FILE = 7
        const val EVENT_FILE_LOADED = 8
        const val EVENT_PLAYBACK_RESTART = 21
        const val EVENT_PROPERTY_CHANGE = 22

        // mpv_end_file_reason
        const val END_ERROR = 4

        // mpv_render_param_type
        const val RENDER_API_TYPE = 1
        const val RENDER_SW_SIZE = 17
        const val RENDER_SW_FORMAT = 18
        const val RENDER_SW_STRIDE = 19
        const val RENDER_SW_POINTER = 20

        // mpv_render_update_flag
        const val UPDATE_FRAME = 1L

        /** Set to "mpv" to play through libmpv on a Mac too, where AVPlayer is the default. */
        const val CHOICE_ENV = "INKSTONE_VIDEO"

        /** A full path to a libmpv to load before the usual places, for tests and odd installs. */
        const val PATH_ENV = "INKSTONE_LIBMPV"

        private val loaded: Result<LibMpv> by lazy { runCatching { load() } }

        /** libmpv, or null when this computer has none. Loaded once. */
        val instance: LibMpv? get() = loaded.getOrNull()

        /** Why libmpv did not load, in words for the viewer, or null when it did. */
        val missing: String?
            get() =
                loaded.exceptionOrNull()?.let {
                    when (HostOs.current) {
                        HostOs.Linux -> "Install libmpv2 to play video here: sudo apt install libmpv2"
                        HostOs.Windows -> "The video engine is missing from this install. Reinstall Inkstone to play video here."
                        else -> "Install mpv to play video here: brew install mpv"
                    }
                }

        /** What went wrong while loading, for logs and the smoke check. */
        val loadError: String? get() = loaded.exceptionOrNull()?.message

        /** Whether the Mac was asked to use libmpv instead of AVPlayer. */
        val preferredOnMac: Boolean get() = System.getenv(CHOICE_ENV).equals("mpv", ignoreCase = true)

        private fun load(): LibMpv {
            // The struct offsets read from events below are those of a 64 bit build.
            check(Native.POINTER_SIZE == 8) { "libmpv needs a 64 bit Java" }
            val tried = mutableListOf<String>()
            for (candidate in candidates()) {
                val lib =
                    runCatching { Native.load(candidate, LibMpv::class.java) }
                        .onFailure { tried += "$candidate: ${it.message?.lineSequence()?.firstOrNull()}" }
                        .getOrNull() ?: continue
                // The render API and its software renderer came with client API 1.108 (mpv 0.33).
                val version = lib.mpv_client_api_version()
                val major = version shr 16
                val minor = version and 0xFFFF
                if (major < 1 || (major == 1L && minor < 108)) {
                    tried += "$candidate: client API $major.$minor is too old"
                    continue
                }
                return lib
            }
            error("libmpv was not found (${tried.joinToString("; ")})")
        }

        // The app's own copy first (Windows ships one in its resources folder), then the system's.
        private fun candidates(): List<String> {
            val own = System.getenv(PATH_ENV)?.takeIf { it.isNotBlank() }
            val resources = System.getProperty("compose.application.resources.dir")?.let(::File)
            val bundled =
                when (HostOs.current) {
                    HostOs.Windows -> listOf("libmpv-2.dll", "mpv-2.dll", "mpv-1.dll")
                    HostOs.MacOs -> listOf("libmpv.2.dylib", "libmpv.dylib")
                    else -> listOf("libmpv.so.2", "libmpv.so.1", "libmpv.so")
                }.mapNotNull { name -> resources?.resolve(name)?.takeIf { it.isFile }?.absolutePath }
            val system =
                when (HostOs.current) {
                    HostOs.Windows -> listOf("libmpv-2", "mpv-2", "mpv-1")
                    HostOs.MacOs -> listOf("/opt/homebrew/lib/libmpv.dylib", "/usr/local/lib/libmpv.dylib", "mpv")
                    else -> listOf("libmpv.so.2", "libmpv.so.1")
                }
            return listOfNotNull(own) + bundled + system
        }
    }
}

/** setlocale from the C library, which mpv needs to see LC_NUMERIC as "C" before it starts. */
private interface LibC : Library {
    fun setlocale(
        category: Int,
        locale: String?,
    ): Pointer?
}
