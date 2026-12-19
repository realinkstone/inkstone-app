package moe.boundless.desktop.ui.common

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.skia.RuntimeEffect
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EdgeBlurModesTest {
    private fun blurs(
        preference: BlurPreference = BlurPreference.On,
        reduceMotion: Boolean = false,
        processor: Boolean = false,
        supported: Boolean = true,
        step: Int = 0,
    ) = EdgeBlurModes.blurs(preference, reduceMotion, processor, supported, step)

    @Test
    fun `with everything allowed the progressive blur is drawn with all its copies`() {
        assertEquals(EdgeBlurModes.FULL, blurs())
    }

    @Test
    fun `the painted fade only choice turns the blur off`() {
        assertEquals(0, blurs(preference = BlurPreference.Painted))
    }

    @Test
    fun `reduce motion and reduced effects turn the blur off`() {
        assertEquals(0, blurs(reduceMotion = true))
    }

    @Test
    fun `drawing with the processor turns the blur off`() {
        assertEquals(0, blurs(processor = true))
    }

    @Test
    fun `a machine that cannot build the shader gets the painted fade`() {
        assertEquals(0, blurs(supported = false))
    }

    @Test
    fun `the guard steps down to fewer copies and then to the painted fade`() {
        assertEquals(EdgeBlurModes.FULL, blurs(step = 0))
        assertEquals(EdgeBlurModes.LIGHT, blurs(step = 1))
        assertEquals(0, blurs(step = EdgeBlurModes.PAINTED_STEP))
        assertEquals(0, blurs(step = 7))
    }

    @Test
    fun `what holds the blur off is named in the order the checks are made`() {
        fun hold(
            preference: BlurPreference = BlurPreference.On,
            reduce: Boolean = false,
            processor: Boolean = false,
            supported: Boolean = true,
            step: Int = 0,
        ) = EdgeBlurModes.hold(preference, reduce, processor, supported, step)

        assertEquals(BlurHold.None, hold())
        assertEquals(BlurHold.None, hold(step = 1))
        assertEquals(BlurHold.ByChoice, hold(preference = BlurPreference.Painted, reduce = true, processor = true))
        assertEquals(BlurHold.ReducedEffects, hold(reduce = true, processor = true))
        assertEquals(BlurHold.Processor, hold(processor = true, supported = false))
        assertEquals(BlurHold.Unsupported, hold(supported = false, step = 2))
        assertEquals(BlurHold.TooSlow, hold(step = 2))
    }

    @Test
    fun `the software render apis of Skiko are the processor`() {
        assertTrue(EdgeBlurModes.isProcessorApi("SOFTWARE_COMPAT"))
        assertTrue(EdgeBlurModes.isProcessorApi("software"))
        assertTrue(EdgeBlurModes.isProcessorApi(" SOFTWARE_FAST "))
        assertFalse(EdgeBlurModes.isProcessorApi("DIRECT3D"))
        assertFalse(EdgeBlurModes.isProcessorApi("OPENGL"))
        assertFalse(EdgeBlurModes.isProcessorApi(null))
    }
}

class BlurGuardTest {
    private val ms = 1_000_000L

    private fun feed(
        guard: BlurGuard,
        frames: Int,
        nanos: Long,
    ) = repeat(frames) { guard.record(nanos) }

    @Test
    fun `a band drawn within the budget never steps down`() {
        val guard = BlurGuard()
        feed(guard, 600, 1 * ms)
        assertEquals(0, guard.step)
    }

    @Test
    fun `the first frames after a start are not counted, the graphics card builds the shader then`() {
        val guard = BlurGuard()
        feed(guard, BlurGuard.WARMUP, 80 * ms)
        feed(guard, 3 * BlurGuard.WINDOW, 1 * ms)
        assertEquals(0, guard.step)
    }

    @Test
    fun `one slow window is not a verdict but two in a row are`() {
        val guard = BlurGuard()
        feed(guard, BlurGuard.WARMUP, 1 * ms)
        feed(guard, BlurGuard.WINDOW, 9 * ms)
        assertEquals(0, guard.step, "the first slow window is a strike")
        feed(guard, BlurGuard.WINDOW, 1 * ms)
        feed(guard, BlurGuard.WINDOW, 9 * ms)
        assertEquals(0, guard.step, "a good window between clears the strike")
        feed(guard, BlurGuard.WINDOW, 9 * ms)
        assertEquals(1, guard.step, "two slow windows in a row step down")
    }

