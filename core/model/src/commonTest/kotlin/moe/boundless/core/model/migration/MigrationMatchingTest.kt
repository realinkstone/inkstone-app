package moe.boundless.core.model.migration

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrationMatchingTest {
    @Test
    fun `spelling and punctuation do not change the title`() {
        assertEquals("solo leveling", MigrationMatching.normalizeTitle("  Solo-Leveling! "))
        assertEquals(1.0, MigrationMatching.titleSimilarity("Solo Leveling", "SOLO-LEVELING"))
    }

    @Test
    fun `a near spelling scores high and a different work low`() {
        assertTrue(MigrationMatching.titleSimilarity("Dungeon Defense", "Dungeon Defence") > MigrationMatching.FOUND_THRESHOLD)
        assertTrue(MigrationMatching.titleSimilarity("Dungeon Defense", "Tower of God") < MigrationMatching.REVIEW_THRESHOLD)
        assertEquals(0.0, MigrationMatching.titleSimilarity("", "Anything"))
    }

    @Test
    fun `a score lands in found review or not found`() {
        assertEquals(MigrationStatus.Found, MigrationMatching.statusOf(0.82))
        assertEquals(MigrationStatus.Review, MigrationMatching.statusOf(0.6))
        assertEquals(MigrationStatus.NotFound, MigrationMatching.statusOf(0.39))
        assertEquals(93, MigrationMatching.percent(0.934))
    }

    @Test
    fun `deep search tries the head and then fewer words`() {
        assertEquals(
            listOf("The Great Mage: Return of the Hero", "The Great Mage", "The Great"),
            MigrationMatching.deepSearchQueries("The Great Mage: Return of the Hero"),
        )
        assertEquals(listOf("A Title Of Words", "A Title Of", "A Title"), MigrationMatching.deepSearchQueries("A  Title Of Words"))
        assertEquals(listOf("One Two"), MigrationMatching.deepSearchQueries("One Two"))
        assertEquals(2, MigrationMatching.deepSearchQueries("A Title Of Words", limit = 2).size)
        assertTrue(MigrationMatching.deepSearchQueries("   ").isEmpty())
    }

    @Test
    fun `a source goes by the same name in every app`() {
        assertTrue(MigrationMatching.sourceMatchesLabel(id = "asurascans", name = "Asura Scans", label = "AsuraScans"))
        assertTrue(MigrationMatching.sourceMatchesLabel(id = "x", name = "Asura Scans", label = "asura-scans"))
        assertFalse(MigrationMatching.sourceMatchesLabel(id = "x", name = "Other", label = "!!!"))
    }

    @Test
    fun `a chapter number maps in thousandths and zero never maps`() {
        assertEquals(12_500, MigrationMatching.chapterNumberKey(12.5))
        assertEquals(1_000, MigrationMatching.chapterNumberKey(1.0))
        assertNull(MigrationMatching.chapterNumberKey(0.0))
        assertNull(MigrationMatching.chapterNumberKey(null))
        assertNull(MigrationMatching.chapterNumberKey(Double.NaN))
    }
}
