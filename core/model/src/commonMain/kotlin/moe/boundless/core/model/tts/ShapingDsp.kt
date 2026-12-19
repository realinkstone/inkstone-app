package moe.boundless.core.model.tts

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The sound shaping applied to a voice after an engine makes it (see [VoiceShaping]): equalizer shelves and a peak, a compressor,
 * pitch and formant shifting, a time stretch for speed, and a short room. Plain mono PCM in [-1, 1] as floats, so it runs the same
 * on every target and on any engine's output.
 */
public object ShapingDsp {
    /** [samples] shaped by [shaping] at [sampleRate]. With nothing to change it returns [samples] unchanged. */
    public fun shape(
        samples: FloatArray,
        sampleRate: Int,
        shaping: VoiceShaping,
        applySpeed: Boolean = true,
    ): FloatArray {
        val s = shaping.clamped()
        if (samples.isEmpty() || (s.isNeutral && (!applySpeed || s.speed == 1.0))) return samples
        var x = samples
        if (s.depthSemitones != 0.0) x = shiftPitch(x, sampleRate, s.depthSemitones)
        if (applySpeed && s.speed != 1.0) x = timeStretch(x, sampleRate, s.speed)
        if (s.warmthDb != 0.0) x = Biquad.lowShelf(sampleRate, WARMTH_HZ, s.warmthDb).process(x)
        if (s.presenceDb != 0.0) x = Biquad.peaking(sampleRate, PRESENCE_HZ, PRESENCE_Q, s.presenceDb).process(x)
        if (s.brightnessDb != 0.0) x = Biquad.highShelf(sampleRate, AIR_HZ, s.brightnessDb).process(x)
        if (s.dynamics != Dynamics.Off) x = compress(x, sampleRate, s.dynamics)
        if (s.roomPercent > 0) x = room(x, sampleRate, s.roomPercent / 100.0)
        return limit(x)
    }

    /**
     * Pitch and formants moved together by [semitones] with the length kept: the audio is resampled (which moves both) and then
     * stretched back to its length. Negative is deeper and sounds like a larger speaker.
     */
    public fun shiftPitch(
        samples: FloatArray,
        sampleRate: Int,
        semitones: Double,
    ): FloatArray {
        if (samples.isEmpty() || semitones == 0.0) return samples
        val ratio = 2.0.pow(semitones / 12.0)
        return timeStretch(resample(samples, ratio), sampleRate, 1.0 / ratio)
    }

    /** [samples] played [ratio] times faster by linear interpolation: shorter by that ratio and higher by it. */
    public fun resample(
        samples: FloatArray,
        ratio: Double,
    ): FloatArray {
        if (samples.isEmpty() || ratio == 1.0) return samples
        val length = max(1, (samples.size / ratio).toInt())
        val out = FloatArray(length)
        for (i in 0 until length) {
            val position = i * ratio
            val index = position.toInt()
            if (index >= samples.size - 1) {
                out[i] = samples[samples.size - 1]
            } else {
                val fraction = (position - index).toFloat()
                out[i] = samples[index] * (1f - fraction) + samples[index + 1] * fraction
            }
        }
        return out
    }

