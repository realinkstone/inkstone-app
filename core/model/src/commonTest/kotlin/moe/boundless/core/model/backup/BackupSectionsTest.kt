package moe.boundless.core.model.backup

import moe.boundless.core.model.backup.BackupSectionId.AppLock
import moe.boundless.core.model.backup.BackupSectionId.Appearance
import moe.boundless.core.model.backup.BackupSectionId.ContentRatingRules
import moe.boundless.core.model.backup.BackupSectionId.DownloadPreferences
import moe.boundless.core.model.backup.BackupSectionId.Downloads
import moe.boundless.core.model.backup.BackupSectionId.ExtensionsAndRepos
import moe.boundless.core.model.backup.BackupSectionId.History
import moe.boundless.core.model.backup.BackupSectionId.LibraryAndCategories
import moe.boundless.core.model.backup.BackupSectionId.LibraryPreferences
import moe.boundless.core.model.backup.BackupSectionId.LibraryUpdateSettings
import moe.boundless.core.model.backup.BackupSectionId.OtherSettings
import moe.boundless.core.model.backup.BackupSectionId.ParentalControls
import moe.boundless.core.model.backup.BackupSectionId.ReadingPreferences
import moe.boundless.core.model.backup.BackupSectionId.TrackingLinks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val READING = "reading_preferences_store_v1"
private const val DOWNLOAD_PREFS = "download_preferences_store_v1"
private const val FUTURE = "future_pack_store_v1"

/** Ports of `backup_sections_test.dart` and the shape cases of `preference_store_registry_test.dart`. */
class BackupSectionsTest {
    // The Dart `_full()` payload, as the inventory pass reports it.
    private fun full() =
        BackupContents(
            payloadSizes =
                mapOf(
                    "library" to 2,
                    "categories" to 1,
                    "history" to 1,
                    "extensionIds" to 2,
                    "repos" to 1,
                    "downloads" to 1,
                    "trackingLinks" to 0,
                    "importNotes" to 1,
                ),
            storeKeys = setOf(READING, DOWNLOAD_PREFS, FUTURE),
        )

    @Test
    fun `a full backup reports its data groups and stores and Other`() {
        assertEquals(
            listOf(LibraryAndCategories, History, ExtensionsAndRepos, Downloads, ReadingPreferences, DownloadPreferences, OtherSettings),
            BackupSections.presentIn(full()),
        )
    }

    @Test
    fun `an old backup with no stores and no trackingLinks`() {
        val old = BackupContents(payloadSizes = mapOf("library" to 1, "history" to 0))

        assertEquals(listOf(LibraryAndCategories), BackupSections.presentIn(old))
    }

    @Test
    fun `an empty payload has no sections`() {
        assertTrue(BackupSections.presentIn(BackupContents()).isEmpty())
    }

    @Test
    fun `a stores value that is not an object reports no store keys and so no sections`() {
        assertTrue(BackupSections.presentIn(BackupContents(payloadSizes = mapOf("stores" to 0))).isEmpty())
    }

    @Test
    fun `read marks alone make the history section present`() {
        assertEquals(listOf(History), BackupSections.presentIn(BackupContents(payloadSizes = mapOf("readNumbers" to 3))))
    }

    @Test
    fun `dropping history leaves library and stores intact`() {
        val keep = BackupSections.presentIn(full()).toSet() - History

        val out = BackupSections.filtered(full(), keep)

        assertFalse("history" in out.payloadSizes)
        assertEquals(2, out.payloadSizes["library"])
        assertEquals(1, out.payloadSizes["categories"])
        assertEquals(3, out.storeKeys.size)
        assertEquals(1, out.payloadSizes["importNotes"])
    }

    @Test
    fun `dropping a store section removes only that stores entry`() {
        val keep = BackupSections.presentIn(full()).toSet() - ReadingPreferences

        val out = BackupSections.filtered(full(), keep)

        assertFalse(READING in out.storeKeys)
        assertTrue(DOWNLOAD_PREFS in out.storeKeys)
        assertTrue(FUTURE in out.storeKeys)
        assertTrue("history" in out.payloadSizes)
    }

    @Test
    fun `unknown store keys land in Other and are dropped with it`() {
        assertEquals(OtherSettings, BackupSections.ofStoreKey(FUTURE))
        val keep = BackupSections.presentIn(full()).toSet() - OtherSettings

        val stores = BackupSections.filtered(full(), keep).storeKeys

        assertFalse(FUTURE in stores)
        assertEquals(2, stores.size)
    }

