package moe.boundless.core.js

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected texts come from running `String(x)` in V8 and JavaScriptCore. */
class JsNumberTextTest {
    @Test
    fun `numbers print the way JavaScript prints them`() {
        val cases =
            listOf(
                0.1 to "0.1",
                0.5 to "0.5",
                1.0 to "1",
                1.5 to "1.5",
                100.0 to "100",
                1e21 to "1e+21",
                1e-7 to "1e-7",
                123456789012345680000.0 to "123456789012345680000",
                1.5e300 to "1.5e+300",
                5e-324 to "5e-324",
                2.2250738585072014e-308 to "2.2250738585072014e-308",
                Double.MAX_VALUE to "1.7976931348623157e+308",
                0.000001 to "0.000001",
                0.0000012345 to "0.0000012345",
                123.456 to "123.456",
                1e6 to "1000000",
                1.0000000000000002 to "1.0000000000000002",
                9007199254740991.0 to "9007199254740991",
                0.1 + 0.2 to "0.30000000000000004",
                Math.PI to "3.141592653589793",
                Math.E to "2.718281828459045",
                1e100 to "1e+100",
                12345678901234567890.0 to "12345678901234567000",
                1.0 / 3 to "0.3333333333333333",
                -2.0 / 3 to "-0.6666666666666666",
                4.35 to "4.35",
                1.005 to "1.005",
                1e22 to "1e+22",
                1e23 to "1e+23",
                123456789.123456789 to "123456789.12345679",
                999999999999999900000.0 to "999999999999999900000",
                1.5e-7 to "1.5e-7",
                0.00001234 to "0.00001234",
                -1e21 to "-1e+21",
                -1e-7 to "-1e-7",
                Math.pow(2.0, 70.0) to "1.1805916207174113e+21",
                Math.pow(2.0, 100.0) to "1.2676506002282294e+30",
                Double.fromBits(0x45246c993044fd54L) to "1.2345678901234566e+25",
            )
        for ((value, expected) in cases) {
            assertEquals(expected, jsNumberText(value), "for $value")
        }
    }

    @Test
    fun `zero negative zero and the special values`() {
        assertEquals("0", jsNumberText(0.0))
        assertEquals("0", jsNumberText(-0.0))
        assertEquals("NaN", jsNumberText(Double.NaN))
        assertEquals("Infinity", jsNumberText(Double.POSITIVE_INFINITY))
        assertEquals("-Infinity", jsNumberText(Double.NEGATIVE_INFINITY))
    }
}
