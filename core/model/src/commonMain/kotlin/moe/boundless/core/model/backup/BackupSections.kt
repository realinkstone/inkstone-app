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
import moe.boundless.core.model.backup.StorePolicy.Included
import moe.boundless.core.model.backup.StorePolicy.MergeById

/**
 * The registry of what a backup file can hold (the Flutter `backupSections` and `preferenceStoreRegistry`). Every known
 * store key belongs to exactly one section, so the export groups and the restore sections are the same list. The Flutter
 * dialog gave each section one store key and filed the rest under Other Settings; here the stores of the extra
 * preferences flag are Other Settings and every other store sits with its own flag.
 */
public object BackupSections {
    /** Every store that travels, in registry order. */
    public val stores: List<BackupStore> =
        listOf(
            BackupStore("chapter_bookmarks_store_v1", LibraryAndCategories, MergeById),
            BackupStore("library_preferences_store_v1", LibraryPreferences),
            BackupStore("chapter_list_preferences_store_v1", LibraryPreferences),
            BackupStore("library_browsing_preferences_store_v1", LibraryPreferences),
            BackupStore("history_preferences_store_v1", LibraryPreferences),
            BackupStore("migration_preferences_store_v1", LibraryPreferences),
            BackupStore("statistics_preferences_store_v1", LibraryPreferences),
            BackupStore("search_preferences_store_v1", LibraryPreferences),
            BackupStore("app_theme_store_v1", Appearance),
            BackupStore("glass_tuning_store_v1", Appearance),
            BackupStore("background_artwork_store_v1", Appearance),
            BackupStore("reading_preferences_store_v1", ReadingPreferences),
            BackupStore("text_replace_rules_store_v1", ReadingPreferences, MergeById),
            BackupStore("novel_marks_store_v1", ReadingPreferences, MergeById),
            BackupStore("content_settings_store_v1", ContentRatingRules),
            BackupStore("source_safety_preferences_store_v1", ContentRatingRules),
            BackupStore("parental_controls_store_v1", ParentalControls),
            BackupStore("app_lock_store_v1", AppLock),
            BackupStore("download_preferences_store_v1", DownloadPreferences),
            BackupStore("library_update_preferences_store_v1", LibraryUpdateSettings),
            BackupStore("updates_feed_preferences_store_v1", LibraryUpdateSettings),
            BackupStore("series_page_store_v1", OtherSettings),
            BackupStore("cover_panorama_store_v1", OtherSettings),
            BackupStore("nav_layout_store_v1", OtherSettings),
            BackupStore("title_override_store_v1", OtherSettings, MergeById),
            BackupStore("tracking_automation_store_v1", OtherSettings),
        )

    /**
     * The Flutter stores that never travel: the reading session log, the updates feed, the title safety index, search
     * history, network preferences, the category store (categories travel as records), solved checks, saved logins and the
     * backup schedule itself.
     */
    public val deviceLocalKeys: Set<String> =
        setOf(
            "reading_session_log_v1",
            "updates_feed_store_v1",
            "title_safety_index_v1",
            "search_history_store_v1",
            "network_preferences_store_v1",
            "category_store_v1",
            "challenge_sessions_v2",
            "challenge_status_v1",
            "backup_schedule_store_v1",
        )

    /** The 14 sections in the Flutter order. */
    public val all: List<BackupSection> =
        listOf(
            section(LibraryAndCategories, "Library & Categories", payloadKeys = listOf("library", "categories")),
            section(History, "History & Read Chapters", payloadKeys = listOf("history", "readChapters", "readNumbers")),
            section(ExtensionsAndRepos, "Extensions & Repos", payloadKeys = listOf("extensionIds", "repos")),
            section(Downloads, "Downloaded Chapters", payloadKeys = listOf("downloads")),
            section(TrackingLinks, "Tracker Links", payloadKeys = listOf("trackingLinks")),
            section(LibraryPreferences, "Library Preferences"),
            section(Appearance, "Appearance"),
            section(ReadingPreferences, "Reading Preferences"),
            section(ContentRatingRules, "Content Rating Rules"),
            section(ParentalControls, "Parental Controls"),
            section(AppLock, "App Lock"),
            section(DownloadPreferences, "Download Preferences"),
            section(LibraryUpdateSettings, "Library Update Settings"),
            section(OtherSettings, "Other Settings"),
        )

