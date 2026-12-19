package moe.boundless.kmp.settings

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.feature.settings.ContentSection
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SourcesSection
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsRowsTest {
    private val fresh = ContentSection()

    private val unlocked =
        ContentSection(
            unknownAction = ContentAction.Show,
            matureAction = ContentAction.Show,
            restrictedAction = ContentAction.Blur,
            matureLocked = false,
            restrictedLocked = false,
            showAdultSources = true,
            canShowAdultSources = true,
        )

    private fun List<RatingRow>.of(rating: ContentRating): RatingRow = first { it.rating == rating }

    @Test
    fun `the card lists Unknown then Mature then Restricted`() {
        assertEquals(
            listOf(ContentRating.Unknown, ContentRating.Mature, ContentRating.Restricted),
            ratingRows(fresh).map { it.rating },
        )
    }

    @Test
    fun `a fresh install shows the saved choices of the defaults`() {
        val rows = ratingRows(fresh)

        assertEquals(ContentAction.Show, rows.of(ContentRating.Unknown).selected)
        assertEquals(ContentAction.Blur, rows.of(ContentRating.Mature).selected)
        assertEquals(ContentAction.Hide, rows.of(ContentRating.Restricted).selected)
    }

    @Test
    fun `unknown is never locked`() {
        val row = ratingRows(fresh).of(ContentRating.Unknown)

        assertNull(row.lock)
        assertTrue(row.enabled)
    }

    @Test
    fun `a mature floor disables the picker and asks for a sign in`() {
        val row = ratingRows(fresh).of(ContentRating.Mature)

        assertEquals(RatingLock.SignIn, row.lock)
        assertFalse(row.enabled)
    }

    @Test
    fun `a restricted floor disables the picker and says it is locked`() {
        val row = ratingRows(fresh).of(ContentRating.Restricted)

        assertEquals(RatingLock.Locked, row.lock)
        assertFalse(row.enabled)
    }

    @Test
    fun `signing in frees only the mature picker`() {
        val rows = ratingRows(fresh.copy(matureLocked = false))

        assertTrue(rows.of(ContentRating.Mature).enabled)
        assertFalse(rows.of(ContentRating.Restricted).enabled)
    }

    @Test
    fun `unlocking restricted content frees only the restricted picker`() {
        val rows = ratingRows(fresh.copy(restrictedLocked = false))

        assertFalse(rows.of(ContentRating.Mature).enabled)
        assertTrue(rows.of(ContentRating.Restricted).enabled)
    }

    @Test
    fun `with both floors lifted every picker is enabled`() {
        assertTrue(ratingRows(unlocked).all { it.enabled })
    }

    @Test
    fun `a locked picker still shows what was saved`() {
        val row = ratingRows(fresh.copy(restrictedAction = ContentAction.Show)).of(ContentRating.Restricted)

        assertEquals(ContentAction.Show, row.selected)
        assertFalse(row.enabled)
    }

    @Test
    fun `the segments read Show then Blur then Hide`() {
        assertEquals(listOf(ContentAction.Show, ContentAction.Blur, ContentAction.Hide), ActionChoices)
    }

    @Test
    fun `choosing another action on an open picker sends it`() {
        val row = ratingRows(unlocked).of(ContentRating.Mature)

        assertEquals(SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Hide), row.eventFor(ContentAction.Hide))
    }

    @Test
    fun `choosing the action already saved sends nothing`() {
        val row = ratingRows(unlocked).of(ContentRating.Mature)

        assertNull(row.eventFor(ContentAction.Show))
    }

    @Test
    fun `a locked picker sends nothing for any choice`() {
        val row = ratingRows(fresh).of(ContentRating.Mature)

        for (action in ActionChoices) {
            assertNull(row.eventFor(action), "locked, $action")
        }
    }

    @Test
    fun `each rating sends its own rating`() {
        val rows = ratingRows(unlocked)

        assertEquals(
            SettingsEvent.SetRatingAction(ContentRating.Unknown, ContentAction.Blur),
            rows.of(ContentRating.Unknown).eventFor(ContentAction.Blur),
        )
        assertEquals(
            SettingsEvent.SetRatingAction(ContentRating.Restricted, ContentAction.Hide),
            rows.of(ContentRating.Restricted).eventFor(ContentAction.Hide),
        )
    }

    @Test
    fun `the adult sources switch is disabled until restricted content is unlocked`() {
        val row = adultSourcesRow(fresh)

        assertFalse(row.enabled)
        assertFalse(row.checked)
    }

    @Test
    fun `the adult sources switch shows the saved choice and is enabled once unlocked`() {
        val row = adultSourcesRow(unlocked)

        assertTrue(row.enabled)
        assertTrue(row.checked)
    }

    @Test
    fun `flipping the enabled adult sources switch sends the new value`() {
        val row = adultSourcesRow(unlocked.copy(showAdultSources = false))

        assertEquals(SettingsEvent.SetShowAdultSources(true), row.eventFor(true))
    }

    @Test
    fun `flipping the adult sources switch to the saved value sends nothing`() {
        assertNull(adultSourcesRow(unlocked).eventFor(true))
    }

    @Test
    fun `a disabled adult sources switch sends nothing`() {
        val row = adultSourcesRow(fresh)

        assertNull(row.eventFor(true))
        assertNull(row.eventFor(false))
    }

    @Test
    fun `flipping the launch update switch sends the new value`() {
        assertEquals(SettingsEvent.SetAutoUpdateOnLaunch(false), autoUpdateEvent(SourcesSection(autoUpdateOnLaunch = true), false))
        assertEquals(SettingsEvent.SetAutoUpdateOnLaunch(true), autoUpdateEvent(SourcesSection(autoUpdateOnLaunch = false), true))
    }

    @Test
    fun `the launch update switch sends nothing when it already says so`() {
        assertNull(autoUpdateEvent(SourcesSection(autoUpdateOnLaunch = true), true))
        assertNull(autoUpdateEvent(SourcesSection(autoUpdateOnLaunch = false), false))
    }

    @Test
    fun `the clear button is pressable until a clear is running`() {
        assertTrue(clearLoginsEnabled(SourcesSection(isClearingLogins = false)))
        assertFalse(clearLoginsEnabled(SourcesSection(isClearingLogins = true)))
    }

    @Test
    fun `each rating says its own word`() {
        assertEquals(R.string.settings_rating_unknown, ContentRating.Unknown.labelRes())
        assertEquals(R.string.settings_rating_mature, ContentRating.Mature.labelRes())
        assertEquals(R.string.settings_rating_restricted, ContentRating.Restricted.labelRes())
    }

    @Test
    fun `each action says its own word`() {
        assertEquals(R.string.settings_action_show, ContentAction.Show.labelRes())
        assertEquals(R.string.settings_action_blur, ContentAction.Blur.labelRes())
        assertEquals(R.string.settings_action_hide, ContentAction.Hide.labelRes())
    }

    @Test
    fun `each lock gives its own reason`() {
        assertEquals(R.string.settings_mature_locked, RatingLock.SignIn.reasonRes())
        assertEquals(R.string.settings_restricted_locked, RatingLock.Locked.reasonRes())
    }
}
