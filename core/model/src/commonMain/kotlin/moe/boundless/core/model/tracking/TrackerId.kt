package moe.boundless.core.model.tracking

import moe.boundless.core.model.backup.TrackerNames

/** Every tracker the app talks to. [storedName] is the Flutter string every backup and every server row uses. */
public enum class TrackerId(
    public val storedName: String,
    public val displayName: String,
    /** The tracker's own score scale: the lowest and highest value it stores (Kitsu counts half points, 2 to 20). */
    public val scoreMin: Int,
    public val scoreMax: Int,
    /** The statuses the tracker can hold. */
    public val statuses: List<LocalTrackStatus>,
    /** The tracker saves the start date of an entry. */
    public val savesStartDate: Boolean = false,
    /** The tracker saves the finish date of an entry. */
    public val savesFinishDate: Boolean = false,
    /** The tracker can remove an entry from the list (Bangumi only resets it). */
    public val canRemove: Boolean = true,
    /** Whether the score may have a decimal (MangaUpdates). */
    public val allowsDecimalScore: Boolean = false,
    /** The tracker holds how far the reader is in chapters. Hardcover counts pages of an edition, so it keeps status and score only. */
    public val savesProgress: Boolean = true,
) {
    AniList(TrackerNames.ANILIST, "AniList", 0, 100, LocalTrackStatus.entries, savesFinishDate = true),
    MyAnimeList(TrackerNames.MAL, "MyAnimeList", 0, 10, LocalTrackStatus.entries, savesFinishDate = true),
    Kitsu(TrackerNames.KITSU, "Kitsu", 2, 20, LocalTrackStatus.entries - LocalTrackStatus.Repeating, savesFinishDate = true),
    Shikimori(TrackerNames.SHIKIMORI, "Shikimori", 0, 10, LocalTrackStatus.entries),
    Bangumi(TrackerNames.BANGUMI, "Bangumi", 0, 10, LocalTrackStatus.entries - LocalTrackStatus.Repeating, canRemove = false),
    MangaUpdates(
        TrackerNames.MANGAUPDATES,
        "MangaUpdates",
        0,
        10,
        LocalTrackStatus.entries - LocalTrackStatus.Repeating,
        allowsDecimalScore = true,
    ),
    MangaBaka(TrackerNames.MANGABAKA, "MangaBaka", 0, 100, LocalTrackStatus.entries, savesStartDate = true, savesFinishDate = true),

    // A rating is 0.5 to 5 stars, held here as half stars, 1 to 10.
    Hardcover(TrackerNames.HARDCOVER, "Hardcover", 0, 10, LocalTrackStatus.entries - LocalTrackStatus.Repeating, savesProgress = false),
    ;

    public companion object {
        /** The tracker a stored name belongs to, or null for a name this build does not know. */
        public fun of(storedName: String): TrackerId? = entries.firstOrNull { it.storedName == storedName }
    }
}

/** The reader's own reading status vocabulary, translated to and from each tracker's wire status by that tracker's adapter. */
public enum class LocalTrackStatus(
    public val label: String,
) {
    Reading("Reading"),
    Completed("Completed"),
    PlanToRead("Plan to read"),
    Dropped("Dropped"),
    OnHold("On hold"),
    Repeating("Rereading"),
}
