package moe.boundless.kmp.settings

import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.SettingsRow
import moe.boundless.feature.settings.search.SettingsPlatform
import moe.boundless.feature.settings.search.SettingsSearchIndex
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Keeps the settings search honest: every label it can find has to be a label some page of the app shows, read from the string
 * resources as the files they are, since the plain JVM tests have no Android resources to load.
 */
class SettingsSearchIndexTest {
    // Names that no string resource holds: the trackers, which the app takes from its own code.
    private val fromCode = setOf("AniList", "MyAnimeList", "Kitsu", "MangaUpdates", "MangaBaka", "Shikimori", "Bangumi")

    private val shown: List<String> by lazy {
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        File("src/main/res/values")
            .listFiles { file -> file.name.startsWith("strings") && file.extension == "xml" }
            .orEmpty()
            .flatMap { file ->
                val root = builder.parse(file).documentElement
                val strings = root.getElementsByTagName("string")
                val items = root.getElementsByTagName("item")
                List(strings.length) { (strings.item(it) as Element).textContent } +
                    List(items.length) { (items.item(it) as Element).textContent }
            }.map { it.replace("\\'", "'").replace("\\\"", "\"").trim() }
    }

    // A string with a placeholder ("Incognito for %1$s Titles") matches a label that fills it in.
    private val patterns: List<Regex> by lazy {
        shown
            .filter { Regex("%\\d?\\$?[sd]").containsMatchIn(it) }
            .map { text -> Regex(text.split(Regex("%\\d?\\$?[sd]")).joinToString(".+") { Regex.escape(it) }) }
    }

    private fun isShown(label: String): Boolean = label in shown || patterns.any { it.matches(label) }

    @Test
    fun `every label the search can find is a label a page shows`() {
        val missing =
            SettingsSearchIndex
                .forPlatform(
                    SettingsPlatform.Android,
                ).map { it.label }
                .distinct()
                .filterNot { it in fromCode || isShown(it) }
        assertTrue(missing.isEmpty(), "labels that no string resource shows: $missing")
    }

    @Test
    fun `the index covers every page the hub opens`() {
        val destinations = SettingsSearchIndex.entries.map { it.destination }.toSet()
        for (row in SettingsRow.entries) {
            val destination =
                when (row) {
                    SettingsRow.Sources -> SettingsDestination.Sources
                    SettingsRow.Navigation -> SettingsDestination.Navigation
                    SettingsRow.LibraryUpdates -> SettingsDestination.LibraryUpdates
                    SettingsRow.Appearance -> SettingsDestination.Appearance
                    SettingsRow.AccountSync -> SettingsDestination.AccountSync
                    SettingsRow.RecentUpdates -> SettingsDestination.RecentUpdates
                    SettingsRow.Upcoming -> SettingsDestination.Upcoming
                    SettingsRow.Statistics -> SettingsDestination.Statistics
                    SettingsRow.Backup -> SettingsDestination.Backup
                    SettingsRow.LocalFiles -> SettingsDestination.LocalFiles
                    SettingsRow.Servers -> SettingsDestination.Servers
                    SettingsRow.Downloads -> SettingsDestination.Downloads
                    SettingsRow.Tracking -> SettingsDestination.Tracking
                    SettingsRow.AppLock -> SettingsDestination.AppLock
                    SettingsRow.ParentalControls -> SettingsDestination.ParentalControls
                    SettingsRow.SourceSafety -> SettingsDestination.SourceSafety
                    SettingsRow.ErrorLog -> SettingsDestination.ErrorLog
                    SettingsRow.Notifications -> SettingsDestination.Notifications
                    SettingsRow.Network -> SettingsDestination.Network
                    SettingsRow.Translation -> SettingsDestination.Translation
                    SettingsRow.Permissions -> SettingsDestination.Permissions
                }
            assertTrue(destination in destinations, "no search entry opens $row")
        }
    }
}
