package moe.boundless.core.model.backup

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val HOUR = 3_600_000L

class FlutterTimeTest {
    private val utc: (Long) -> Long = { 0L }

    private fun epoch(
        text: String,
        offset: (Long) -> Long = utc,
    ): Long? = FlutterTime.parse(text, offset)?.epochMillis

    @Test
    fun `a three digit fraction with Z`() {
        assertEquals(1_770_749_130_250L, epoch("2026-02-10T18:45:30.250Z"))
    }

    @Test
    fun `a six digit fraction is cut to milliseconds`() {
        assertEquals(1_770_749_130_250L, epoch("2026-02-10T18:45:30.250000Z"))
        assertEquals(1_770_749_130_250L, epoch("2026-02-10T18:45:30.250999Z"))
    }

    @Test
    fun `zero to nine fractional digits are read`() {
        assertEquals(1_770_749_130_000L, epoch("2026-02-10T18:45:30Z"))
        assertEquals(1_770_749_130_200L, epoch("2026-02-10T18:45:30.2Z"))
        assertEquals(1_770_749_130_250L, epoch("2026-02-10T18:45:30.25Z"))
        assertEquals(1_770_749_130_250L, epoch("2026-02-10T18:45:30.250123456Z"))
        assertEquals(1_770_749_130_250L, epoch("2026-02-10T18:45:30,250Z"))
    }

    @Test
    fun `a space stands for the T`() {
        assertEquals(1_770_749_130_250L, epoch("2026-02-10 18:45:30.250Z"))
        assertEquals(1_770_749_130_250L, epoch("2026-02-10 18:45:30.250 Z"))
    }

    @Test
    fun `text with no zone is local time through the offset function`() {
        var asked: Long? = null
        val parsed =
            FlutterTime.parse("2026-02-10T18:45:30.250") { wall ->
                asked = wall
                3 * HOUR
            }

        assertEquals(1_770_749_130_250L, asked)
        assertEquals(1_770_749_130_250L - 3 * HOUR, parsed?.epochMillis)
        assertEquals(false, parsed?.hadZone)
    }

    @Test
    fun `a zone less six digit fraction is local time cut to milliseconds`() {
        val parsed = FlutterTime.parse("2026-09-22T00:00:00.123456", utc)

        assertEquals(epoch("2026-09-22T00:00:00.123Z"), parsed?.epochMillis)
        assertEquals(false, parsed?.hadZone)
    }

    @Test
    fun `a zone in the text never asks for the local offset`() {
        val neverCalled: (Long) -> Long = { error("the local offset was asked for") }

        assertEquals(1_770_749_130_250L, FlutterTime.parse("2026-02-10T18:45:30.250Z", neverCalled)?.epochMillis)
        assertEquals(1_770_749_130_250L - 2 * HOUR, FlutterTime.parse("2026-02-10T18:45:30.250+02:00", neverCalled)?.epochMillis)
        assertEquals(true, FlutterTime.parse("2026-02-10T18:45:30.250+02:00", neverCalled)?.hadZone)
    }

    @Test
    fun `numeric zones in the three shapes`() {
        val utcTime = 1_770_749_130_000L

        assertEquals(utcTime - 5 * HOUR - 30 * 60_000L, epoch("2026-02-10T18:45:30+05:30"))
        assertEquals(utcTime - 5 * HOUR - 30 * 60_000L, epoch("2026-02-10T18:45:30+0530"))
        assertEquals(utcTime - 5 * HOUR, epoch("2026-02-10T18:45:30+05"))
        assertEquals(utcTime + 8 * HOUR, epoch("2026-02-10T18:45:30-08:00"))
        assertEquals(utcTime + 3 * HOUR + 30 * 60_000L, epoch("2026-02-10T18:45:30-0330"))
    }

    @Test
    fun `a zone moves the date across midnight and a year end`() {
        assertEquals(epoch("2026-12-31T23:30:00Z"), epoch("2027-01-01T01:30:00+02:00"))
        assertEquals(epoch("2027-01-01T01:00:00Z"), epoch("2026-12-31T20:00:00-05:00"))
    }

    @Test
    fun `a date alone is local midnight`() {
        val parsed = FlutterTime.parse("2026-02-10", utc)

        assertEquals(1_770_681_600_000L, parsed?.epochMillis)
        assertEquals(false, parsed?.hadZone)
    }

    @Test
    fun `hours and minutes may stand without seconds`() {
        assertEquals(1_770_749_100_000L, epoch("2026-02-10T18:45Z"))
        assertEquals(1_770_746_400_000L, epoch("2026-02-10T18Z"))
    }

    @Test
    fun `leap days`() {
        assertEquals(1_709_208_000_000L, epoch("2024-02-29T12:00:00Z"))
        assertEquals(951_782_400_000L, epoch("2000-02-29T00:00:00Z"))
        assertNull(epoch("2023-02-29T12:00:00Z"))
        assertNull(epoch("1900-02-29T12:00:00Z"))
        assertNull(epoch("2100-02-29T12:00:00Z"))
        assertEquals(-2_203_891_200_000L, epoch("1900-03-01T00:00:00Z"))
        assertEquals(4_107_542_400_000L, epoch("2100-03-01T00:00:00Z"))
    }

