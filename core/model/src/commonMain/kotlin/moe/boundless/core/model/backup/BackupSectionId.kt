package moe.boundless.core.model.backup

/**
 * One independently restorable part of a backup file, in the order the Flutter restore dialog lists them. [storedName] is the
 * Flutter enum name, so a section maps one to one to the app that wrote the file.
 */
public enum class BackupSectionId(
    /** The Flutter name of the section. */
    public val storedName: String,
) {
    /** Titles, shelves and the chapter stars. */
    LibraryAndCategories("libraryAndCategories"),

    /** Reading history, read marks and imported chapter numbers. */
    History("history"),

    /** Saved repositories and the installed source ids. */
    ExtensionsAndRepos("extensionsAndRepos"),

    /** Completed downloads. This build cannot apply or write them. */
    Downloads("downloads"),

    /** Links from a title to a tracker entry. */
    TrackingLinks("trackingLinks"),

    /** Library, chapter list, browsing, history, migration, statistics and search settings. */
    LibraryPreferences("libraryPreferences"),

    /** Theme, glass tuning and background artwork. */
    Appearance("appearance"),

    /** Reader settings, text replace rules and novel marks. */
    ReadingPreferences("readingPreferences"),

    /** Content rating actions and source safety. */
    ContentRatingRules("contentRatingRules"),

    /** Parental controls, never a PIN. */
    ParentalControls("parentalControls"),

    /** App lock, never a PIN. */
    AppLock("appLock"),

    /** Download settings. */
    DownloadPreferences("downloadPreferences"),

    /** Library update settings and the updates feed settings. */
    LibraryUpdateSettings("libraryUpdateSettings"),

    /** The extra stores and any store no other section owns. */
    OtherSettings("otherSettings"),
    ;

    /** The way back from a stored name. */
    public companion object {
        /** The section stored as [stored], or null for a name this build does not know. */
        public fun fromStored(stored: String?): BackupSectionId? = entries.firstOrNull { it.storedName == stored }
    }
}