    @Test
    fun `a few stalls in a good window do not count, the upper quartile decides`() {
        val guard = BlurGuard()
        feed(guard, BlurGuard.WARMUP, 1 * ms)
        repeat(4) {
            repeat(BlurGuard.WINDOW) { i -> guard.record(if (i % 10 == 0) 40 * ms else 1 * ms) }
        }
        assertEquals(0, guard.step)
    }

    @Test
    fun `it steps down twice, to the painted fade, and stops there`() {
        val guard = BlurGuard()
        var stepped = 0
        repeat(40 * BlurGuard.WINDOW) { if (guard.record(10 * ms)) stepped++ }
        assertEquals(2, stepped)
        assertEquals(EdgeBlurModes.PAINTED_STEP, guard.step)
        assertFalse(guard.record(10 * ms), "at the last step it asks for nothing more")
    }

    @Test
    fun `the budget is three milliseconds a frame`() {
        assertEquals(3 * ms, BlurGuard.BUDGET_NANOS)
        val guard = BlurGuard()
        feed(guard, BlurGuard.WARMUP + 10 * BlurGuard.WINDOW, 2_900_000L)
        assertEquals(0, guard.step, "just under the budget")
        feed(guard, 2 * BlurGuard.WINDOW, 3_100_000L)
        assertEquals(1, guard.step, "just over it")
    }

    @Test
    fun `choosing the blur again starts the guard over`() {
        val guard = BlurGuard()
        repeat(40 * BlurGuard.WINDOW) { guard.record(10 * ms) }
        assertEquals(EdgeBlurModes.PAINTED_STEP, guard.step)
        guard.reset()
        assertEquals(0, guard.step)
    }
}

@OptIn(ExperimentalTestApi::class)
class BlurSettingTest {
    private fun folder(): Path = Files.createTempDirectory("blur-setting")

    @Test
    fun `a data folder with no file keeps the blur on`() {
        assertEquals(BlurPreference.On, BlurSettingStore(folder().resolve("blur.properties")).read())
    }

    @Test
    fun `the choice is kept in a small file and read back`() {
        val file = folder().resolve("blur.properties")
        val store = BlurSettingStore(file)
        assertTrue(store.write(BlurPreference.Painted))
        assertEquals(BlurPreference.Painted, BlurSettingStore(file).read())
        assertTrue(store.write(BlurPreference.On))
        assertEquals(BlurPreference.On, BlurSettingStore(file).read())
    }

    @Test
    fun `a file that is not a setting is read as the default`() {
        val file = folder().resolve("blur.properties")
        Files.writeString(file, "edges=sideways\n\u0000garbage")
        assertEquals(BlurPreference.On, BlurSettingStore(file).read())
    }

    @Test
    fun `the policy starts from the file and the choice reaches it`() {
        val file = folder().resolve("blur.properties")
        BlurSettingStore(file).write(BlurPreference.Painted)
        val policy = EdgeBlurPolicy(BlurSettingStore(file), supported = { true })
        assertEquals(BlurPreference.Painted, policy.preference)
        assertEquals(0, policy.blurs(reduceMotion = false))
        assertEquals(BlurHold.ByChoice, policy.hold(reduceMotion = false))

        assertTrue(policy.choose(BlurPreference.On))
        assertEquals(EdgeBlurModes.FULL, policy.blurs(reduceMotion = false))
        assertEquals(BlurPreference.On, BlurSettingStore(file).read())
        assertEquals(0, policy.blurs(reduceMotion = true), "reduce motion holds it off without changing the choice")
        assertEquals(BlurPreference.On, policy.preference)
    }

    @Test
    fun `choosing the blur gives a slow machine another try`() {
        val policy = EdgeBlurPolicy(null, supported = { true })
        repeat(40 * BlurGuard.WINDOW) { policy.guard.record(10_000_000L) }
        assertEquals(0, policy.blurs(reduceMotion = false))
        assertEquals(BlurHold.TooSlow, policy.hold(reduceMotion = false))
        policy.choose(BlurPreference.On)
        assertEquals(EdgeBlurModes.FULL, policy.blurs(reduceMotion = false))
    }

    @Test
    fun `a window that was given no policy draws the painted fade`() =
        runComposeUiTest {
            var seen: EdgeBlurPolicy? = null
            setContent { seen = LocalEdgeBlur.current }
            assertEquals(0, seen!!.blurs(reduceMotion = false))
        }

