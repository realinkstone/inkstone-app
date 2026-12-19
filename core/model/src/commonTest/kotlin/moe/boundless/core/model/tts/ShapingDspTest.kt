package moe.boundless.core.model.tts

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class ShapingDspTest {
    private val rate = 24_000

    private fun sine(
        hz: Double,
        seconds: Double,
        amplitude: Double = 0.5,
    ) = FloatArray((rate * seconds).toInt()) { (amplitude * sin(2.0 * PI * hz * it / rate)).toFloat() }

    // Frequency from rising zero crossings over the middle of the block, where filters have settled.
    private fun frequency(samples: FloatArray): Double {
        val from = samples.size / 5
        val to = samples.size * 4 / 5
        var crossings = 0
        for (i in from + 1 until to) if (samples[i - 1] <= 0f && samples[i] > 0f) crossings++
        return crossings / ((to - from).toDouble() / rate)
    }

    private fun peak(
        samples: FloatArray,
        fromFraction: Double = 0.3,
    ): Double {
        var p = 0.0
        for (i in (samples.size * fromFraction).toInt() until samples.size) p = max(p, abs(samples[i].toDouble()))
        return p
    }

    private fun db(ratio: Double) = 20.0 * log10(ratio)

    @Test
    fun `a pitch shift down an octave halves the frequency and keeps the length`() {
        val x = sine(220.0, 1.0)
        val y = ShapingDsp.shiftPitch(x, rate, -12.0)
        val hz = frequency(y)
        assertTrue(hz in 104.0..116.0, "frequency $hz")
        assertTrue(abs(y.size - x.size) < x.size / 25, "length ${y.size} against ${x.size}")
    }

    @Test
    fun `a pitch shift up raises the frequency`() {
        val y = ShapingDsp.shiftPitch(sine(220.0, 1.0), rate, 12.0)
        assertTrue(frequency(y) in 418.0..462.0, "frequency ${frequency(y)}")
    }

    @Test
    fun `a time stretch changes the length and keeps the pitch`() {
        val x = sine(200.0, 1.0)
        val fast = ShapingDsp.timeStretch(x, rate, 2.0)
        assertTrue(abs(fast.size - x.size / 2) < x.size / 25, "length ${fast.size}")
        assertTrue(frequency(fast) in 190.0..210.0, "frequency ${frequency(fast)}")
        val slow = ShapingDsp.timeStretch(x, rate, 0.5)
        assertTrue(abs(slow.size - x.size * 2) < x.size / 12, "length ${slow.size}")
        assertTrue(frequency(slow) in 190.0..210.0, "frequency ${frequency(slow)}")
    }

    @Test
    fun `warmth lifts the low end and leaves the middle alone`() {
        val low = ShapingDsp.shape(sine(60.0, 1.0, 0.1), rate, VoiceShaping(warmthDb = 6.0))
        val mid = ShapingDsp.shape(sine(2_000.0, 1.0, 0.1), rate, VoiceShaping(warmthDb = 6.0))
        assertTrue(db(peak(low) / 0.1) in 4.5..7.5, "low gain ${db(peak(low) / 0.1)}")
        assertTrue(abs(db(peak(mid) / 0.1)) < 1.0, "mid gain ${db(peak(mid) / 0.1)}")
    }

    @Test
    fun `brightness lifts the high end and presence lifts three kilohertz`() {
        val high = ShapingDsp.shape(sine(9_000.0, 1.0, 0.1), rate, VoiceShaping(brightnessDb = 6.0))
        assertTrue(db(peak(high) / 0.1) in 4.5..7.5, "high gain ${db(peak(high) / 0.1)}")
        val presence = ShapingDsp.shape(sine(3_000.0, 1.0, 0.1), rate, VoiceShaping(presenceDb = 4.0))
        assertTrue(db(peak(presence) / 0.1) in 3.0..5.0, "presence gain ${db(peak(presence) / 0.1)}")
    }

    @Test
    fun `a strong compressor pulls a loud tone down and leaves a quiet one`() {
        val loud = ShapingDsp.compress(sine(200.0, 1.0, 0.7), rate, Dynamics.Strong)
        val quiet = ShapingDsp.compress(sine(200.0, 1.0, 0.002), rate, Dynamics.Strong)
        assertTrue(peak(loud) < 0.7 * 0.85 * 1.7, "loud ${peak(loud)}")
        // The loud tone loses gain over the makeup; the quiet one only gets the makeup (4 dB).
        assertTrue(db(peak(quiet) / 0.002) in 3.0..5.0, "quiet gain ${db(peak(quiet) / 0.002)}")
        assertTrue(db(peak(loud) / 0.7) < db(peak(quiet) / 0.002) - 3.0)
    }

    @Test
    fun `a room adds a tail and a mix of zero changes nothing`() {
        val x = sine(300.0, 0.5, 0.4)
        val wet = ShapingDsp.room(x, rate, 0.5)
        assertTrue(wet.size > x.size)
        var tail = 0.0
        for (i in x.size until wet.size) tail = max(tail, abs(wet[i].toDouble()))
        assertTrue(tail > 0.01, "tail $tail")
        assertContentEquals(x, ShapingDsp.room(x, rate, 0.0))
    }

    @Test
    fun `a neutral shaping returns the same samples and the chain never clips`() {
        val x = sine(300.0, 0.3, 0.9)
        assertContentEquals(x, ShapingDsp.shape(x, rate, VoiceShaping()))
        val shaped = ShapingDsp.shape(x, rate, ShapingPresets.GravitasEpic.shaping.copy(warmthDb = 9.0, dynamics = Dynamics.Strong))
        assertTrue(peak(shaped, 0.0) <= 0.981, "peak ${peak(shaped, 0.0)}")
    }

    @Test
    fun `the gravitas preset makes a longer deeper result`() {
        val x = sine(200.0, 1.5)
        val y = ShapingDsp.shape(x, rate, ShapingPresets.GravitasDeep.shaping)
        assertTrue(frequency(y) < 200.0 * 0.95, "frequency ${frequency(y)}")
        assertTrue(y.size > x.size, "speed 0.95 is longer")
    }
}
