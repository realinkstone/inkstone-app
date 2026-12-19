package moe.boundless.data.backup.importers.mihon

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Dart `cleanTitle` tests, and the small text rules around them. */
class ForeignTextTest {
    @Test
    fun keepsAShortDoubledWordWhichIsARealName() {
        assertEquals("NoNo", ForeignText.cleanTitle("NoNo"))
        assertEquals("Haha", ForeignText.cleanTitle("Haha"))
        assertEquals("MamaMama", ForeignText.cleanTitle("MamaMama"))
    }

    @Test
    fun foldsADoubledNameOfSixCharactersOrASpace() {
        assertEquals("Solo Leveling", ForeignText.cleanTitle("Solo LevelingSolo Leveling"))
        assertEquals("Naruto", ForeignText.cleanTitle("NarutoNaruto"))
        assertEquals("A B", ForeignText.cleanTitle("A BA B"))
    }

    @Test
    fun trimsAndLeavesOtherTitlesAlone() {
        assertEquals("Solo Leveling", ForeignText.cleanTitle("  Solo Leveling  "))
        assertEquals("Solo Leveling Solo Leveling", ForeignText.cleanTitle("Solo Leveling Solo Leveling"))
        assertEquals("", ForeignText.cleanTitle("   "))
    }

    @Test
    fun aCoverIsKeptOnlyAsAnAbsoluteHttpUrl() {
        assertNull(ForeignText.coverUrlOrNull(null))
        assertNull(ForeignText.coverUrlOrNull("/covers/c.png"))
        assertNull(ForeignText.coverUrlOrNull("ftp://host/c.png"))
        assertNull(ForeignText.coverUrlOrNull("//host/c.png"))
        assertEquals("https://host/c.png", ForeignText.coverUrlOrNull("  https://host/c.png "))
        assertEquals("http://host/c.png", ForeignText.coverUrlOrNull("http://host/c.png"))
    }

    @Test
    fun aChapterNumberIsRoundedToThousandths() {
        assertEquals(12.1, ForeignText.cleanChapterNumber(12.1f.toDouble()))
        assertEquals(0.0, ForeignText.cleanChapterNumber(0.0004))
        assertEquals(0.001, ForeignText.cleanChapterNumber(0.0006))
        assertEquals(-1.0, ForeignText.cleanChapterNumber(-1.0))
    }

    @Test
    fun anIdTheCloudCanStoreIsKeptAsItIs() {
        assertEquals("/series/roleplayer", ForeignText.keyPart("/series/roleplayer"))
        assertEquals("a".repeat(900), ForeignText.keyPart("a".repeat(900)))
        assertEquals("中".repeat(300), ForeignText.keyPart("中".repeat(300)))
        assertEquals("😀😀", ForeignText.keyPart("😀😀"))
        assertTrue(ForeignText.isStorable("héllo"))
    }

    @Test
    fun anIdTheCloudCannotStoreIsNotStorable() {
        assertFalse(ForeignText.isStorable(""))
        assertFalse(ForeignText.isStorable("a\u0000b"))
        assertFalse(ForeignText.isStorable("a".repeat(901)))
        assertFalse(ForeignText.isStorable("中".repeat(301)))
        assertFalse(ForeignText.isStorable("ab\uD800c"))
        assertFalse(ForeignText.isStorable("ab\uDC00c"))
        assertFalse(ForeignText.isStorable("ab\uD83D"))
    }

    // Computed with the Dart `cloudKeyStandIn`, which the Flutter app files such ids under.
    @Test
    fun theStandInIsTheDartOneForTheSameText() {
        assertEquals("h-e5d29919042666b2", ForeignText.standIn("a\u0000b"))
        assertEquals("h-cbf29ce484222325", ForeignText.standIn(""))
        assertEquals("h-88307c9cb45dd657", ForeignText.standIn("x".repeat(901)))
        assertEquals("h-d69defdaa340c5ad", ForeignText.standIn("😀😀"))
        assertEquals("h-c594e4baa17c81e6", ForeignText.standIn("/series/ab\uD800c"))
        assertEquals("h-0b25d480829d74bf", ForeignText.standIn("héllo"))
    }

    @Test
    fun aKeyPartThatCannotBeStoredBecomesItsStandIn() {
        assertEquals("h-e5d29919042666b2", ForeignText.keyPart("a\u0000b"))
        assertEquals("h-cbf29ce484222325", ForeignText.keyPart(""))
        assertEquals("h-88307c9cb45dd657", ForeignText.keyPart("x".repeat(901)))
    }

    @Test
    fun theMihonSourceIdIsTheSignedSixtyFourBitNumber() {
        assertEquals("mihon-6247824327199706550", MihonSchema.extensionId(6247824327199706550L))
        assertEquals("mihon--5", MihonSchema.extensionId(-5L))
    }
}
