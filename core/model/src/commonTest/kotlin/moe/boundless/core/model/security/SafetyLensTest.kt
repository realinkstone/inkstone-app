package moe.boundless.core.model.security

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SafetyLensTest {
    private fun source(
        id: String,
        rating: SourceContentRating = SourceContentRating.Safe,
        override: SourceContentRating? = null,
    ) = InstalledSource(
        id = id,
        name = id,
        version = "1",
        repoUrl = "https://example.com/repo",
        medium = SourceMedium.Comics,
        description = null,
        website = null,
        iconUrl = null,
        rating = rating,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
        ratingOverride = override,
    )

    private fun rules(
        safety: SourceSafetySettings = SourceSafetySettings(),
        keywords: List<String> = emptyList(),
    ) = ContentRules(
        safety = safety,
        parental =
            moe.boundless.core.model.security
                .ParentalSettings(blockedKeywords = keywords),
    )

    @Test
    fun `a title is as safe as the strictest of its rating its source and its genres`() {
        val lens = SafetyLens.of(rules(keywords = listOf("ecchi")), listOf(source("mat", SourceContentRating.Mature), source("ok")))
        assertEquals(TitleSafety.Safe, lens.safetyOf("ok", null))
        assertEquals(TitleSafety.Mature, lens.safetyOf("mat", null))
        assertEquals(TitleSafety.Restricted, lens.safetyOf("ok", ContentRating.Restricted))
        assertEquals(TitleSafety.Mature, lens.safetyOf("ok", null, listOf("Ecchi")))
        assertEquals(TitleSafety.Safe, lens.safetyOf("gone", null))
    }

    @Test
    fun `the reader's override of a source counts lower or higher`() {
        val lens =
            SafetyLens.of(
                rules(),
                listOf(
                    source("raised", override = SourceContentRating.Restricted),
                    source("lowered", SourceContentRating.Mature, SourceContentRating.Safe),
                ),
            )
        assertEquals(TitleSafety.Restricted, lens.safetyOf("raised", null))
        assertEquals(TitleSafety.Safe, lens.safetyOf("lowered", null))
    }

    @Test
    fun `a surface hides by its own level`() {
        val safety = SourceSafetySettings().withLevel(SafetySurface.HistoryAndContinue, SafetyHideLevel.MatureAndRestricted)
        val lens = SafetyLens.of(rules(safety), emptyList())
        assertTrue(lens.hides(SafetySurface.HistoryAndContinue, "s", ContentRating.Mature))
        assertFalse(lens.hides(SafetySurface.UpdatesFeed, "s", ContentRating.Mature))
        assertFalse(lens.hides(SafetySurface.HistoryAndContinue, "s", null))
    }

    @Test
    fun `the library hide removes a hidden source and the ratings it is told to`() {
        val safety = SourceSafetySettings(hiddenSourceIds = setOf("hid"), hideRestrictedFromLibrary = true)
        val lens = SafetyLens.of(rules(safety), emptyList())
        assertTrue(lens.hidesFromLibrary("hid", null))
        assertTrue(lens.hidesFromLibrary("s", ContentRating.Restricted))
        assertFalse(lens.hidesFromLibrary("s", ContentRating.Mature))
    }

    @Test
    fun `canHide says whether anything can be hidden at all`() {
        assertFalse(SafetyLens.Plain.canHide(null))
        assertFalse(SafetyLens.Plain.canHide(SafetySurface.UpdatesFeed))
        val lens =
            SafetyLens.of(
                rules(SourceSafetySettings(hideMatureFromLibrary = true).withLevel(SafetySurface.UpdatesFeed, SafetyHideLevel.Restricted)),
                emptyList(),
            )
        assertTrue(lens.canHide(null))
        assertTrue(lens.canHide(SafetySurface.UpdatesFeed))
        assertFalse(lens.canHide(SafetySurface.HistoryAndContinue))
    }

    @Test
    fun `lenses that see alike are equal`() {
        val installed = listOf(source("mat", SourceContentRating.Mature))
        assertEquals(SafetyLens.of(rules(), installed), SafetyLens.of(rules(), installed + source("ok")))
        assertNotEquals(
            SafetyLens.of(rules(), installed),
            SafetyLens.of(rules(SourceSafetySettings(hideMatureFromLibrary = true)), installed),
        )
        assertNotEquals(SafetyLens.of(rules(), installed), SafetyLens.of(rules(), emptyList()))
    }

    @Test
    fun `a rating the reader raised a title to counts for that title only`() {
        val raised =
            ContentRules(
                safety = SourceSafetySettings(hideMatureFromLibrary = true),
                titleRatings = mapOf("a:1" to ContentRating.Mature),
            )
        val lens = SafetyLens.of(raised, listOf(source("a")))

        assertEquals(TitleSafety.Mature, lens.safetyOf("a", null, mangaId = "1"))
        assertEquals(TitleSafety.Safe, lens.safetyOf("a", null, mangaId = "2"))
        assertEquals(TitleSafety.Safe, lens.safetyOf("a", null))
        assertTrue(lens.hidesFromLibrary("a", null, mangaId = "1"))
        assertFalse(lens.hidesFromLibrary("a", null, mangaId = "2"))
    }

    @Test
    fun `an override can only raise a title above what it declares`() {
        val lens = SafetyLens.of(ContentRules(titleRatings = mapOf("a:1" to ContentRating.Mature)), listOf(source("a")))

        assertEquals(TitleSafety.Restricted, lens.safetyOf("a", ContentRating.Restricted, mangaId = "1"))
    }

    @Test
    fun `lenses with different title ratings are not equal`() {
        val installed = listOf(source("a"))

        val plain = SafetyLens.of(ContentRules(), installed)
        val raised = SafetyLens.of(ContentRules(titleRatings = mapOf("a:1" to ContentRating.Mature)), installed)

        assertNotEquals(plain, raised)
        assertEquals(raised, SafetyLens.of(ContentRules(titleRatings = mapOf("a:1" to ContentRating.Mature)), installed))
    }
}