    /**
     * [samples] at [tempo] times the speed with the pitch kept (WSOLA): 2.0 is twice as fast and half as long. Overlapping frames
     * are taken from where they best continue the last one, so a voice is not chopped into a buzz.
     */
    public fun timeStretch(
        samples: FloatArray,
        sampleRate: Int,
        tempo: Double,
    ): FloatArray {
        if (samples.isEmpty() || abs(tempo - 1.0) < 1e-3) return samples
        val frame = (sampleRate * FRAME_SECONDS).toInt().let { it - it % 2 }.coerceAtLeast(64)
        if (samples.size < frame * 2) return resampleToLength(samples, (samples.size / tempo).roundToInt().coerceAtLeast(1))
        val hopOut = frame / 2
        val tolerance = (sampleRate * SEARCH_SECONDS).toInt().coerceAtLeast(1)
        val window = DoubleArray(frame) { 0.5 - 0.5 * cos(2.0 * PI * it / frame) }
        val targetLength = (samples.size / tempo).roundToInt().coerceAtLeast(1)
        val out = DoubleArray(targetLength + frame * 2)
        val weight = DoubleArray(out.size)

        for (i in 0 until frame) {
            out[i] += samples[i] * window[i]
            weight[i] += window[i]
        }
        var previous = 0
        var k = 1
        while (true) {
            val outPos = k * hopOut
            if (outPos >= targetLength) break
            val nominal = (outPos * tempo).roundToInt()
            if (nominal + frame >= samples.size) break
            val natural = previous + hopOut
            var best = nominal
            if (natural + hopOut <= samples.size) {
                var bestScore = Double.NEGATIVE_INFINITY
                val from = max(0, nominal - tolerance)
                val to = min(samples.size - frame, nominal + tolerance)
                var s = from
                while (s <= to) {
                    var score = 0.0
                    var j = 0
                    while (j < hopOut) {
                        score += samples[natural + j] * samples[s + j]
                        j += CORRELATION_STEP
                    }
                    if (score > bestScore) {
                        bestScore = score
                        best = s
                    }
                    s += 1
                }
            }
            for (i in 0 until frame) {
                out[outPos + i] += samples[best + i] * window[i]
                weight[outPos + i] += window[i]
            }
            previous = best
            k++
        }
        val result = FloatArray(targetLength)
        for (i in 0 until targetLength) {
            result[i] = if (weight[i] > 1e-6) (out[i] / weight[i]).toFloat() else 0f
        }
        return result
    }

    private fun resampleToLength(
        samples: FloatArray,
        length: Int,
    ): FloatArray = resample(samples, samples.size.toDouble() / length)

    /** [samples] evened out by a compressor set by [dynamics]. */
    public fun compress(
        samples: FloatArray,
        sampleRate: Int,
        dynamics: Dynamics,
    ): FloatArray {
        val c =
            when (dynamics) {
                Dynamics.Off -> return samples
                Dynamics.Light -> Compressor(-24.0, 1.8, 20.0, 250.0, 1.0)
                Dynamics.Medium -> Compressor(-22.0, 2.5, 15.0, 200.0, 2.0)
                Dynamics.Strong -> Compressor(-26.0, 4.0, 10.0, 150.0, 4.0)
            }
        return compress(samples, sampleRate, c.thresholdDb, c.ratio, c.attackMs, c.releaseMs, c.makeupDb)
    }

    /** [samples] compressed above [thresholdDb] by [ratio], with attack and release times in milliseconds and a makeup gain. */
    public fun compress(
        samples: FloatArray,
        sampleRate: Int,
        thresholdDb: Double,
        ratio: Double,
        attackMs: Double,
        releaseMs: Double,
        makeupDb: Double,
    ): FloatArray {
        val attack = exp(-1.0 / (attackMs * 0.001 * sampleRate))
        val release = exp(-1.0 / (releaseMs * 0.001 * sampleRate))
        val makeup = 10.0.pow(makeupDb / 20.0)
        var envelope = 0.0
        val out = FloatArray(samples.size)
        for (i in samples.indices) {
            val level = abs(samples[i]).toDouble()
            envelope = if (level > envelope) attack * envelope + (1 - attack) * level else release * envelope + (1 - release) * level
            val db = 20.0 * log10(max(envelope, 1e-6))
            val over = db - thresholdDb
            val gainDb = if (over > 0) -(over - over / ratio) else 0.0
            out[i] = (samples[i] * 10.0.pow(gainDb / 20.0) * makeup).toFloat()
        }
        return out
    }

    /**
     * A short room around [samples]: four combs and two all passes (Schroeder), [mix] 0 to 1 of the wet sound, with a 300 ms tail
     * added so the end of a sentence rings out.
     */
    public fun room(
        samples: FloatArray,
        sampleRate: Int,
        mix: Double,
    ): FloatArray {
        if (samples.isEmpty() || mix <= 0.0) return samples
        val tail = (sampleRate * ROOM_TAIL_SECONDS).toInt()
        val length = samples.size + tail
        val input = DoubleArray(length)
        for (i in samples.indices) input[i] = samples[i].toDouble()
        val combDelays = doubleArrayOf(0.0297, 0.0371, 0.0411, 0.0437)
        val wet = DoubleArray(length)
        for (delaySeconds in combDelays) {
            val delay = (delaySeconds * sampleRate).toInt()
            val buffer = DoubleArray(length)
            for (i in 0 until length) {
                val back = if (i >= delay) buffer[i - delay] else 0.0
                buffer[i] = input[i] + COMB_FEEDBACK * back
                wet[i] += buffer[i] * 0.25
            }
        }
        var diffused = wet
        for ((delaySeconds, gain) in listOf(0.005 to 0.7, 0.0017 to 0.7)) {
            val delay = (delaySeconds * sampleRate).toInt()
            val next = DoubleArray(length)
            for (i in 0 until length) {
                val delayedIn = if (i >= delay) diffused[i - delay] else 0.0
                val delayedOut = if (i >= delay) next[i - delay] else 0.0
                next[i] = -gain * diffused[i] + delayedIn + gain * delayedOut
            }
            diffused = next
        }
        val out = FloatArray(length)
        val wetGain = mix * WET_LEVEL
        for (i in 0 until length) out[i] = (input[i] * (1.0 - mix * 0.4) + diffused[i] * wetGain).toFloat()
        return out
    }