    @Test
    fun `keeping nothing removes every section but not the envelope`() {
        val out = BackupSections.filtered(full(), emptySet())

        for (key in listOf("library", "categories", "history", "extensionIds", "repos", "downloads", "trackingLinks")) {
            assertFalse(key in out.payloadSizes, key)
        }
        assertTrue(out.storeKeys.isEmpty())
        assertEquals(mapOf("importNotes" to 1), out.payloadSizes)
    }

    @Test
    fun `filtering does not mutate the original`() {
        val sizes = mutableMapOf("library" to 2, "history" to 1)
        val stores = mutableSetOf(READING, FUTURE)
        val original = BackupContents(sizes, stores)

        BackupSections.filtered(original, emptySet())

        assertEquals(mapOf("library" to 2, "history" to 1), sizes)
        assertEquals(setOf(READING, FUTURE), stores)
        assertEquals(setOf(READING, FUTURE), original.storeKeys)
    }

    @Test
    fun `the 14 sections come in the Flutter order with their stored names`() {
        assertEquals(
            listOf(
                "libraryAndCategories",
                "history",
                "extensionsAndRepos",
                "downloads",
                "trackingLinks",
                "libraryPreferences",
                "appearance",
                "readingPreferences",
                "contentRatingRules",
                "parentalControls",
                "appLock",
                "downloadPreferences",
                "libraryUpdateSettings",
                "otherSettings",
            ),
            BackupSections.all.map { it.id.storedName },
        )
        assertEquals(BackupSectionId.entries, BackupSections.all.map { it.id })
        assertEquals(LibraryAndCategories, BackupSectionId.fromStored("libraryAndCategories"))
        assertNull(BackupSectionId.fromStored("somethingNew"))
    }

    @Test
    fun `the labels are the Flutter titles`() {
        assertEquals("Library & Categories", BackupSections.of(LibraryAndCategories).label)
        assertEquals("History & Read Chapters", BackupSections.of(History).label)
        assertEquals("Downloaded Chapters", BackupSections.of(Downloads).label)
        assertEquals("Other Settings", BackupSections.of(OtherSettings).label)
    }

    @Test
    fun `the export has 13 groups and Other Settings is not one`() {
        assertEquals(13, BackupSections.exportGroups.size)
        assertFalse(BackupSections.exportGroups.any { it.id == OtherSettings })
    }

    @Test
    fun `the payload keys of the data groups are the ones the file uses`() {
        assertEquals(listOf("library", "categories"), BackupSections.of(LibraryAndCategories).payloadKeys)
        assertEquals(listOf("history", "readChapters", "readNumbers"), BackupSections.of(History).payloadKeys)
        assertEquals(listOf("extensionIds", "repos"), BackupSections.of(ExtensionsAndRepos).payloadKeys)
        assertEquals(listOf("downloads"), BackupSections.of(Downloads).payloadKeys)
        assertEquals(listOf("trackingLinks"), BackupSections.of(TrackingLinks).payloadKeys)
        assertTrue(BackupSections.of(History).isDataGroup)
        assertFalse(BackupSections.of(Appearance).isDataGroup)
    }

    @Test
    fun `every payload key is owned once`() {
        val keys = BackupSections.all.flatMap { it.payloadKeys }

        assertEquals(keys.size, keys.toSet().size)
        for (section in BackupSections.all) {
            for (key in section.payloadKeys) assertEquals(section.id, BackupSections.ofPayloadKey(key), key)
        }
        assertNull(BackupSections.ofPayloadKey("version"))
        assertNull(BackupSections.ofPayloadKey("importNotes"))
    }

    @Test
    fun `every store key of the registry is owned once`() {
        val registered = BackupSections.stores.map { it.key }
        val owned = BackupSections.all.flatMap { it.storeKeys }

        assertEquals(26, registered.size)
        assertEquals(registered.size, registered.toSet().size)
        assertEquals(registered.toSet(), owned.toSet())
        assertEquals(registered.size, owned.size)
        for (store in BackupSections.stores) {
            assertEquals(store.section, BackupSections.ofStoreKey(store.key), store.key)
            assertEquals(1, BackupSections.all.count { store.key in it.storeKeys }, store.key)
        }
    }

