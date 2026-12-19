package moe.boundless.kmp.player.logic

/**
 * Which source a track group came from when several sources are merged into one item. The merged player prefixes each group id with
 * the position of its source and a colon: the video is 0, the separate audio files follow it in order, the subtitle files after them.
 */
internal object MergedGroupId {
    /** The position of the source in the merge, or null for an id with no prefix (an item that was not merged). */
    fun sourceIndex(groupId: String?): Int? {
        if (groupId == null || ':' !in groupId) return null
        return groupId.substringBefore(':').toIntOrNull()
    }

    /** The index among the separate audio files, or null when the group belongs to the video itself or to nothing known. */
    fun externalAudioIndex(
        groupId: String?,
        audioCount: Int,
    ): Int? {
        val source = sourceIndex(groupId) ?: return null
        val index = source - 1
        return index.takeIf { it in 0 until audioCount }
    }
}