    @Test
    fun `year edges`() {
        assertEquals(0L, epoch("1970-01-01T00:00:00.000Z"))
        assertEquals(-1L, epoch("1969-12-31T23:59:59.999Z"))
        assertEquals(1_798_761_599_999L, epoch("2026-12-31T23:59:59.999Z"))
        assertEquals(1_798_761_600_000L, epoch("2027-01-01T00:00:00.000Z"))
        assertEquals(2_147_483_647_000L, epoch("2038-01-19T03:14:07Z"))
        assertEquals(-62_135_596_800_000L, epoch("0001-01-01T00:00:00.000Z"))
        assertEquals(-62_167_219_200_000L, epoch("0000-01-01T00:00:00.000Z"))
        assertEquals(253_402_300_799_999L, epoch("9999-12-31T23:59:59.999Z"))
        assertEquals(253_402_300_800_000L, epoch("+10000-01-01T00:00:00.000Z"))
    }

    @Test
    fun `a signed year of six digits and a negative year`() {
        assertEquals(epoch("+010000-01-01T00:00:00Z"), epoch("+10000-01-01T00:00:00Z"))
        assertEquals(-62_198_755_200_000L, epoch("-0001-01-01T00:00:00Z"))
    }

    @Test
    fun `text that is not a time is null`() {
        for (
        text in
        listOf(
            "",
            "yesterday",
            "2026",
            "2026-02",
            "2026-13-01T00:00:00Z",
            "2026-00-10T00:00:00Z",
            "2026-02-00T00:00:00Z",
            "2026-02-30T00:00:00Z",
            "2026-02-10T24:00:00Z",
            "2026-02-10T18:60:00Z",
            "2026-02-10T18:45:60Z",
            "2026-02-10T18:45:30.Z",
            "2026-02-10T18:45:30Zjunk",
            "2026-02-10T18:45:30 ",
            "2026-02-10T18:45:30+25:00",
            "2026-02-10T18:45:30+05:3",
            "2026-02-10T",
            "2026-02-10x18:45:30Z",
            " 2026-02-10T18:45:30Z",
            "20260210T184530Z",
            "26-02-10T18:45:30Z",
            "1234567-01-01T00:00:00Z",
            "2026-2-10T18:45:30Z",
            "２０２６-02-10T18:45:30Z",
        )
        ) {
            assertNull(epoch(text), "'$text'")
        }
    }

    @Test
    fun `a time past the range Dart holds is null`() {
        assertNull(epoch("+275761-01-01T00:00:00Z"))
        assertEquals(8_640_000_000_000_000L, epoch("+275760-09-13T00:00:00.000Z"))
    }

    @Test
    fun `format writes UTC with milliseconds and a Z`() {
        assertEquals("2026-02-10T18:45:30.250Z", FlutterTime.format(1_770_749_130_250L))
        assertEquals("1970-01-01T00:00:00.000Z", FlutterTime.format(0L))
        assertEquals("1969-12-31T23:59:59.999Z", FlutterTime.format(-1L))
        assertEquals("2024-02-29T12:00:00.000Z", FlutterTime.format(1_709_208_000_000L))
        assertEquals("0000-01-01T00:00:00.000Z", FlutterTime.format(-62_167_219_200_000L))
        assertEquals("9999-12-31T23:59:59.999Z", FlutterTime.format(253_402_300_799_999L))
    }

    @Test
    fun `format prints a sign and six digits outside the four digit years as Dart does`() {
        assertEquals("+010000-01-01T00:00:00.000Z", FlutterTime.format(253_402_300_800_000L))
        assertEquals("-0001-01-01T00:00:00.000Z", FlutterTime.format(-62_198_755_200_000L))
        assertEquals("-010000-01-01T00:00:00.000Z", FlutterTime.format(epoch("-010000-01-01T00:00:00Z")!!))
    }

    @Test
    fun `parsing what format wrote gives the same millisecond`() {
        val random = Random(2026)
        repeat(2_000) {
            val millis = random.nextLong(-62_167_219_200_000L, 253_402_300_800_000L)

            val parsed = FlutterTime.parse(FlutterTime.format(millis), utc)

            assertEquals(millis, parsed?.epochMillis)
            assertTrue(parsed?.hadZone == true)
        }
    }

    @Test
    fun `format and parse agree across the whole range of years`() {
        val random = Random(99)
        repeat(1_000) {
            val millis = random.nextLong(-8_640_000_000_000_000L, 8_640_000_000_000_001L)

            assertEquals(millis, epoch(FlutterTime.format(millis)))
        }
    }

    @Test
    fun `every day boundary of two years round trips`() {
        var millis = 1_546_300_800_000L
        val end = 1_609_459_200_000L
        while (millis < end) {
            assertEquals(millis, epoch(FlutterTime.format(millis)))
            assertEquals(millis + 86_399_999L, epoch(FlutterTime.format(millis + 86_399_999L)))
            millis += 86_400_000L
        }
        assertFalse(millis < end)
    }
}
