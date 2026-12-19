package moe.boundless.data.backup.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JsonTokenizerTest {
    @Test
    fun readsEveryEscapeOfAString() {
        val t = tokenizerOf("\"q\\\" b\\\\ s\\/ \\b\\f\\n\\r\\t \\u0041\\u00e9\\u00E9\"")
        assertEquals("q\" b\\ s/ \b\u000C\n\r\t Aéé", t.nextString())
        t.endDocument()
    }

    @Test
    fun joinsSurrogatePairsAndKeepsLoneSurrogates() {
        assertEquals("😀", tokenizerOf("\"\\ud83d\\ude00\"").nextString())
        assertEquals("😀", tokenizerOf("\"😀\"").nextString())
        assertEquals("a\uD800b", tokenizerOf("\"a\\ud800b\"").nextString())
    }

    @Test
    fun keepsMultiByteTextAcrossEscapesAndRefills() {
        val text = "龍の書 😀 كتاب"
        val source = trickle("\"$text\\n$text\"", chunk = 1)
        assertEquals("$text\n$text", JsonTokenizer(source).nextString())
    }

    @Test
    fun keepsNumbersAsTextUntilAsked() {
        val t = tokenizerOf("[1.50, -0, 1E+2, 12345678901234567890, 0.1e-7]")
        t.beginArray()
        val texts = mutableListOf<String>()
        while (t.hasNext()) texts.add(t.nextNumberText())
        t.endArray()
        assertEquals(listOf("1.50", "-0", "1E+2", "12345678901234567890", "0.1e-7"), texts)
    }

    @Test
    fun refusesNumbersJsonRefuses() {
        for (bad in listOf("01", "1.", "-", ".5", "1e", "1e+", "--1", "1.2.3", "0x10", "+1", "1-")) {
            assertFailsWith<JsonSyntaxException>("number $bad") { tokenizerOf(bad).also { it.nextNumberText() }.endDocument() }
        }
    }

    @Test
    fun readsLiterals() {
        val t = tokenizerOf("[true, false, null]")
        t.beginArray()
        assertTrue(t.nextBoolean())
        assertFalse(t.nextBoolean())
        t.nextNull()
        assertFalse(t.hasNext())
        t.endArray()
        t.endDocument()
    }

    @Test
    fun refusesBrokenLiterals() {
        for (bad in listOf("tru", "nul", "fals", "True", "nulll", "[truefalse]")) {
            assertFailsWith<JsonSyntaxException>("literal $bad") { tokenizerOf(bad).also { it.skipValue() }.endDocument() }
        }
    }

    @Test
    fun yieldsOneElementPerArrayElement() {
        val t = tokenizerOf("""[1, "a", {"b": [true, null]}, []]""")
        val elements = t.arrayElements().asSequence().toList()
        assertEquals(Json.parseToJsonElement("""[1, "a", {"b": [true, null]}, []]""").let { (it as JsonArray).toList() }, elements)
        t.endDocument()
    }

    @Test
    fun buildsAnObjectInFileOrderWithTheLastDuplicateWinning() {
        val text = """{"b": 1, "a": 2, "b": 3}"""
        val tree = tokenizerOf(text).nextElement() as JsonObject
        assertEquals(Json.parseToJsonElement(text), tree)
        assertEquals(listOf("b", "a"), tree.keys.toList())
        assertEquals(JsonPrimitive(3).toString(), tree.getValue("b").toString())
    }

    @Test
    fun skipsAValueWithoutBuildingIt() {
        val t = tokenizerOf("""{"skip": {"deep": [1, 2, {"x": "y"}]}, "keep": 7}""")
        t.beginObject()
        assertEquals("skip", t.nextName())
        t.skipValue()
        assertEquals("keep", t.nextName())
        assertEquals("7", t.nextNumberText())
        t.endObject()
        t.endDocument()
        assertEquals(0L, t.nodesBuilt)
    }

    @Test
    fun countsTheNodesItBuilds() {
        val t = tokenizerOf("""{"a": [1, 2], "b": null}""")
        t.nextElement()
        // The object, its array, the two numbers and the null.
        assertEquals(5L, t.nodesBuilt)
    }

    @Test
    fun acceptsWhitespaceAndABom() {
        val t = tokenizerOf("$BOM_CHAR \n\t\r [ 1 , 2 ] \n")
        t.beginArray()
        assertEquals("1", t.nextNumberText())
        assertEquals("2", t.nextNumberText())
        t.endArray()
        t.endDocument()
    }

    @Test
    fun refusesBrokenStructure() {
        val bad =
            listOf(
                "",
                "   ",
                "[1,]",
                "[,1]",
                "[1 2]",
                "[1}",
                "{\"a\":1,}",
                "{\"a\" 1}",
                "{a:1}",
                "{'a':1}",
                "{\"a\":}",
                "[1",
                "{\"a\":1",
                "\"open",
                "[\"a\" \"b\"]",
                "{\"a\":1 \"b\":2}",
                "\"bad \\q escape\"",
                "\"bad \\u12G4 escape\"",
                "\"cut \\u12",
                "\"cut \\",
            )
        for (text in bad) {
            assertFailsWith<JsonSyntaxException>("reading $text") { tokenizerOf(text).also { it.nextElement() }.endDocument() }
            assertFailsWith<JsonSyntaxException>("skipping $text") { tokenizerOf(text).also { it.skipValue() }.endDocument() }
        }
    }

    @Test
    fun refusesTextAfterTheValue() {
        val t = tokenizerOf("{} x")
        t.skipValue()
        assertFailsWith<JsonSyntaxException> { t.endDocument() }
    }

    @Test
    fun allowsSixtyFourLevelsAndRefusesMore() {
        val ok = "[".repeat(64) + "]".repeat(64)
        tokenizerOf(ok).also { it.skipValue() }.endDocument()
        tokenizerOf(ok).nextElement()
        val tooDeep = "[".repeat(65) + "]".repeat(65)
        assertFailsWith<JsonLimitException> { tokenizerOf(tooDeep).skipValue() }
        assertFailsWith<JsonLimitException> { tokenizerOf(tooDeep).nextElement() }
        val objects = "{\"a\":".repeat(65) + "1" + "}".repeat(65)
        assertFailsWith<JsonLimitException> { tokenizerOf(objects).skipValue() }
    }

    @Test
    fun capsAStringAtItsLimitWhetherReadOrSkipped() {
        val limits = JsonLimits(maxStringBytes = 10)
        assertEquals("0123456789", tokenizerOf("\"0123456789\"", limits).nextString())
        tokenizerOf("\"0123456789\"", limits).skipValue()
        assertFailsWith<JsonLimitException> { tokenizerOf("\"01234567890\"", limits).nextString() }
        assertFailsWith<JsonLimitException> { tokenizerOf("\"01234567890\"", limits).skipValue() }
        // An escape counts as the bytes written, so five of them are ten and a sixth is too many.
        tokenizerOf("\"\\n\\n\\n\\n\\n\"", limits).nextString()
        assertFailsWith<JsonLimitException> { tokenizerOf("\"\\n\\n\\n\\n\\n\\n\"", limits).nextString() }
        assertFailsWith<JsonLimitException> { tokenizerOf("\"\\u0041\\u0041\"", limits).skipValue() }
    }

    @Test
    fun doesNotBufferPastTheStringCapWhenAStringNeverEnds() {
        val limits = JsonLimits(maxStringBytes = 1000)
        val endless = Buffer().writeUtf8("\"").also { buffer -> repeat(50) { buffer.writeUtf8("x".repeat(1000)) } }
        val t = JsonTokenizer(endless, limits)
        assertFailsWith<JsonLimitException> { t.nextString() }
        assertTrue(endless.size > 40_000, "the tokenizer should stop near the cap and leave the rest unread")
    }

    @Test
    fun capsAnArrayAndAnObjectAtTheirLimit() {
        val limits = JsonLimits(maxElements = 3)
        tokenizerOf("[1,2,3]", limits).nextElement()
        assertFailsWith<JsonLimitException> { tokenizerOf("[1,2,3,4]", limits).nextElement() }
        assertFailsWith<JsonLimitException> { tokenizerOf("[1,2,3,4]", limits).skipValue() }
        tokenizerOf("""{"a":1,"b":2,"c":3}""", limits).nextElement()
        assertFailsWith<JsonLimitException> { tokenizerOf("""{"a":1,"b":2,"c":3,"d":4}""", limits).skipValue() }
        // The cap is per container, not for the document.
        tokenizerOf("[[1,2,3],[1,2,3],[1,2,3]]", limits).nextElement()
    }

    @Test
    fun capsALongNumber() {
        assertFailsWith<JsonLimitException> { tokenizerOf("1".repeat(JsonLimits.MAX_NUMBER_CHARS + 1)).nextNumberText() }
        assertEquals(JsonLimits.MAX_NUMBER_CHARS, tokenizerOf("1".repeat(JsonLimits.MAX_NUMBER_CHARS)).nextNumberText().length)
    }

    @Test
    fun readsTheSameFromASourceThatTricklesBytes() {
        val text = """{"a": ["x\n", 12.5e3, true, null, {"b": "é😀"}], "c": "tail"}"""
        for (chunk in listOf(1, 2, 3, 7)) {
            assertEquals(Json.parseToJsonElement(text), JsonTokenizer(trickle(text, chunk)).nextElement(), "chunk $chunk")
        }
    }

    @Test
    fun readsBigStringsAcrossBufferSegments() {
        val long = "ab\"\\é".repeat(40_000)
        val tree = JsonObject(mapOf("s" to JsonPrimitive(long), "n" to JsonNull))
        val text = tree.toString()
        assertEquals(tree, tokenizerOf(text).nextElement())
        tokenizerOf(text).also { it.skipValue() }.endDocument()
    }

    @Test
    fun failsOnTheSameFilesWhetherReadOrSkipped() {
        val files =
            listOf(
                "[1,2,",
                "{\"a\": [1, 2}",
                "[\"" + "x".repeat(2000) + "\"]",
                "[[[[[[[[[[1]]]]]]]]]]",
                "{\"a\": 1, \"b\": {\"c\": [1 2]}}",
            )
        val limits = JsonLimits(maxDepth = 8, maxStringBytes = 1500)
        for (text in files) {
            val read = runCatching { tokenizerOf(text, limits).also { it.nextElement() }.endDocument() }.exceptionOrNull()
            val skip = runCatching { tokenizerOf(text, limits).also { it.skipValue() }.endDocument() }.exceptionOrNull()
            assertEquals(read?.let { it::class }, skip?.let { it::class }, text.take(40))
        }
    }
}
