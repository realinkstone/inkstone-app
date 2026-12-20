package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals

/** The language filter of the chapter list. */
class ChapterLanguagesTest {
    private fun ch(
        id: String,
        number: Double,
        language: String?,
    ): SourceChapter =
        SourceChapter(
            id = id,
            name = "Chapter $number",
            number = number,
            timeEpochMillis = null,
            scanlator = null,
            volume = null,
            language = language,
        )

    private val mixed =
        listOf(
            ch("e1", 1.0, "en"),
            ch("f1", 1.0, "fr"),
            ch("e2", 2.0, "en"),
            ch("b1", 1.0, "pt-br"),
            ch("x1", 3.0, null),
        )

    @Test
    fun `the languages are listed most chapters first and a chapter with none adds nothing`() {
        assertEquals(listOf("en", "fr", "pt-br"), chapterLanguages(mixed))
    }

    @Test
    fun `a chosen language keeps only its chapters`() {
        val kept = filterChapterIndices(mixed, mixed.indices.toList(), isRead = { false }, language = "en")

        assertEquals(listOf("e1", "e2"), kept.map { mixed[it].id })
    }

    @Test
    fun `no language keeps every chapter`() {
        assertEquals(mixed.indices.toList(), filterChapterIndices(mixed, mixed.indices.toList(), isRead = { false }))
    }

    @Test
    fun `the rows carry each chapter's language and picture`() {
        val volume = ch("v1", 1.0, null).copy(name = "Volume 1", thumbnail = "https://s.example/v1.jpg")
        val built =
            buildChapters(
                ChapterListInput(
                    chapters = listOf(volume) + mixed,
                    isNovel = false,
                    readIds = emptySet(),
                    inProgress = emptyMap(),
                    anchor = null,
                    hideRead = false,
                    mergeDuplicates = false,
                    newestFirst = false,
                    query = "",
                    scanlator = null,
                    language = "fr",
                ),
            )

        assertEquals(listOf("f1"), built.rows.map { it.id })
        assertEquals("fr", built.rows.single().language)
        assertEquals(listOf("en", "fr", "pt-br"), built.languages)
        val all = buildChapters(ChapterListInput(listOf(volume), false, emptySet(), emptyMap(), null, false, false, false, "", null))
        assertEquals("https://s.example/v1.jpg", all.rows.single().thumbnail)
    }
}
