package moe.boundless.data.sources.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A page of a chapter as an object with a recipe of its own, next to pages that are plain addresses. */
class JsonSourceMapperRecipeTest {
    @Test
    fun `a page object carries its own recipe and a plain page carries none`() {
        val content =
            JsonSourceMapper.chapterContent(
                jsonObject(
                    """{"pages":["https://a/0.jpg",{"uri":"https://a/1.jpg","descramble":{"tiles":{"cols":2,"rows":1,"order":[1,0]}}}]}""",
                ),
            )
        assertNotNull(content)
        assertEquals(listOf("https://a/0.jpg", "https://a/1.jpg"), content.pages)
        assertEquals(setOf("https://a/1.jpg"), content.pageRecipes.keys)
        assertTrue(content.pageRecipes.getValue("https://a/1.jpg").contains("order"))
    }

    @Test
    fun `a recipe the app will not run makes the chapter unreadable and not a jigsaw`() {
        assertNull(
            JsonSourceMapper.chapterContent(
                jsonObject("""{"pages":[{"uri":"https://a/1.jpg","descramble":{"tiles":{"cols":2,"rows":1,"order":[0,0]}}}]}"""),
            ),
        )
        assertNull(JsonSourceMapper.chapterContent(jsonObject("""{"pages":[{"descramble":{"xor":{"key":"AQ=="}}}]}""")))
    }

    @Test
    fun `a chapter of plain addresses is unchanged`() {
        val content = JsonSourceMapper.chapterContent(jsonObject("""{"pages":["https://a/0.jpg","https://a/1.jpg"]}"""))
        assertNotNull(content)
        assertEquals(2, content.pages.size)
        assertTrue(content.pageRecipes.isEmpty())
    }

    @Test
    fun `a page's own headers are kept by its address and the others have none`() {
        val content =
            JsonSourceMapper.chapterContent(
                jsonObject(
                    """{"pages":["https://a/0.jpg",{"uri":"https://a/1.jpg","headers":{"Referer":"https://site/"}},{"uri":"https://a/2.jpg","headers":{}}]}""",
                ),
            )!!

        assertEquals(setOf("https://a/1.jpg"), content.pageHeaders.keys)
        assertEquals(mapOf("Referer" to "https://site/"), content.pageHeaders.getValue("https://a/1.jpg"))
    }
}
