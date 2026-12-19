package moe.boundless.data.sources.http

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class HttpDateTest {
    private val rfc1123Moment = Instant.fromEpochSeconds(784_111_777)

    @Test
    fun `an RFC 1123 date is read`() {
        assertEquals(rfc1123Moment, parseHttpDate("Sun, 06 Nov 1994 08:49:37 GMT"))
    }

    @Test
    fun `an asctime date is read`() {
        assertEquals(rfc1123Moment, parseHttpDate("Sun Nov  6 08:49:37 1994"))
    }

    @Test
    fun `an asctime date with a two digit day is read`() {
        assertEquals(Instant.fromEpochSeconds(784_111_777 + 7 * 86_400), parseHttpDate("Sun Nov 13 08:49:37 1994"))
    }

    @Test
    fun `an RFC 850 date is read with its two digit year as written`() {
        val moment = parseHttpDate("Sunday, 06-Nov-94 08:49:37 GMT")

        assertEquals(94, moment?.toString()?.substringBefore('-')?.toInt())
        assertEquals("0094-11-06T08:49:37Z", moment.toString())
    }

    @Test
    fun `an RFC 850 date with a four digit year is read`() {
        assertEquals(rfc1123Moment, parseHttpDate("Sunday, 06-Nov-1994 08:49:37 GMT"))
    }

    @Test
    fun `dates around a leap day are exact`() {
        assertEquals(Instant.parse("2024-02-29T23:59:59Z"), parseHttpDate("Thu, 29 Feb 2024 23:59:59 GMT"))
        assertEquals(Instant.parse("2024-03-01T00:00:00Z"), parseHttpDate("Fri, 01 Mar 2024 00:00:00 GMT"))
        assertEquals(Instant.parse("2000-02-29T12:00:00Z"), parseHttpDate("Tue, 29 Feb 2000 12:00:00 GMT"))
    }

    @Test
    fun `the epoch is exact`() {
        assertEquals(Instant.fromEpochSeconds(0), parseHttpDate("Thu, 01 Jan 1970 00:00:00 GMT"))
    }

    @Test
    fun `a date before the epoch is exact`() {
        assertEquals(Instant.parse("1969-12-31T23:59:59Z"), parseHttpDate("Wed, 31 Dec 1969 23:59:59 GMT"))
    }

    @Test
    fun `every month name is read`() {
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        for ((index, name) in months.withIndex()) {
            val expected = Instant.parse("2026-${(index + 1).toString().padStart(2, '0')}-10T10:00:00Z")
            assertEquals(expected, parseHttpDate("Mon, 10 $name 2026 10:00:00 GMT"), name)
        }
    }

    @Test
    fun `a weekday that does not match the date is not checked`() {
        assertEquals(rfc1123Moment, parseHttpDate("Mon, 06 Nov 1994 08:49:37 GMT"))
    }

    @Test
    fun `text that is not a date is null`() {
        for (text in listOf("", "soon", "120", "Sun, 06 Nov 1994", "Sun, 06 Nov 1994 08:49:37", "Sun, 06 Nov 1994 08:49:37 UTC")) {
            assertNull(parseHttpDate(text), text)
        }
    }

    @Test
    fun `an unknown weekday or month is null`() {
        assertNull(parseHttpDate("Sux, 06 Nov 1994 08:49:37 GMT"))
        assertNull(parseHttpDate("Sun, 06 Nof 1994 08:49:37 GMT"))
        assertNull(parseHttpDate("Sun, 06 November 1994 08:49:37 GMT"))
    }

    @Test
    fun `trailing text is null`() {
        assertNull(parseHttpDate("Sun, 06 Nov 1994 08:49:37 GMT extra"))
    }

    @Test
    fun `numbers out of range are null`() {
        assertNull(parseHttpDate("Sun, 32 Nov 1994 08:49:37 GMT"))
        assertNull(parseHttpDate("Sun, 00 Nov 1994 08:49:37 GMT"))
        assertNull(parseHttpDate("Sun, 06 Nov 1994 24:49:37 GMT"))
        assertNull(parseHttpDate("Sun, 06 Nov 1994 08:60:37 GMT"))
        assertNull(parseHttpDate("Sun, 06 Nov 1994 08:49:61 GMT"))
        assertNull(parseHttpDate("Sun, 06 Nov 99999 08:49:37 GMT"))
    }

    @Test
    fun `numbers that are not numbers are null`() {
        assertNull(parseHttpDate("Sun, ab Nov 1994 08:49:37 GMT"))
        assertNull(parseHttpDate("Sun, 06 Nov 1994 08:xx:37 GMT"))
    }

    @Test
    fun `an asctime date cut short is null`() {
        assertNull(parseHttpDate("Sun Nov"))
        assertNull(parseHttpDate("Sun Nov  6 08:49:37"))
    }
}
