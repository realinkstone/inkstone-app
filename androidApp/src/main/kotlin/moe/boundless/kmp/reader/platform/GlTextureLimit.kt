package moe.boundless.kmp.reader.platform

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import moe.boundless.feature.reader.platform.ReaderDevice
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The longest side one picture may have to be drawn as a single texture (`GL_MAX_TEXTURE_SIZE`). It is read once, through a pbuffer
 * EGL context, off the main thread, and cached. A device that will not say, or a probe that fails, gets [FALLBACK], which only costs
 * a little tiling. [maxSide] never blocks: before the probe finishes it answers the fallback.
 */
internal class GlTextureLimit(
    dispatcher: CoroutineDispatcher,
    private val probe: () -> Int? = ::probeGl,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val started = AtomicBoolean(false)

    @Volatile
    private var cached: Int? = null

    /** The cached limit, or the fallback until the probe has answered. The first read starts the probe. */
    val maxSide: Int
        get() {
            start()
            return cached ?: FALLBACK
        }

    /** Starts the probe once. */
    fun start() {
        if (started.compareAndSet(false, true)) scope.launch { cached = read() }
    }

    private fun read(): Int =
        try {
            probe()?.takeIf { it > 0 } ?: FALLBACK
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            FALLBACK
        }

    /** The floor. */
    companion object {
        /** Android's floor for a hardware bitmap, which older GPUs enforce. */
        const val FALLBACK: Int = ReaderDevice.DEFAULT_MAX_TEXTURE_SIDE
    }
}

// A 1 by 1 pbuffer context is the cheapest way to ask the GPU. The display is left initialised: the UI toolkit shares it.
private fun probeGl(): Int? {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    if (display == EGL14.EGL_NO_DISPLAY) return null
    val version = IntArray(2)
    if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
    val configs = arrayOfNulls<EGLConfig>(1)
    val count = IntArray(1)
    val wanted =
        intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE,
            EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE,
            EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
    if (!EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) || count[0] < 1) return null
    val config = configs[0] ?: return null
    val context =
        EGL14.eglCreateContext(
            display,
            config,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0,
        )
    if (context == EGL14.EGL_NO_CONTEXT) return null
    val surface =
        EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
    try {
        if (surface == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, surface, surface, context)) return null
        val size = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, size, 0)
        return size[0]
    } finally {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
    }
}
