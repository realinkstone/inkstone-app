package moe.boundless.kmp.settings

import androidx.compose.ui.graphics.Color
import moe.boundless.feature.settings.SettingsRow
import moe.boundless.kmp.R
import moe.boundless.kmp.reader.wiring.ReaderWiringTags
import moe.boundless.kmp.ui.TestTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The rows of the More hub and how they map to the rows the shared holder knows. */
class HubRowsTest {
    private val rows = HubGroups.flatMap { it.rows }

    @Test
    fun `the groups run from Account to Support in a fixed order`() {
        assertEquals(
            listOf(
                R.string.settings_group_account,
                R.string.settings_group_appearance,
                R.string.settings_group_library,
                R.string.settings_group_privacy,
                R.string.settings_group_notifications,
                R.string.settings_group_extensions,
                R.string.settings_group_network,
                R.string.settings_group_content_family,
                R.string.settings_group_support,
            ),
            HubGroups.map { it.titleRes },
        )
    }

    @Test
    fun `every row of the holder has exactly one row in the hub`() {
        // Translation is a card of its own in the Reading part of the hub, shown only where an engine exists, so it is not a group row.
        val grouped = SettingsRow.entries.filter { it != SettingsRow.Translation }
        assertEquals(grouped.toSet(), rows.map { it.row }.toSet())
        assertEquals(grouped.size, rows.size)
    }

    @Test
    fun `the Appearance group holds Appearance`() {
        assertEquals(listOf(SettingsRow.Appearance), HubGroups[1].rows.map { it.row })
    }

    @Test
    fun `the Library group holds its rows in a fixed order`() {
        assertEquals(
            listOf(
                SettingsRow.Navigation,
                SettingsRow.LibraryUpdates,
                SettingsRow.RecentUpdates,
                SettingsRow.Upcoming,
                SettingsRow.Statistics,
                SettingsRow.Downloads,
                SettingsRow.LocalFiles,
                SettingsRow.Servers,
                SettingsRow.Tracking,
                SettingsRow.Backup,
            ),
            HubGroups[2].rows.map { it.row },
        )
    }

    @Test
    fun `the Privacy, Notifications, Sources, Network, Family and Support groups hold their pages`() {
        assertEquals(listOf(SettingsRow.AppLock, SettingsRow.SourceSafety, SettingsRow.Permissions), HubGroups[3].rows.map { it.row })
        assertEquals(listOf(SettingsRow.Notifications), HubGroups[4].rows.map { it.row })
        assertEquals(listOf(SettingsRow.Sources), HubGroups[5].rows.map { it.row })
        assertEquals(listOf(SettingsRow.Network), HubGroups[6].rows.map { it.row })
        assertEquals(listOf(SettingsRow.ParentalControls), HubGroups[7].rows.map { it.row })
        assertEquals(listOf(SettingsRow.ErrorLog), HubGroups[8].rows.map { it.row })
    }

    @Test
    fun `the Account group holds Account Sync`() {
        assertEquals(listOf(SettingsRow.AccountSync), HubGroups[0].rows.map { it.row })
    }

    @Test
    fun `each row has the label and the summary of its page`() {
        val byRow = rows.associateBy { it.row }

        assertEquals(R.string.settings_row_appearance, byRow.getValue(SettingsRow.Appearance).labelRes)
        assertEquals(R.string.settings_row_appearance_summary, byRow.getValue(SettingsRow.Appearance).summaryRes)
        assertEquals(R.string.settings_row_sources, byRow.getValue(SettingsRow.Sources).labelRes)
        assertEquals(R.string.settings_row_sources_summary, byRow.getValue(SettingsRow.Sources).summaryRes)
        assertEquals(R.string.settings_row_navigation, byRow.getValue(SettingsRow.Navigation).labelRes)
        assertEquals(R.string.settings_row_navigation_summary, byRow.getValue(SettingsRow.Navigation).summaryRes)
        assertEquals(R.string.settings_row_library_updates, byRow.getValue(SettingsRow.LibraryUpdates).labelRes)
        assertEquals(R.string.settings_row_library_updates_summary, byRow.getValue(SettingsRow.LibraryUpdates).summaryRes)
        assertEquals(R.string.settings_row_account_sync, byRow.getValue(SettingsRow.AccountSync).labelRes)
        assertEquals(R.string.settings_row_account_sync_summary, byRow.getValue(SettingsRow.AccountSync).summaryRes)
    }

    @Test
    fun `each row has the tag of its page`() {
        val byRow = rows.associateBy { it.row }

        assertEquals("more_appearance", byRow.getValue(SettingsRow.Appearance).tag)
        assertEquals("more_sources", byRow.getValue(SettingsRow.Sources).tag)
        assertEquals("more_navigation", byRow.getValue(SettingsRow.Navigation).tag)
        assertEquals("more_library_updates", byRow.getValue(SettingsRow.LibraryUpdates).tag)
        assertEquals("more_account_sync", byRow.getValue(SettingsRow.AccountSync).tag)
    }

    @Test
    fun `the Sources row carries the tag the benchmarks tap`() {
        assertEquals(TestTags.MORE_SOURCES, rows.first { it.row == SettingsRow.Sources }.tag)
    }

    @Test
    fun `the Reading row keeps the tag it had in the wiring`() {
        assertEquals("more_reading", ReaderWiringTags.MORE_READING)
    }

    @Test
    fun `the badges are the colors of the design table`() {
        val byRow = rows.associateBy { it.row }

        assertEquals(Color(0xFF4B3AED), byRow.getValue(SettingsRow.Appearance).iconColor)
        assertEquals(Color(0xFFD62828), byRow.getValue(SettingsRow.LibraryUpdates).iconColor)
        assertEquals(Color(0xFF12A37E), byRow.getValue(SettingsRow.Sources).iconColor)
        assertEquals(Color(0xFF4B3AED), HubColors.Violet)
        assertEquals(Color(0xFF17AACB), HubColors.Cyan)
        assertEquals(Color(0xFF4B7BEC), HubColors.Blue)
    }

    @Test
    fun `Navigation takes the accent tint`() {
        assertEquals(Color.Unspecified, rows.first { it.row == SettingsRow.Navigation }.iconColor)
    }

    @Test
    fun `no two rows share a tag a label or an icon`() {
        assertEquals(rows.size, rows.map { it.tag }.toSet().size)
        assertEquals(rows.size, rows.map { it.labelRes }.toSet().size)
        assertEquals(rows.size, rows.map { it.icon }.toSet().size)
    }

    @Test
    fun `no two groups share a key`() {
        assertEquals(HubGroups.size, HubGroups.map { it.key }.toSet().size)
    }

    @Test
    fun `the group keys cannot meet the keys of the cards between them`() {
        val cards = setOf(HubContentTypes.READING_KEY, HubContentTypes.CONTENT_KEY, HubContentTypes.SOURCE_SETTINGS_KEY)

        assertEquals(emptySet(), HubGroups.map { it.key }.toSet() intersect cards)
        assertEquals(3, cards.size)
    }

    @Test
    fun `every row has a summary of its own`() {
        assertEquals(rows.size, rows.map { it.summaryRes }.toSet().size)
        assertNotEquals(rows.first().labelRes, rows.first().summaryRes)
    }
}
