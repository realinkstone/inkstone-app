package moe.boundless.ui.app.settings

import moe.boundless.ui.app.library.LibraryTags
import moe.boundless.ui.app.settings.account.AccountTags
import moe.boundless.ui.app.settings.background.BackgroundTags
import moe.boundless.ui.app.settings.cards.CardBadgesTags
import moe.boundless.ui.app.settings.cards.LibraryCardsTags
import moe.boundless.ui.app.settings.content.ContentTags
import moe.boundless.ui.app.settings.errorlog.ErrorLogTags
import moe.boundless.ui.app.settings.languages.LanguagesTags
import moe.boundless.ui.app.settings.local.LocalFilesTags
import moe.boundless.ui.app.settings.navigation.NavigationSettingsTags
import moe.boundless.ui.app.settings.network.NetworkTags
import moe.boundless.ui.app.settings.panorama.CoverPanoramaTags
import moe.boundless.ui.app.settings.reading.ReadingSettingsTags
import moe.boundless.ui.app.settings.search.SettingsSearchTags
import moe.boundless.ui.app.settings.series.SeriesPageTags
import moe.boundless.ui.app.settings.servers.ServersTags
import moe.boundless.ui.app.settings.sources.SourcePreferencesTags
import moe.boundless.ui.app.settings.storage.StorageTags
import moe.boundless.ui.app.settings.upcoming.UpcomingSettingsTags
import moe.boundless.ui.app.settings.whatsnew.WhatsNewTags
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertTrue

/** The iPhone tests and the page tests find the Mint settings pages by these strings, so a clash or a rename must fail here first. */
class SettingsTagsTest {
    private val owners =
        listOf(
            AppearanceTags::class.java,
            AccountTags::class.java,
            BackgroundTags::class.java,
            CardBadgesTags::class.java,
            LibraryCardsTags::class.java,
            ContentTags::class.java,
            ErrorLogTags::class.java,
            LanguagesTags::class.java,
            LocalFilesTags::class.java,
            NavigationSettingsTags::class.java,
            NetworkTags::class.java,
            CoverPanoramaTags::class.java,
            ReadingSettingsTags::class.java,
            SettingsSearchTags::class.java,
            SeriesPageTags::class.java,
            ServersTags::class.java,
            SourcePreferencesTags::class.java,
            StorageTags::class.java,
            UpcomingSettingsTags::class.java,
            WhatsNewTags::class.java,
        )

    private fun constants(owner: Class<*>): Map<String, String> =
        owner.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .associate { "${owner.simpleName}.${it.name}" to it.get(null) as String }

    @Test
    fun `every page has a screen tag`() {
        val missing = owners.filter { owner -> constants(owner).keys.none { it.endsWith(".SCREEN") } }
        assertTrue(missing.isEmpty(), "pages without SCREEN: ${missing.map { it.simpleName }}")
    }

    @Test
    fun `no two pages share a tag`() {
        val all = (owners + LibraryTags::class.java).flatMap { constants(it).toList() }
        val repeated = all.groupBy({ it.second }, { it.first }).filterValues { it.size > 1 }
        assertTrue(repeated.isEmpty(), "tags used twice: $repeated")
    }
}
