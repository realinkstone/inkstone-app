package moe.boundless.core.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterStars
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The stored document of the starred chapters, ported from the persistence cases of the Flutter store test. */
class ChapterStarsJsonTest {
    private val m = SeriesRef("ext", "m")

    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `the persisted blob keeps the legacy shape for title lists`() {
        val stars = ChapterStars().setStarred(m, listOf("a", "b"), true, now = 5)

        val json = ChapterStarsJson.encode(stars)

        assertEquals(JsonArray(listOf(JsonPrimitive("a"), JsonPrimitive("b"))), json["ext|m"])
        assertEquals(setOf("ext|m", "_stamps"), json.keys)
        assertTrue(ChapterStarsJson.decode(json).isStarred(m, "a"))
    }

    @Test
    fun `stamps and removals round trip through the blob`() {
        val stars =
            ChapterStars()
                .setStarred(
                    m,
                    listOf("a"),
                    true,
                    now = 1,
                ).setStarred(m, listOf("b"), true, now = 2)
                .setStarred(m, listOf("b"), false, now = 3)

        val blob = ChapterStarsJson.encode(stars)
        val back = ChapterStarsJson.decode(blob)

        assertEquals(blob, ChapterStarsJson.encode(back))
        assertTrue(back.isStarred(m, "a"))
        assertFalse(back.isStarred(m, "b"))
        assertEquals(3L, back.removed.getValue("ext|m").getValue("b"))
    }

    @Test
    fun `malformed stamps are ignored`() {
        val stars = ChapterStarsJson.decode(parse("""{"ext|m":["a"],"_stamps":{"ext|m":"nope","7":{}},"_removed":"nope"}"""))

        assertTrue(stars.isStarred(m, "a"))
        assertEquals(emptyMap(), stars.stamps)
        assertEquals(emptyMap(), stars.removed)
    }

    @Test
    fun `an id that is a number reads as its text and a title that is not a list is skipped`() {
        val stars = ChapterStarsJson.decode(parse("""{"ext|m":[12,"b"],"ext|x":"nope","ext|y":[]}"""))

        assertEquals(setOf("12", "b"), stars.starredIn(m))
        assertEquals(setOf("ext|m"), stars.starred.keys)
    }

    @Test
    fun `a time given as text is ignored and a decimal time is cut`() {
        val stars = ChapterStarsJson.decode(parse("""{"ext|m":["a"],"_stamps":{"ext|m":{"a":"x","b":12.9}}}"""))

        assertEquals(mapOf("ext|m" to mapOf("b" to 12L)), stars.stamps)
    }

    @Test
    fun `text that is not a document reads as empty`() {
        assertEquals(ChapterStars(), ChapterStarsJson.decode("[1]"))
        assertEquals(ChapterStars(), ChapterStarsJson.decode("nope"))
        assertEquals(ChapterStars(), ChapterStarsJson.decode(null as String?))
    }
}
