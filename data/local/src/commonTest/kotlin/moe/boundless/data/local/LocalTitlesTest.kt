package moe.boundless.data.local

import kotlin.test.Test
import kotlin.test.assertEquals

class LocalTitlesTest {
    @Test
    fun `one file is named for itself`() {
        assertEquals("My Story part 1", LocalTitles.suggest(listOf("My_Story-part-1.txt")))
    }

    @Test
    fun `the volumes of a series share the series name`() {
        assertEquals(
            "Dungeon Painter",
            LocalTitles.suggest(listOf("Dungeon Painter Vol 2.cbz", "Dungeon Painter Vol 1.cbz", "Dungeon Painter Vol 10.cbz")),
        )
        assertEquals("Dungeon Painter", LocalTitles.suggest(listOf("Dungeon Painter - Chapter 01.cbz", "Dungeon Painter - Chapter 02.cbz")))
        assertEquals("Dungeon Painter", LocalTitles.suggest(listOf("Dungeon Painter v01.cbz", "Dungeon Painter v02.cbz")))
        assertEquals("Dungeon Painter", LocalTitles.suggest(listOf("Dungeon_Painter_001.cbz", "Dungeon_Painter_002.cbz")))
    }

    @Test
    fun `files that share nothing take the first file's name`() {
        assertEquals("Alpha", LocalTitles.suggest(listOf("Alpha.cbz", "Beta.cbz")))
    }

    @Test
    fun `a shared stub too short to mean anything is not used`() {
        assertEquals("Ab 1", LocalTitles.suggest(listOf("Ab 1.cbz", "Ac 2.cbz")))
    }

    @Test
    fun `no names gives no title`() {
        assertEquals("", LocalTitles.suggest(emptyList()))
    }
}
