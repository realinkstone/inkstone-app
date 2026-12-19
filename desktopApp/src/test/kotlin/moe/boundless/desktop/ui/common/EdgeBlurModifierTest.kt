package moe.boundless.desktop.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Color as SkColor

/** Draws the real modifier on the processor, with stripes as content, and reads the pixels. */
@OptIn(ExperimentalTestApi::class)
class EdgeBlurModifierTest {
    private val policy = EdgeBlurPolicy(store = null, drawsOnProcessor = false, supported = { true })

    @Composable
    private fun Stripes(
        top: Float,
        bottom: Float,
        modifier: Modifier = Modifier,
    ) {
        val kit = rememberEdgeBlurKit(BlurEdge.scrolling(20f), BlurEdge.scrolling(20f))
        assertNotNull(kit, "the kit must be built for a policy that allows the blur")
        Box(
            Modifier
                .size(200.dp, 300.dp)
                .background(Color.Transparent)
                .blurEdges(kit, topStrength = { top }, bottomStrength = { bottom })
                .then(modifier)
                .drawBehind {
                    // Stripes of 4 px: white, black, white, black, all opaque.
                    var y = 0f
                    var white = true
                    while (y < size.height) {
                        drawRect(if (white) Color.White else Color.Black, Offset(0f, y), Size(size.width, 4f))
                        y += 4f
                        white = !white
                    }
                },
        )
    }

    @Composable
    private fun FadedStripes(topStrength: () -> Float = { 1f }) {
        Box(
            Modifier
                .size(200.dp, 300.dp)
                .progressiveFadingEdges(topOpaqueFrom = 20.dp, topStrength = topStrength, bottomFade = 20.dp)
                .drawBehind {
                    var y = 0f
                    var white = true
                    while (y < size.height) {
                        drawRect(if (white) Color.White else Color.Black, Offset(0f, y), Size(size.width, 4f))
                        y += 4f
                        white = !white
                    }
                },
        )
    }

