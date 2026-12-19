package moe.boundless.core.model.backup

/**
 * What restoring one section would do on this device now, counted by the same key lookups the merge uses. The sentences
 * ("12 titles, 2 categories to add") are the platform's.
 */
public data class SectionPreview(
    /** Records the merge would add: titles, history rows, links, installs. */
    val toAdd: Int = 0,
    /** Records the merge would change: a history row the file has a newer version of, a title that gains a shelf. */
    val toUpdate: Int = 0,
    /** Records already here and left alone. */
    val unchanged: Int = 0,
    /** Records that cannot be read and would be skipped. */
    val unreadable: Int = 0,
    /** True for a section this build cannot apply. The counts are then zero. */
    val unavailable: Boolean = false,
    /** The second kind of record a section holds: shelves beside titles, repositories beside extensions. */
    val secondaryToAdd: Int = 0,
) {
    /** Whether a restore of the section would change anything. */
    val hasChanges: Boolean get() = toAdd > 0 || toUpdate > 0 || secondaryToAdd > 0

    /** The preview of a section that is not applicable. */
    public companion object {
        /** A section this build cannot apply. */
        public val Unavailable: SectionPreview = SectionPreview(unavailable = true)
    }
}

/** The previews of the sections a selection covers. */
public data class RestorePreview(
    val sections: Map<BackupSectionId, SectionPreview>,
) {
    /** Whether any section would change anything. */
    val hasChanges: Boolean get() = sections.values.any { it.hasChanges }

    /** The preview of [id], or null when the selection did not cover it. */
    public operator fun get(id: BackupSectionId): SectionPreview? = sections[id]
}
