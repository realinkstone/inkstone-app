package moe.boundless.kmp.settings

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class SettingsTagsTest {
    @Test
    fun `the fixed tags are the names tests use`() {
        assertEquals("settings_list", SettingsTags.LIST)
        assertEquals("settings_adult_sources", SettingsTags.ADULT_SOURCES)
        assertEquals("settings_auto_update", SettingsTags.AUTO_UPDATE)
        assertEquals("settings_clear_logins", SettingsTags.CLEAR_LOGINS)
        assertEquals("settings_clearing_logins", SettingsTags.CLEARING_LOGINS)
        assertEquals("settings_clear_logins_confirm", SettingsTags.CLEAR_LOGINS_CONFIRM)
        assertEquals("settings_clear_logins_cancel", SettingsTags.CLEAR_LOGINS_CANCEL)
    }

    @Test
    fun `the hub rows are tagged more`() {
        assertEquals("more_appearance", SettingsTags.MORE_APPEARANCE)
        assertEquals("more_sources", SettingsTags.MORE_SOURCES)
        assertEquals("more_navigation", SettingsTags.MORE_NAVIGATION)
        assertEquals("more_library_updates", SettingsTags.MORE_LIBRARY_UPDATES)
    }

    @Test
    fun `a rating segment is tagged by its rating and its action`() {
        assertEquals("settings_rating_mature_blur", SettingsTags.ratingChoice(ContentRating.Mature, ContentAction.Blur))
        assertEquals("settings_rating_restricted_hide", SettingsTags.ratingChoice(ContentRating.Restricted, ContentAction.Hide))
    }

    @Test
    fun `every segment of the card has its own tag`() {
        val tags = ContentRating.entries.flatMap { rating -> ActionChoices.map { SettingsTags.ratingChoice(rating, it) } }

        assertEquals(tags.size, tags.toSet().size)
    }

    @Test
    fun `a lock line is tagged by its rating`() {
        assertEquals("settings_rating_lock_mature", SettingsTags.ratingLock(ContentRating.Mature))
        assertEquals("settings_rating_lock_restricted", SettingsTags.ratingLock(ContentRating.Restricted))
    }

    @Test
    fun `no settings tag can be taken for a per source settings tag`() {
        val tags =
            listOf(SettingsTags.LIST, SettingsTags.ADULT_SOURCES, SettingsTags.AUTO_UPDATE, SettingsTags.CLEAR_LOGINS) +
                ContentRating.entries.map { SettingsTags.ratingLock(it) }

        assertTrue(tags.none { it.startsWith("sourcesettings_") })
    }
}