    private fun renderFaded(
        policy: EdgeBlurPolicy,
        reduceMotion: Boolean = false,
    ): Bitmap {
        lateinit var bitmap: Bitmap
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(
                    LocalEdgeBlur provides policy,
                    LocalDensity provides Density(1f),
                    LocalReduceMotion provides reduceMotion,
                ) { FadedStripes() }
            }
            bitmap = onRoot().captureToImage().asSkiaBitmap()
        }
        return bitmap
    }

    private fun assertBlurred(bitmap: Bitmap) {
        assertTrue(bitmap.contrast(36, 8) < 255, "the stripes are blurred 36 px in: ${bitmap.contrast(36, 8)}")
    }

    private fun assertPaintedFade(bitmap: Bitmap) {
        assertEquals(255, bitmap.contrast(36, 8), "the painted fade leaves the stripes sharp")
        assertTrue(bitmap.alpha(1) < 40, "but the edge still fades: ${bitmap.alpha(1)}")
        assertEquals(255, bitmap.alpha(40))
    }

    @Test
    fun the_soft_edges_of_a_list_are_the_blur_when_the_window_allows_it() {
        assertBlurred(renderFaded(policy))
    }

    @Test
    fun the_painted_fade_choice_keeps_the_old_fade() {
        val painted = EdgeBlurPolicy(store = null, supported = { true }).also { it.choose(BlurPreference.Painted) }
        assertPaintedFade(renderFaded(painted))
    }

    @Test
    fun reduce_motion_falls_back_to_the_painted_fade() {
        assertPaintedFade(renderFaded(policy, reduceMotion = true))
    }

    @Test
    fun drawing_with_the_processor_falls_back_to_the_painted_fade() {
        assertPaintedFade(renderFaded(EdgeBlurPolicy(store = null, drawsOnProcessor = true, supported = { true })))
    }

    @Test
    fun a_machine_that_cannot_build_the_shader_falls_back_to_the_painted_fade() {
        assertPaintedFade(renderFaded(EdgeBlurPolicy(store = null, supported = { false })))
    }

    @Test
    fun a_slow_machine_steps_down_to_the_light_blur_and_then_to_the_painted_fade() {
        val slow = EdgeBlurPolicy(store = null, supported = { true })
        assertBlurred(renderFaded(slow))
        repeat(BlurGuard.WARMUP + 2 * BlurGuard.WINDOW) { slow.guard.record(9_000_000L) }
        assertEquals(1, slow.guard.step)
        assertEquals(EdgeBlurModes.LIGHT, slow.blurs(reduceMotion = false))
        assertBlurred(renderFaded(slow))
        repeat(BlurGuard.WARMUP + 2 * BlurGuard.WINDOW) { slow.guard.record(9_000_000L) }
        assertEquals(EdgeBlurModes.PAINTED_STEP, slow.guard.step)
        assertPaintedFade(renderFaded(slow))
    }

    @Test
    fun a_guard_that_finds_the_band_slow_steps_down_while_the_window_draws_and_the_content_never_blanks() =
        runComposeUiTest {
            val strength = mutableFloatStateOf(1f)
            val policy =
                EdgeBlurPolicy(
                    store = null,
                    supported = { true },
                    guard = BlurGuard(budgetNanos = 0L, window = 2, strikesToStep = 1, warmup = 0),
                )
            setContent {
                CompositionLocalProvider(
                    LocalEdgeBlur provides policy,
                    LocalDensity provides Density(1f),
                ) { FadedStripes { strength.floatValue } }
            }
            val steps = mutableListOf<Int>()
            repeat(8) { frame ->
                strength.floatValue = 1f - frame * 0.001f
                waitForIdle()
                val bitmap = onRoot().captureToImage().asSkiaBitmap()
                assertEquals(255, bitmap.alpha(150), "the middle of the content is drawn in every frame")
                assertEquals(255, bitmap.contrast(150, 8), "and stays sharp")
                steps += policy.guard.step
            }
            println("guard steps while drawing: $steps")
            assertEquals(EdgeBlurModes.PAINTED_STEP, policy.guard.step, "it ended on the painted fade")
            assertEquals(0, policy.blurs(reduceMotion = false))
            assertPaintedFade(onRoot().captureToImage().asSkiaBitmap())
        }

    private fun Bitmap.alpha(y: Int): Int = SkColor.getA(getColor(100, y))

    private fun Bitmap.red(y: Int): Int = SkColor.getR(getColor(100, y))

    private fun Bitmap.contrast(
        from: Int,
        count: Int,
    ): Int {
        val reds = (from until from + count).map { red(it) }
        return reds.max() - reds.min()
    }

    private fun render(
        top: Float,
        bottom: Float,
    ): Bitmap {
        lateinit var bitmap: Bitmap
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalEdgeBlur provides policy, LocalDensity provides Density(1f)) { Stripes(top, bottom) }
            }
            bitmap = onRoot().captureToImage().asSkiaBitmap()
        }
        return bitmap
    }

    @Test
    fun the_middle_of_the_content_is_drawn_as_it_is() {
        val bitmap = render(1f, 1f)
        assertEquals(255, bitmap.contrast(150, 8), "stripes in the middle stay sharp")
        assertEquals(255, bitmap.alpha(150))
    }

    @Test
    fun the_top_edge_dissolves_and_blurs_toward_the_edge() {
        dump(render(1f, 1f), "edge-blur-full")
        val bitmap = render(1f, 1f)
        println("top alphas " + (0 until 60 step 4).joinToString { "$it=${bitmap.alpha(it)}" })
        println("top contrast " + (0 until 60 step 8).joinToString { "$it=${bitmap.contrast(it, 8)}" })
        assertTrue(bitmap.alpha(1) < 20, "the very edge is gone: ${bitmap.alpha(1)}")
        assertTrue(bitmap.alpha(10) in 20..250, "the fade is on its way at 10 px: ${bitmap.alpha(10)}")
        assertEquals(255, bitmap.alpha(40), "past the fade the content is whole")
        assertTrue(bitmap.contrast(36, 8) < 255, "the stripes are already blurred 36 px in: ${bitmap.contrast(36, 8)}")
        assertTrue(bitmap.contrast(36, 8) > bitmap.contrast(14, 8), "the blur grows toward the edge")
    }

    @Test
    fun the_bottom_edge_mirrors_the_top() {
        val bitmap = render(1f, 1f)
        println("bottom alphas " + (240 until 300 step 4).joinToString { "$it=${bitmap.alpha(it)}" })
        assertTrue(bitmap.alpha(298) < 20, "the bottom edge is gone: ${bitmap.alpha(298)}")
        assertEquals(255, bitmap.alpha(260))
        assertTrue(bitmap.contrast(258, 8) < 255, "the stripes are blurred 40 px from the bottom")
    }

    @Test
    fun no_strength_draws_the_content_untouched() {
        val bitmap = render(0f, 0f)
        assertEquals(255, bitmap.alpha(1))
        assertEquals(255, bitmap.contrast(0, 8))
        assertEquals(255, bitmap.contrast(292, 8))
    }

    @Test
    fun half_strength_is_between_none_and_full() {
        val none = render(0f, 0f)
        val half = render(0.5f, 0f)
        val full = render(1f, 0f)
        println("alpha at 2 px: none=${none.alpha(2)} half=${half.alpha(2)} full=${full.alpha(2)}")
        assertTrue(half.alpha(2) < none.alpha(2))
        assertTrue(half.alpha(2) > full.alpha(2))
    }
}

private fun dump(
    bitmap: Bitmap,
    name: String,
) {
    val data =
        org.jetbrains.skia.Image
            .makeFromBitmap(bitmap)
            .encodeToData() ?: return
    java.io
        .File("build/ui-shots")
        .apply { mkdirs() }
        .resolve("$name.png")
        .writeBytes(data.bytes)
}