    /** The 13 groups the export dialog offers: every section but Other Settings, which is always written. */
    public val exportGroups: List<BackupSection> = all.filter { it.id != OtherSettings }

    /** Sections this build can neither write nor apply. A dialog shows them disabled and never selects them. Every section works now. */
    public val unavailable: Set<BackupSectionId> = emptySet()

    private val byId: Map<BackupSectionId, BackupSection> = all.associateBy { it.id }
    private val storeByKey: Map<String, BackupStore> = stores.associateBy { it.key }
    private val payloadOwners: Map<String, BackupSectionId> =
        buildMap { all.forEach { section -> section.payloadKeys.forEach { put(it, section.id) } } }

    /** The section registered for [id]. */
    public fun of(id: BackupSectionId): BackupSection = byId.getValue(id)

    /** The section a store key is filed under: its own, or Other Settings for a key no section owns. */
    public fun ofStoreKey(key: String): BackupSectionId = storeByKey[key]?.section ?: OtherSettings

    /** The section that owns the top level payload [key], or null for an envelope key such as `version` or `importNotes`. */
    public fun ofPayloadKey(key: String): BackupSectionId? = payloadOwners[key]

    /** How the store under [key] travels: its registered policy, [StorePolicy.DeviceLocal] for the stores that never do, else included. */
    public fun policyOf(key: String): StorePolicy =
        when {
            key in deviceLocalKeys -> StorePolicy.DeviceLocal
            else -> storeByKey[key]?.policy ?: Included
        }

    /** Whether the store under [key] is one that never travels, so a blob that arrives under it is ignored. */
    public fun isDeviceLocal(key: String): Boolean = key in deviceLocalKeys

    /** The store keys a restore or an export of [selection] covers, in registry order. */
    public fun storeKeysOf(selection: Set<BackupSectionId>): List<String> = stores.filter { it.section in selection }.map { it.key }

    /**
     * The sections [inventory] carries something for, in display order (the Flutter `sectionsPresent`). A section is present
     * when one of its payload keys holds a non empty array or object, or one of its store keys is in the file. Other Settings
     * is present when the file has one of its stores or a store key no section owns.
     */
    public fun presentIn(inventory: BackupContents): List<BackupSectionId> =
        all
            .filter { section ->
                when (section.id) {
                    OtherSettings -> inventory.storeKeys.any { ofStoreKey(it) == OtherSettings }
                    else -> section.payloadKeys.any(inventory::hasContent) || section.storeKeys.any(inventory.storeKeys::contains)
                }
            }.map { it.id }

    /**
     * [inventory] without the payload keys and stores of every section not in [selection] (the Flutter
     * `filterBackupSections`). Keys no section owns, such as `version`, stay. The inventory is not changed.
     */
    public fun filtered(
        inventory: BackupContents,
        selection: Set<BackupSectionId>,
    ): BackupContents =
        BackupContents(
            payloadSizes = inventory.payloadSizes.filterKeys { key -> ofPayloadKey(key)?.let { it in selection } ?: true },
            storeKeys = inventory.storeKeys.filterTo(LinkedHashSet()) { ofStoreKey(it) in selection },
        )

    private fun section(
        id: BackupSectionId,
        label: String,
        payloadKeys: List<String> = emptyList(),
    ): BackupSection =
        BackupSection(
            id = id,
            label = label,
            payloadKeys = payloadKeys,
            storeKeys = stores.filter { it.section == id }.map { it.key },
        )
}
