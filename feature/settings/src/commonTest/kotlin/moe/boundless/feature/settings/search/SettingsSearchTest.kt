package moe.boundless.feature.settings.search

import moe.boundless.feature.settings.ReadingTab
import moe.boundless.feature.settings.SettingsDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsSearchTest {
    private val small =
        listOf(
            SettingsSearchEntry(
                "Grayscale",
                "Reading Settings",
                SettingsDestination.ReadingSettings(ReadingTab.Comics),
                "Comics · Color Filter",
            ),
            SettingsSearchEntry(
                "Reading Hours",
                "Parental Controls",
                SettingsDestination.ParentalControls,
                "Restrict when reading is allowed.",
            ),
            SettingsSearchEntry(
                "Backups Kept",
                "Backup and Restore",
                SettingsDestination.Backup,
                "How many to keep.",
                aliases = "snapshots",
            ),
            SettingsSearchEntry("Reading Mode", "Reading Settings", SettingsDestination.ReadingSettings(ReadingTab.Comics)),
        )

    private fun labels(query: String) = SettingsSearch.find(query, small).map { it.entry.label }

    @Test
    fun `a blank query finds nothing`() {
        assertTrue(SettingsSearch.find("", small).isEmpty())
        assertTrue(SettingsSearch.find("   \t ", small).isEmpty())
    }

    @Test
    fun `the words are lower case and split on white space`() {
        assertEquals(listOf("reading", "hours"), SettingsSearch.words("  Reading   HOURS "))
    }

    @Test
    fun `case does not matter`() {
        assertEquals(listOf("Grayscale"), labels("GRAYSCALE"))
    }

    @Test
    fun `every word must be somewhere in the entry in any order`() {
        assertEquals(listOf("Reading Hours"), labels("hours reading"))
        assertTrue(labels("reading nonsense").isEmpty())
    }

    @Test
    fun `the section the subtitle and the aliases are searched too`() {
        assertEquals(listOf("Reading Hours"), labels("parental"))
        assertEquals(listOf("Grayscale"), labels("color filter"))
        assertEquals(listOf("Backups Kept"), labels("snapshots"))
    }

    @Test
    fun `an entry whose own label holds every word comes before one that matches elsewhere`() {
        // Reading Hours matches by its label; Grayscale and Reading Mode match "reading" through their section.
        val found = labels("reading")
        assertEquals("Reading Hours", found.first())
        assertEquals(setOf("Reading Hours", "Grayscale", "Reading Mode"), found.toSet())
        // Reading Mode also holds the word in its label, and keeps the index order next to Reading Hours.
        assertEquals(listOf("Reading Hours", "Reading Mode", "Grayscale"), found)
    }

    @Test
    fun `a match knows its place in the index searched`() {
        assertEquals(2, SettingsSearch.find("kept", small).single().position)
    }

    @Test
    fun `the words that hit are marked in the label`() {
        val runs = SettingsSearch.runsOf("Reading Hours", listOf("hour", "read"))
        assertEquals(listOf(LabelRun("Read", true), LabelRun("ing ", false), LabelRun("Hour", true), LabelRun("s", false)), runs)
    }

    @Test
    fun `a label no word touches is one plain run`() {
        assertEquals(listOf(LabelRun("Grayscale", false)), SettingsSearch.runsOf("Grayscale", listOf("zzz")))
    }

    @Test
    fun `overlapping words mark their union once`() {
        assertEquals(
            listOf(LabelRun("Reading", true), LabelRun(" Hours", false)),
            SettingsSearch.runsOf("Reading Hours", listOf("read", "ading")),
        )
    }

    @Test
    fun `an empty label has no runs`() {
        assertTrue(SettingsSearch.runsOf("", listOf("a")).isEmpty())
    }

    // The real index

    private val real = SettingsSearchIndex.entries

    @Test
    fun `the index is large and every entry has a label and a section`() {
        assertTrue(real.size > 200, "entries: ${real.size}")
        for (entry in real) {
            assertTrue(entry.label.isNotBlank() && entry.section.isNotBlank(), entry.toString())
            assertEquals(entry.aliases, entry.aliases.lowercase(), "aliases are lower case: ${entry.label}")
        }
    }

    @Test
    fun `no entry is listed twice`() {
        val keys = real.map { Triple(it.label, it.section, it.destination) }
        assertEquals(keys.size, keys.toSet().size, "duplicates: ${keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys}")
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        for (entry in real) {
            for (text in listOfNotNull(entry.label, entry.section, entry.subtitle, entry.aliases)) {
                assertFalse(text.contains('—') || text.contains('–') || text.contains("--"), text)
            }
        }
    }

    @Test
    fun `every page a result opens is a destination the platforms handle`() {
        val known: Set<SettingsDestination> =
            setOf(
                SettingsDestination.Sources,
                SettingsDestination.Navigation,
                SettingsDestination.LibraryUpdates,
                SettingsDestination.Appearance,
                SettingsDestination.AccountSync,
                SettingsDestination.RecentUpdates,
                SettingsDestination.Upcoming,
                SettingsDestination.Statistics,
                SettingsDestination.Backup,
                SettingsDestination.Downloads,
                SettingsDestination.Tracking,
                SettingsDestination.AppLock,
                SettingsDestination.ParentalControls,
                SettingsDestination.SourceSafety,
                SettingsDestination.ErrorLog,
                SettingsDestination.Content,
                SettingsDestination.SourcePreferences,
                SettingsDestination.DownloadQueue,
                SettingsDestination.UpcomingSettings,
                SettingsDestination.LocalFiles,
                SettingsDestination.Servers,
                SettingsDestination.Storage,
                SettingsDestination.Notifications,
                SettingsDestination.Permissions,
                SettingsDestination.LibraryCards,
                SettingsDestination.CardBadges,
                SettingsDestination.SeriesPage,
                SettingsDestination.Network,
                SettingsDestination.Background,
                SettingsDestination.CoverPanorama,
                SettingsDestination.Translation,
                SettingsDestination.TextReplace,
            ) + ReadingTab.entries.map { SettingsDestination.ReadingSettings(it) }
        assertEquals(emptySet(), real.map { it.destination }.toSet() - known)
    }

    @Test
    fun `a setting only one app has is offered to that app and the rest are offered to both`() {
        val apple = SettingsSearchIndex.forPlatform(SettingsPlatform.Apple)
        val android = SettingsSearchIndex.forPlatform(SettingsPlatform.Android)
        assertEquals(real.filter { it.onlyOn != SettingsPlatform.Apple }, android)
        assertEquals(real.filter { it.onlyOn != SettingsPlatform.Android }, apple)
        assertTrue(apple.size < android.size)
        assertTrue(apple.none { it.onlyOn == SettingsPlatform.Android })
        assertTrue(android.none { it.onlyOn == SettingsPlatform.Apple })
        assertTrue(apple.any { it.label == "Keep Screen On" })
        assertTrue(android.any { it.label == "Screenshots" } && apple.none { it.label == "Screenshots" })
    }

    @Test
    fun `typing a setting by name finds its page`() {
        fun first(query: String) = SettingsSearch.find(query).first().entry
        assertEquals(SettingsDestination.ReadingSettings(ReadingTab.General), first("keep screen on").destination)
        assertEquals(SettingsDestination.ReadingSettings(ReadingTab.Comics), first("grayscale").destination)
        assertEquals(SettingsDestination.ParentalControls, first("reading hours").destination)
        assertEquals(SettingsDestination.Backup, first("safety snapshot").destination)
        assertEquals(SettingsDestination.ReadingSettings(ReadingTab.Novels), first("paragraph spacing").destination)
        assertEquals(SettingsDestination.DownloadQueue, first("pause all").destination)
        assertEquals(SettingsDestination.ErrorLog, first("error log").destination)
    }

    @Test
    fun `the permissions are found by the names the page gives them`() {
        fun first(query: String) = SettingsSearch.find(query).first().entry

        fun pages(query: String) = SettingsSearch.find(query).map { it.entry.destination }
        assertEquals(SettingsDestination.Permissions, first("permissions").destination)
        assertEquals(SettingsDestination.Permissions, first("live updates").destination)
        assertEquals(SettingsDestination.Permissions, first("live activities").destination)
        assertTrue(SettingsDestination.Permissions in pages("notifications permission"))
        assertTrue(SettingsDestination.Permissions in pages("battery"))
        assertTrue(SettingsDestination.Permissions in pages("downloads folder"))
    }

    @Test
    fun `each platform is offered the permissions it has and not the other's`() {
        fun labels(platform: SettingsPlatform) =
            SettingsSearchIndex
                .forPlatform(platform)
                .filter { it.destination == SettingsDestination.Permissions }
                .map { it.label }
        val android = labels(SettingsPlatform.Android)
        val apple = labels(SettingsPlatform.Apple)

        assertTrue("Live Updates" in android && "Live Updates" !in apple)
        assertTrue("Live Activities" in apple && "Live Activities" !in android)
        assertTrue("Background Running" in android && "Background App Refresh" in apple)
        assertTrue("Install Updates" in android && "Install Updates" !in apple)
        assertTrue("Notifications" in android && "Notifications" in apple)
        assertTrue("Download Location" in android && "Download Location" in apple)
        assertTrue(listOf("Photos", "Camera", "iCloud", "Mobile Data").none { it in android })
    }
}
