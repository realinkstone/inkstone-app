package moe.boundless.data.sources.runtime

import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The chapter list, the pages of a chapter and the release dates, as a source returns them. */
class JsonSourceMapperChapterTest {
    private fun chapter(json: String): SourceChapter? = JsonSourceMapper.chapter(jsonObject(json))

    private fun read(json: String): SourceChapter = checkNotNull(chapter(json)) { "unreadable: $json" }

    private fun content(json: String): ChapterContent? = JsonSourceMapper.chapterContent(jsonObject(json))

    private fun dates(json: String): ChapterDates? = JsonSourceMapper.chapterDates(jsonObject(json))

    @Test
    fun `a chapter reads a volume the source returns`() {
        assertEquals("2", read("""{"id":"c1","name":"Chapter 1","number":1,"volume":"2"}""").volume)
    }

    @Test
    fun `a chapter leaves the volume empty when the source declares none`() {
        assertNull(read("""{"id":"c1","name":"Chapter 1","number":1}""").volume)
    }

    @Test
    fun `a chapter reads its language as a lowercase code`() {
        assertEquals("pt-br", read("""{"id":"c1","name":"Chapter 1","number":1,"language":" PT-BR "}""").language)
    }

    @Test
    fun `a chapter with no language or a blank one has none`() {
        assertNull(read("""{"id":"c1","name":"Chapter 1","number":1}""").language)
        assertNull(read("""{"id":"c1","name":"Chapter 1","number":1,"language":" "}""").language)
        assertNull(read("""{"id":"c1","name":"Chapter 1","number":1,"language":3}""").language)
    }

    @Test
    fun `a volume reads its cover from the thumbnail`() {
        val volume = read("""{"id":"v7","chapterId":"v7","name":"Volume 7","number":7,"thumbnail":"https://s.example/v7.jpg"}""")

        assertEquals("https://s.example/v7.jpg", volume.thumbnail)
        assertEquals("Volume 7", volume.name)
    }

    @Test
    fun `a chapter reads every field a source can return`() {
        val chapter = read("""{"id":"c1","name":"Prologue","number":10.5,"time":1700000000000,"group":"Team","volume":"3"}""")

        assertEquals(SourceChapter("c1", "Prologue", 10.5, 1_700_000_000_000L, "Team", "3"), chapter)
    }

    @Test
    fun `a chapter with only an id gets the defaults`() {
        assertEquals(SourceChapter("c1", "Chapter", 0.0, null, null, null), read("""{"id":"c1"}"""))
    }

    @Test
    fun `a chapter time with a fraction is cut off`() {
        assertEquals(1_700_000_000_000L, read("""{"id":"c1","time":1700000000000.9}""").timeEpochMillis)
    }

    @Test
    fun `a chapter without an id is unreadable and never becomes the id null`() {
        assertNull(chapter("""{"name":"No id"}"""))
        assertNull(chapter("""{"id":null,"name":"Null id"}"""))
        assertNull(chapter("""{"id":{"a":1}}"""))
    }

    @Test
    fun `a number chapter id is read as text`() {
        assertEquals("7", read("""{"id":7}""").id)
    }

    @Test
    fun `a chapter field of the wrong type makes the chapter unreadable`() {
        assertNull(chapter("""{"id":"c","name":5}"""))
        assertNull(chapter("""{"id":"c","number":"1"}"""))
        assertNull(chapter("""{"id":"c","time":"yesterday"}"""))
        assertNull(chapter("""{"id":"c","group":1}"""))
        assertNull(chapter("""{"id":"c","volume":2}"""))
    }

    @Test
    fun `pages are read as text and a novel body is kept`() {
        val pages = checkNotNull(content("""{"pages":["https://cdn.example/1.jpg",2],"text":"Once upon a time"}"""))

        assertEquals(listOf("https://cdn.example/1.jpg", "2"), pages.pages)
        assertEquals("Once upon a time", pages.text)
    }

    @Test
    fun `a result with no pages has an empty list`() {
        assertEquals(emptyList(), content("""{"text":"body"}""")?.pages)
    }

    @Test
    fun `pages of the wrong type make the result unreadable`() {
        assertNull(content("""{"pages":"https://cdn.example/1.jpg"}"""))
        assertNull(content("""{"pages":[],"text":5}"""))
    }

    @Test
    fun `dates keep the numbers and drop the rest`() {
        val result = checkNotNull(dates("""{"dates":{"c1":1700000000000,"c2":"soon","c3":null,"c4":1.5e12},"remaining":3}"""))

        assertEquals(mapOf("c1" to 1_700_000_000_000L, "c4" to 1_500_000_000_000L), result.times)
        assertFalse(result.done)
    }

    @Test
    fun `dates are done when nothing remains or the source says nothing`() {
        assertTrue(checkNotNull(dates("""{"dates":{},"remaining":0}""")).done)
        assertTrue(checkNotNull(dates("""{"dates":{}}""")).done)
        assertTrue(checkNotNull(dates("""{"dates":{},"remaining":-1}""")).done)
    }

    @Test
    fun `dates without a dates object are empty`() {
        assertEquals(emptyMap(), checkNotNull(dates("""{"remaining":2}""")).times)
        assertEquals(emptyMap(), checkNotNull(dates("""{"dates":[1,2],"remaining":2}""")).times)
    }

    @Test
    fun `a remaining of the wrong type makes the dates unreadable`() {
        assertNull(dates("""{"dates":{},"remaining":"2"}"""))
    }
}
