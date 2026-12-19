package moe.boundless.data.backup.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals

class JsonWriterTest {
    private fun written(block: JsonWriter.() -> Unit): String {
        val buffer = Buffer()
        JsonWriter(buffer).block()
        return buffer.readUtf8()
    }

    @Test
    fun writesCompactJsonWithCommasInTheRightPlaces() {
        val text =
            written {
                beginObject()
                name("a")
                value(1)
                name("b")
                beginArray()
                value("x")
                value(true)
                nullValue()
                beginObject()
                endObject()
                endArray()
                name("c")
                value(2.5)
                endObject()
            }
        assertEquals("""{"a":1,"b":["x",true,null,{}],"c":2.5}""", text)
    }

    @Test
    fun writesIntegersWithoutAFraction() {
        assertEquals(
            "[120000,-5,9223372036854775807,-9223372036854775808]",
            written {
                beginArray()
                value(120000L)
                value(-5)
                value(Long.MAX_VALUE)
                value(Long.MIN_VALUE)
                endArray()
            },
        )
    }

    @Test
    fun writesADoubleThatIsNotFiniteAsNull() {
        assertEquals(
            "[0.1,1.0,null,null,null]",
            written {
                beginArray()
                value(0.1)
                value(1.0)
                value(Double.NaN)
                value(Double.POSITIVE_INFINITY)
                value(Double.NEGATIVE_INFINITY)
                endArray()
            },
        )
    }

    @Test
    fun escapesWhatJsonRequiresAndNothingElse() {
        val text = written { value("q\" b\\ n\n r\r t\t \b \u000C \u0001 \u001f é 龍 $LS \u007f / 😀") }
        assertEquals("\"q\\\" b\\\\ n\\n r\\r t\\t \\b \\f \\u0001 \\u001f é 龍 $LS \u007f / 😀\"", text)
    }

    @Test
    fun escapesALoneSurrogateSoTheTextStaysValid() {
        val source = "a\uD800b\uDE00c\uD83D"
        val text = written { value(source) }
        assertEquals("\"a\\ud800b\\ude00c\\ud83d\"", text)
        assertEquals(source, tokenizerOf(text).nextString())
    }

    @Test
    fun keepsAValidPairRaw() {
        assertEquals("\"😀\"", written { value("😀") })
    }

    @Test
    fun writesATreeBackToTheSameTree() {
        val tree = Json.parseToJsonElement("""{"a":[1,2.50,"x",null,true,{"b":{}}],"c":"é\n","d":1e5}""")
        val text = written { element(tree) }
        assertEquals(tree, Json.parseToJsonElement(text))
        assertEquals("""{"a":[1,2.50,"x",null,true,{"b":{}}],"c":"é\n","d":1e5}""", text)
    }

    @Test
    fun writesEmptyContainers() {
        assertEquals("[]", written { element(JsonArray(emptyList())) })
        assertEquals("{}", written { element(JsonObject(emptyMap())) })
    }

    @Test
    fun writesNamesWithEscapes() {
        val text =
            written {
                beginObject()
                name("a\"b")
                nullValue()
                endObject()
            }
        assertEquals("""{"a\"b":null}""", text)
    }
}