    /** [samples] scaled down when they would clip, so shaping never distorts. */
    public fun limit(samples: FloatArray): FloatArray {
        var peak = 0f
        for (s in samples) peak = max(peak, abs(s))
        if (peak <= LIMIT) return samples
        val scale = LIMIT / peak
        return FloatArray(samples.size) { samples[it] * scale }
    }

    private class Compressor(
        val thresholdDb: Double,
        val ratio: Double,
        val attackMs: Double,
        val releaseMs: Double,
        val makeupDb: Double,
    )

    private const val WARMTH_HZ = 110.0
    private const val PRESENCE_HZ = 3_000.0
    private const val PRESENCE_Q = 1.0
    private const val AIR_HZ = 6_000.0
    private const val FRAME_SECONDS = 0.030
    private const val SEARCH_SECONDS = 0.008
    private const val CORRELATION_STEP = 2
    private const val ROOM_TAIL_SECONDS = 0.3
    private const val COMB_FEEDBACK = 0.78
    private const val WET_LEVEL = 0.6
    private const val LIMIT = 0.98f
}

/** One biquad filter (the RBJ cookbook), run over a block of samples. */
internal class Biquad(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    fun process(input: FloatArray): FloatArray {
        val out = FloatArray(input.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in input.indices) {
            val x = input[i].toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            out[i] = y.toFloat()
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
        }
        return out
    }

    companion object {
        fun lowShelf(
            sampleRate: Int,
            frequency: Double,
            gainDb: Double,
        ): Biquad {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w)
            val alpha = sin(w) / 2.0 * sqrt((a + 1.0 / a) * (1.0 / SLOPE - 1.0) + 2.0)
            val beta = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1) + (a - 1) * cosW + beta
            return Biquad(
                a * ((a + 1) - (a - 1) * cosW + beta) / a0,
                2.0 * a * ((a - 1) - (a + 1) * cosW) / a0,
                a * ((a + 1) - (a - 1) * cosW - beta) / a0,
                -2.0 * ((a - 1) + (a + 1) * cosW) / a0,
                ((a + 1) + (a - 1) * cosW - beta) / a0,
            )
        }

        fun highShelf(
            sampleRate: Int,
            frequency: Double,
            gainDb: Double,
        ): Biquad {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w)
            val alpha = sin(w) / 2.0 * sqrt((a + 1.0 / a) * (1.0 / SLOPE - 1.0) + 2.0)
            val beta = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1) - (a - 1) * cosW + beta
            return Biquad(
                a * ((a + 1) + (a - 1) * cosW + beta) / a0,
                -2.0 * a * ((a - 1) + (a + 1) * cosW) / a0,
                a * ((a + 1) + (a - 1) * cosW - beta) / a0,
                2.0 * ((a - 1) - (a + 1) * cosW) / a0,
                ((a + 1) - (a - 1) * cosW - beta) / a0,
            )
        }

        fun peaking(
            sampleRate: Int,
            frequency: Double,
            q: Double,
            gainDb: Double,
        ): Biquad {
            val a = 10.0.pow(gainDb / 40.0)
            val w = 2.0 * PI * frequency / sampleRate
            val cosW = cos(w)
            val alpha = sin(w) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            return Biquad(
                (1.0 + alpha * a) / a0,
                -2.0 * cosW / a0,
                (1.0 - alpha * a) / a0,
                -2.0 * cosW / a0,
                (1.0 - alpha / a) / a0,
            )
        }

        private const val SLOPE = 1.0
    }
}
