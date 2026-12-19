package moe.boundless.feature.library.tabs.blocks

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FormulaTest {
    private val data =
        mapOf<String, Value>(
            "stats.month" to Value.Num(42.0),
            "goal" to Value.Num(60.0),
            "series" to Value.Series(listOf(Point("a", 3.0), Point("b", 9.0))),
        )

    private fun run(source: String): Value = evaluateFormula(source) { data[it] }

    private fun number(source: String): Double = (run(source) as Value.Num).value

    @Test
    fun `sums follow the usual order and powers bind tighter than a minus sign`() {
        assertEquals(14.0, number("2 + 3 * 4"))
        assertEquals(20.0, number("(2 + 3) * 4"))
        assertEquals(-4.0, number("-2 ^ 2"))
        assertEquals(1.0, number("7 % 3"))
    }

    @Test
    fun `names read the data of the reading`() {
        assertEquals(18.0, number("max(goal - stats.month, 0)"))
        assertEquals(0.0, number("max(stats.month - goal, 0)"))
    }

    @Test
    fun `a choice only works out the side it takes`() {
        assertEquals(1.0, number("stats.month > 10 ? 1 : nothing_here"))
    }

    @Test
    fun `text joins with a plus and compares without minding capitals`() {
        assertEquals("a1", (run("'a' + 1") as Value.Txt).value)
        assertEquals(true, (run("'Manga' == 'manga'") as Value.Flag).value)
    }

    @Test
    fun `round takes halves up and percent guards a zero whole`() {
        assertEquals(3.0, number("round(2.5)"))
        assertEquals(1.3, number("round(1.25, 1)"))
        assertEquals(0.0, number("percent(5, 0)"))
        assertEquals(70.0, number("percent(42, goal)"))
    }

    @Test
    fun `functions of many take a series or plain numbers`() {
        assertEquals(12.0, number("sum(series)"))
        assertEquals(9.0, number("max(series)"))
        assertEquals(6.0, number("avg(series)"))
        assertEquals(5.0, number("min(5, 8, 13)"))
    }

    @Test
    fun `a mistake says what and where`() {
        assertFailsWith<ScriptError> { run("") }.also { assertEquals(Problem.Empty, it.problem) }
        assertFailsWith<ScriptError> { run("1 +") }.also { assertEquals(Problem.TooSoon, it.problem) }
        assertFailsWith<ScriptError> { run("nope") }.also { assertEquals("\"nope\" at 1 is not a name the script knows", it.text) }
        assertFailsWith<ScriptError> { run("1 / 0") }.also { assertEquals(Problem.DivZero, it.problem) }
        assertFailsWith<ScriptError> { run("'open") }.also { assertEquals(Problem.NoQuote, it.problem) }
        assertFailsWith<ScriptError> { run("sqrt()") }.also { assertEquals("sqrt() needs 1 inputs", it.text) }
    }
}
