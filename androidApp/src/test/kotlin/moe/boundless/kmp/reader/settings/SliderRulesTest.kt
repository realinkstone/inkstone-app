package moe.boundless.kmp.reader.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class SliderRulesTest {
    @Test
    fun `percent rows round to a whole number`() {
        assertEquals(SliderLabel(ValueKind.Percent, "100"), SliderRules.label("brightness", 99.6))
        assertEquals(SliderLabel(ValueKind.Percent, "40"), SliderRules.label("dimmerOpacity", 40.2))
        assertEquals(SliderLabel(ValueKind.Percent, "110"), SliderRules.label("fontSize", 110.0))
        assertEquals(SliderLabel(ValueKind.Percent, "10"), SliderRules.label("volumeKeyScrollPercent", 10.0))
    }

    @Test
    fun `point and millisecond rows keep their unit`() {
        assertEquals(SliderLabel(ValueKind.Points, "14"), SliderRules.label("paragraphSpacing", 14.0))
        assertEquals(SliderLabel(ValueKind.Points, "0"), SliderRules.label("pageSpacing", 0.0))
        assertEquals(SliderLabel(ValueKind.Milliseconds, "100"), SliderRules.label("flashDurationMs", 100.0))
        assertEquals(SliderLabel(ValueKind.PixelsPerSecond, "60"), SliderRules.label("autoScrollSpeed", 60.0))
    }

    @Test
    fun `line spacing and the tap cooldown show one decimal`() {
        assertEquals(SliderLabel(ValueKind.Multiplier, "1.0"), SliderRules.label("lineSpacing", 1.0))
        assertEquals(SliderLabel(ValueKind.Multiplier, "1.3"), SliderRules.label("lineSpacing", 1.2999999999999998))
        assertEquals(SliderLabel(ValueKind.Seconds, "0.5"), SliderRules.label("postScrollTapCooldown", 0.5))
        assertEquals(SliderLabel(ValueKind.Seconds, "0.0"), SliderRules.label("postScrollTapCooldown", 0.0))
    }

    @Test
    fun `refresh every names one page apart from many`() {
        assertEquals(SliderLabel(ValueKind.EveryPage, "1"), SliderRules.label("flashEveryPages", 1.0))
        assertEquals(SliderLabel(ValueKind.EveryPages, "3"), SliderRules.label("flashEveryPages", 3.0))
    }

    @Test
    fun `auto page turn reads off at zero`() {
        assertEquals(SliderLabel(ValueKind.Off, "0"), SliderRules.label("autoPageTurnSeconds", 0.0))
        assertEquals(SliderLabel(ValueKind.Seconds, "5"), SliderRules.label("autoPageTurnSeconds", 5.0))
    }

    @Test
    fun `an unknown slider shows the bare number`() {
        assertEquals(SliderLabel(ValueKind.Plain, "7"), SliderRules.label("somethingNew", 7.0))
    }

    @Test
    fun `one decimal does not depend on the locale and handles a negative`() {
        assertEquals("0.1", SliderRules.oneDecimal(0.1))
        assertEquals("2.0", SliderRules.oneDecimal(1.96))
        assertEquals("-0.5", SliderRules.oneDecimal(-0.5))
    }

    @Test
    fun `a value snaps to the nearest step from the minimum`() {
        assertEquals(60.0, SliderRules.snap(62.0, 60.0, 160.0, 5.0))
        assertEquals(65.0, SliderRules.snap(63.0, 60.0, 160.0, 5.0))
        assertEquals(100.0, SliderRules.snap(97.6, 0.0, 200.0, 10.0))
    }

    @Test
    fun `a value outside the range is held to it`() {
        assertEquals(0.0, SliderRules.snap(-4.0, 0.0, 24.0, 1.0))
        assertEquals(24.0, SliderRules.snap(99.0, 0.0, 24.0, 1.0))
    }

    @Test
    fun `a tenth step leaves no floating point noise`() {
        assertEquals(1.1, SliderRules.snap(1.1000000000000001, 0.8, 2.0, 0.1))
        assertEquals(0.3, SliderRules.snap(0.31, 0.0, 2.0, 0.1))
        assertEquals(2.0, SliderRules.snap(1.96, 0.8, 2.0, 0.1))
    }

    @Test
    fun `a range that the step does not divide ends on the last full step`() {
        assertEquals(24.0, SliderRules.gridMax(0.0, 25.0, 6.0))
        assertEquals(24.0, SliderRules.snap(25.0, 0.0, 25.0, 6.0))
        assertEquals(25.0, SliderRules.gridMax(0.0, 25.0, 1.0))
    }

    @Test
    fun `a zero step or an empty range changes nothing but the bounds`() {
        assertEquals(5.0, SliderRules.snap(5.0, 0.0, 10.0, 0.0))
        assertEquals(3.0, SliderRules.snap(9.0, 3.0, 3.0, 1.0))
    }

    @Test
    fun `a coarse slider gets a tick for each step and a fine one gets none`() {
        // Margins: 60 to 160 in steps of 5 is 20 intervals, 19 ticks between the ends.
        assertEquals(19, SliderRules.steps(60.0, 160.0, 5.0))
        // Auto scroll speed: 180 intervals would be a comb, so it moves continuously.
        assertEquals(0, SliderRules.steps(20.0, 200.0, 1.0))
        assertEquals(0, SliderRules.steps(0.0, 1.0, 1.0))
        assertEquals(0, SliderRules.steps(0.0, 10.0, 0.0))
    }

    @Test
    fun `the tick limit is an inclusive bound`() {
        val atLimit = SliderRules.MAX_TICKS + 1
        assertEquals(SliderRules.MAX_TICKS, SliderRules.steps(0.0, atLimit.toDouble(), 1.0))
        assertEquals(0, SliderRules.steps(0.0, atLimit + 1.0, 1.0))
    }
}
