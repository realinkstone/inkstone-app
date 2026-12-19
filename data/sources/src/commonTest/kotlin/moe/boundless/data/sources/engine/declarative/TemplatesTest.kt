package moe.boundless.data.sources.engine.declarative

import kotlin.test.Test
import kotlin.test.assertEquals

class TemplatesTest {
    @Test
    fun `text that looks like a placeholder is not expanded`() {
        val out = Templates.fill("/s?q={query}&p={page}", mapOf("query" to "{page}", "page" to "2"))
        assertEquals("/s?q={page}&p=2", out)
    }

    @Test
    fun `the url form encodes and an unknown name stays`() {
        assertEquals("/a b?q=x%20y&z={none}", Templates.fill("/a b?q={q:url}&z={none}", mapOf("q" to "x y")))
    }
}