    @Test
    fun `the processor, as the render api or compatibility mode, holds the blur off for the run`() {
        assertEquals(0, EdgeBlurPolicy(null, drawsOnProcessor = true, supported = { true }).blurs(false))
        assertEquals(BlurHold.Processor, EdgeBlurPolicy(null, drawsOnProcessor = true, supported = { true }).hold(false))
        assertTrue(EdgeBlurPolicy.forThisRun(null, compatibility = true).drawsOnProcessor)
    }
}

class EdgeBlurSpecTest {
    @Test
    fun `the band is the fade and the reach past it, between 48 and 96 dp`() {
        assertEquals(52f, EdgeBlurSpec.spanFor(20f))
        assertEquals(60f, EdgeBlurSpec.spanFor(28f))
        assertEquals(EdgeBlurSpec.MIN_SPAN_DP, EdgeBlurSpec.spanFor(4f))
        assertEquals(EdgeBlurSpec.MAX_SPAN_DP, EdgeBlurSpec.spanFor(400f))
    }

    @Test
    fun `the copies grow in radius and the last one is the radius at the edge`() {
        val sigmas = EdgeBlurSpec.sigmas(3, 20f)
        assertEquals(3, sigmas.size)
        assertEquals(20f, sigmas.last(), 0.001f)
        assertTrue(sigmas[0] < sigmas[1] && sigmas[1] < sigmas[2])
        assertTrue(sigmas[1] - sigmas[0] < sigmas[2] - sigmas[1], "the radius grows faster toward the edge")
    }

    @Test
    fun `the position runs from sharp at the far end of the band to the last copy at the clear distance`() {
        assertEquals(0f, EdgeBlurSpec.position(distance = 52f, clear = 0f, span = 52f, blurs = 3))
        assertEquals(0f, EdgeBlurSpec.position(distance = 400f, clear = 0f, span = 52f, blurs = 3))
        assertEquals(3f, EdgeBlurSpec.position(distance = 0f, clear = 0f, span = 52f, blurs = 3))
        assertEquals(1.5f, EdgeBlurSpec.position(distance = 26f, clear = 0f, span = 52f, blurs = 3), 0.001f)
        assertEquals(
            3f,
            EdgeBlurSpec.position(distance = 10f, clear = 20f, span = 70f, blurs = 3),
            "nearer than the clear distance is the most blur",
        )
    }

    @Test
    fun `the weights are a mix of two neighbours and add up to one`() {
        for (position in listOf(0f, 0.4f, 1f, 1.5f, 2.2f, 3f)) {
            val weights = EdgeBlurSpec.weights(position, 3)
            assertEquals(1f, weights.sum(), 0.001f, "at $position")
            assertTrue(weights.count { it > 0f } <= 2, "at $position only two copies are mixed")
        }
        assertEquals(listOf(1f, 0f, 0f, 0f), EdgeBlurSpec.weights(0f, 3).toList())
        assertEquals(listOf(0f, 0f, 0f, 1f), EdgeBlurSpec.weights(3f, 3).toList())
    }

    @Test
    fun `the content is gone at the clear distance and whole from the fade distance`() {
        assertEquals(0f, EdgeBlurSpec.alpha(0f, 0f, 20f))
        assertEquals(0f, EdgeBlurSpec.alpha(5f, 10f, 30f))
        assertEquals(0.5f, EdgeBlurSpec.alpha(10f, 0f, 20f), 0.001f)
        assertEquals(1f, EdgeBlurSpec.alpha(20f, 0f, 20f))
        assertEquals(1f, EdgeBlurSpec.alpha(90f, 0f, 20f))
    }

    @Test
    fun `the shader source declares a copy for each blur and compiles on this machine`() {
        for (blurs in 1..4) {
            val source = EdgeBlurShader.source(blurs)
            assertTrue("uniform shader c$blurs;" in source)
            assertFalse("uniform shader c${blurs + 1};" in source)
            assertNotNull(RuntimeEffect.makeForShader(source), "$blurs blurs")
        }
        assertTrue(EdgeBlurEngine.available())
    }

    @Test
    fun `a kit is built for the full and the light blur, for one edge or two`() {
        val both = EdgeBlurKit.create(EdgeBlurModes.FULL, 2f, BlurEdge.scrolling(20f), BlurEdge.scrolling(28f))
        val light = EdgeBlurKit.create(EdgeBlurModes.LIGHT, 1f, BlurEdge.scrolling(20f), null)
        assertNotNull(both)
        assertNotNull(light)
        both.onForgotten()
        light.onForgotten()
    }
}
