package moe.boundless.core.model

import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.TitleSafety
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContentGatingTest {
    private fun source(
        rating: SourceContentRating = SourceContentRating.Safe,
        override: SourceContentRating? = null,
    ) = InstalledSource(
        id = "s",
        name = "S",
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

    // Inkstone opens restricted content by default, so the lock is only built on purpose here.
    private val signedOutLocked = ContentRules(ContentSettings(unrestrictedUnlocked = false))
    private val signedInUnlocked = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true)

    @Test
    fun `a title with no rating is always shown`() {
        assertEquals(ContentAction.Show, signedOutLocked.actionFor(null))
        assertEquals(ContentAction.Show, signedInUnlocked.actionFor(null))
    }

    @Test
    fun `the defaults show unknown blur mature and hide restricted`() {
        val settings = ContentSettings()

        assertEquals(ContentAction.Show, settings.configuredAction(ContentRating.Unknown))
        assertEquals(ContentAction.Blur, settings.configuredAction(ContentRating.Mature))
        assertEquals(ContentAction.Hide, settings.configuredAction(ContentRating.Restricted))
    }

    @Test
    fun `restricted stays hidden until restricted content is unlocked whatever is saved`() {
        val showAll = ContentSettings(restrictedAction = ContentAction.Show, unrestrictedUnlocked = false)

        assertEquals(ContentAction.Hide, ContentRules(showAll, signedIn = true).actionForRating(ContentRating.Restricted))
    }

    @Test
    fun `restricted follows the saved action once unlocked`() {
        val settings = ContentSettings(restrictedAction = ContentAction.Blur, unrestrictedUnlocked = true)

        assertEquals(ContentAction.Blur, ContentRules(settings, signedIn = false).actionForRating(ContentRating.Restricted))
    }

    @Test
    fun `restricted content is open by default`() {
        assertTrue(ContentSettings().unrestrictedUnlocked)
        assertEquals(ContentAction.Hide, ContentRules().actionForRating(ContentRating.Restricted))
        assertFalse(ContentRules().isSourceLocked(source(rating = SourceContentRating.Restricted)))
    }

    @Test
    fun `mature follows the saved action signed in or not`() {
        val showAll = ContentSettings(matureAction = ContentAction.Show)

        assertEquals(ContentAction.Show, ContentRules(showAll, signedIn = false).actionForRating(ContentRating.Mature))
        assertEquals(ContentAction.Show, ContentRules(showAll, signedIn = true).actionForRating(ContentRating.Mature))
        assertEquals(ContentAction.Blur, ContentRules(signedIn = false).actionForRating(ContentRating.Mature))
    }

    @Test
    fun `signing in blurs mature by default`() {
        assertEquals(ContentAction.Blur, ContentRules(signedIn = true).actionForRating(ContentRating.Mature))
    }

    @Test
    fun `a declared unknown rating uses its own action`() {
        val rules = ContentRules(ContentSettings(unknownAction = ContentAction.Blur))

        assertEquals(ContentAction.Blur, rules.actionFor(ContentRating.Unknown))
    }

    @Test
    fun `adult sources are offered only when chosen and unlocked`() {
        assertFalse(ContentSettings(showAdultSources = true, unrestrictedUnlocked = false).effectiveShowAdultSources)
        assertFalse(ContentSettings(showAdultSources = false, unrestrictedUnlocked = true).effectiveShowAdultSources)
        assertTrue(ContentSettings(showAdultSources = true, unrestrictedUnlocked = true).effectiveShowAdultSources)
    }

    @Test
    fun `an action can be changed for one rating only`() {
        val changed = ContentSettings().withAction(ContentRating.Mature, ContentAction.Hide)

        assertEquals(ContentAction.Hide, changed.matureAction)
        assertEquals(ContentAction.Show, changed.unknownAction)
        assertEquals(ContentAction.Hide, changed.restrictedAction)
    }

    @Test
    fun `a rating only ever goes up`() {
        assertEquals(ContentRating.Mature, raisedContentRating(null, ContentRating.Mature))
        assertEquals(ContentRating.Restricted, raisedContentRating(ContentRating.Mature, ContentRating.Restricted))
        assertEquals(ContentRating.Restricted, raisedContentRating(ContentRating.Restricted, ContentRating.Mature))
        assertEquals(ContentRating.Mature, raisedContentRating(ContentRating.Mature, null))
        assertNull(raisedContentRating(null, null))
    }

    @Test
    fun `an override that raises the source is a floor`() {
        assertEquals(ContentRating.Mature, source(override = SourceContentRating.Mature).ratingFloor())
        assertEquals(ContentRating.Restricted, source(override = SourceContentRating.Restricted).ratingFloor())
    }

    @Test
    fun `an override below the declared rating is only a badge`() {
        assertNull(source(rating = SourceContentRating.Mature, override = SourceContentRating.Safe).ratingFloor())
        assertNull(source(rating = SourceContentRating.Restricted, override = SourceContentRating.Mature).ratingFloor())
    }

    @Test
    fun `no override and a safe override are no floor`() {
        assertNull(source().ratingFloor())
        assertNull(source(override = SourceContentRating.Safe).ratingFloor())
    }

    @Test
    fun `a source override gates its unrated titles`() {
        val mature = source(override = SourceContentRating.Mature)

        val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

        assertEquals(ContentAction.Hide, hideMature.actionFor(mature, declared = null))
        assertEquals(ContentAction.Blur, signedOutLocked.actionFor(mature, declared = null))
        assertEquals(ContentAction.Blur, signedInUnlocked.actionFor(mature, declared = null))
    }

    @Test
    fun `a lowered source override changes nothing about gating`() {
        val lowered = source(rating = SourceContentRating.Mature, override = SourceContentRating.Safe)

        assertEquals(ContentAction.Show, signedInUnlocked.actionFor(lowered, declared = null))
    }

    @Test
    fun `a restricted source is closed while locked`() {
        assertTrue(signedOutLocked.isSourceLocked(source(rating = SourceContentRating.Restricted)))
        assertTrue(signedOutLocked.isSourceLocked(source(override = SourceContentRating.Restricted)))
        assertFalse(signedInUnlocked.isSourceLocked(source(rating = SourceContentRating.Restricted)))
    }

    @Test
    fun `a mature or safe source is never closed by the restricted lock`() {
        assertFalse(signedOutLocked.isSourceLocked(source(rating = SourceContentRating.Mature)))
        assertFalse(signedOutLocked.isSourceLocked(source()))
    }

    @Test
    fun `lowering the override does not open a restricted source`() {
        val lowered = source(rating = SourceContentRating.Restricted, override = SourceContentRating.Mature)

        assertTrue(signedOutLocked.isSourceLocked(lowered))
    }

    private val strict = ContentRules(parental = ParentalSettings(blockedKeywords = listOf("hentai", "romance")))

    @Test
    fun `a parental keyword hides a title outright below every floor and setting`() {
        assertEquals(ContentAction.Hide, strict.actionFor(null, genres = listOf("Action", "Hentai")))
        assertEquals(ContentAction.Hide, strict.actionFor(ContentRating.Unknown, genres = listOf("Romance/Comedy")))
        assertEquals(ContentAction.Show, strict.actionFor(null, genres = listOf("Action")))
    }

    @Test
    fun `a parental keyword hides a title of an installed source too`() {
        assertEquals(ContentAction.Hide, strict.actionFor(source(), null, genres = listOf("hentai")))
        assertEquals(ContentAction.Show, strict.actionFor(source(), null, genres = listOf("drama")))
    }

    @Test
    fun `no genres means no parental match`() {
        assertEquals(ContentAction.Show, strict.actionFor(null))
    }

    @Test
    fun `a chapter opens only inside the reading window and when the title is shown`() {
        assertTrue(ContentRules().canRead(source(), null))
        assertFalse(ContentRules(readingHoursOpen = false).canRead(source(), null))
        assertFalse(strict.canRead(source(), null, genres = listOf("hentai")))
        assertTrue(strict.canRead(source(), null, genres = listOf("drama")))
    }

    @Test
    fun `a blurred title can still be read`() {
        assertTrue(signedInUnlocked.canRead(source(), ContentRating.Mature))
    }

    @Test
    fun `a rating the reader raised one title to is judged for that title and no other`() {
        val rules = ContentRules(signedIn = true, titleRatings = mapOf("s:1" to ContentRating.Mature))
        val series = SeriesRef("s", "1")
        val other = SeriesRef("s", "2")

        assertEquals(ContentRating.Mature, rules.titleFloor(series))
        assertNull(rules.titleFloor(other))
        assertEquals(ContentAction.Blur, rules.actionFor(series, source(), declared = null))
        assertEquals(ContentAction.Show, rules.actionFor(other, source(), declared = null))
    }

    @Test
    fun `the title floor and the source floor both raise and the higher wins`() {
        val rules = ContentRules(signedIn = true, titleRatings = mapOf("s:1" to ContentRating.Mature))
        val series = SeriesRef("s", "1")

        assertEquals(
            ContentAction.Hide,
            rules.actionFor(series, source(override = SourceContentRating.Restricted), declared = null),
        )
        assertEquals(ContentAction.Blur, rules.actionFor(series, null, declared = ContentRating.Unknown))
    }

    @Test
    fun `an override never lifts a rating the title declared`() {
        val rules = ContentRules(signedIn = true, titleRatings = mapOf("s:1" to ContentRating.Mature))

        assertEquals(ContentAction.Hide, rules.actionFor(SeriesRef("s", "1"), null, declared = ContentRating.Restricted))
    }

    @Test
    fun `safety of a title includes the rating the reader raised it to`() {
        val rules = ContentRules(titleRatings = mapOf("s:1" to ContentRating.Restricted))

        assertEquals(TitleSafety.Restricted, rules.safetyOf(SeriesRef("s", "1"), null, null))
        assertEquals(TitleSafety.Safe, rules.safetyOf(SeriesRef("s", "2"), null, null))
    }
}