    @Test
    fun `a store belongs to the section of its Flutter flag`() {
        assertEquals(LibraryAndCategories, BackupSections.ofStoreKey("chapter_bookmarks_store_v1"))
        assertEquals(ContentRatingRules, BackupSections.ofStoreKey("source_safety_preferences_store_v1"))
        assertEquals(ContentRatingRules, BackupSections.ofStoreKey("content_settings_store_v1"))
        assertEquals(Appearance, BackupSections.ofStoreKey("app_theme_store_v1"))
        assertEquals(Appearance, BackupSections.ofStoreKey("glass_tuning_store_v1"))
        assertEquals(Appearance, BackupSections.ofStoreKey("background_artwork_store_v1"))
        assertEquals(ReadingPreferences, BackupSections.ofStoreKey("novel_marks_store_v1"))
        assertEquals(ReadingPreferences, BackupSections.ofStoreKey("text_replace_rules_store_v1"))
        assertEquals(ParentalControls, BackupSections.ofStoreKey("parental_controls_store_v1"))
        assertEquals(AppLock, BackupSections.ofStoreKey("app_lock_store_v1"))
        assertEquals(LibraryUpdateSettings, BackupSections.ofStoreKey("updates_feed_preferences_store_v1"))
        for (key in listOf("chapter_list", "library_browsing", "history", "migration", "statistics", "search", "library")) {
            assertEquals(LibraryPreferences, BackupSections.ofStoreKey("${key}_preferences_store_v1"), key)
        }
    }

    @Test
    fun `the four extra stores are Other Settings`() {
        for (key in listOf("series_page_store_v1", "cover_panorama_store_v1", "nav_layout_store_v1", "title_override_store_v1")) {
            assertEquals(OtherSettings, BackupSections.ofStoreKey(key), key)
            assertTrue(key in BackupSections.of(OtherSettings).storeKeys, key)
        }
        assertEquals(listOf(OtherSettings), BackupSections.presentIn(BackupContents(storeKeys = setOf("cover_panorama_store_v1"))))
    }

    @Test
    fun `the stores that merge by id are the user authored ones`() {
        val merging =
            BackupSections.stores
                .filter { it.policy == StorePolicy.MergeById }
                .map { it.key }
                .toSet()

        assertEquals(
            setOf("chapter_bookmarks_store_v1", "text_replace_rules_store_v1", "novel_marks_store_v1", "title_override_store_v1"),
            merging,
        )
        assertEquals(StorePolicy.MergeById, BackupSections.policyOf("novel_marks_store_v1"))
        assertEquals(StorePolicy.Included, BackupSections.policyOf("reading_preferences_store_v1"))
        assertEquals(StorePolicy.Included, BackupSections.policyOf(FUTURE))
    }

    @Test
    fun `device local stores never travel and belong to no section`() {
        val travelling = BackupSections.stores.map { it.key }.toSet()

        assertTrue(BackupSections.deviceLocalKeys.none { it in travelling })
        for (key in listOf("title_safety_index_v1", "category_store_v1", "search_history_store_v1", "backup_schedule_store_v1")) {
            assertEquals(StorePolicy.DeviceLocal, BackupSections.policyOf(key), key)
            assertTrue(BackupSections.isDeviceLocal(key), key)
        }
        assertFalse(BackupSections.isDeviceLocal("cover_panorama_store_v1"))
    }

    @Test
    fun `a full export covers every store and a section follows its flag`() {
        assertEquals(BackupSections.stores.map { it.key }, BackupSections.storeKeysOf(BackupSets.Full))

        val withoutRules = BackupSections.storeKeysOf(BackupSets.Full - ContentRatingRules)

        assertFalse("source_safety_preferences_store_v1" in withoutRules)
        assertFalse("content_settings_store_v1" in withoutRules)
        assertTrue("reading_preferences_store_v1" in withoutRules)
    }

    @Test
    fun `the iCloud snapshot carries chapter stars and no preferences`() {
        assertEquals(setOf(LibraryAndCategories, History), BackupSets.IcloudSnapshot)
        assertEquals(listOf("chapter_bookmarks_store_v1"), BackupSections.storeKeysOf(BackupSets.IcloudSnapshot))
        assertFalse(OtherSettings in BackupSets.IcloudSnapshot)
    }

    @Test
    fun `the full set is every section and none is unavailable`() {
        assertEquals(14, BackupSets.Full.size)
        assertTrue(BackupSections.unavailable.isEmpty())
    }

    @Test
    fun `describing a section for the dialog needs only what the registry says`() {
        val libraryPrefs = BackupSections.of(LibraryPreferences)

        assertEquals(7, libraryPrefs.storeKeys.size)
        assertTrue(libraryPrefs.payloadKeys.isEmpty())
        assertEquals(
            listOf("library_update_preferences_store_v1", "updates_feed_preferences_store_v1"),
            BackupSections.of(LibraryUpdateSettings).storeKeys,
        )
    }
}
