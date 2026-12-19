package moe.boundless.kmp.player.logic

/** Which video track a Quality pick forces. The row the pick lands on and the track it plays are one decision. */
internal object RenditionPick {
    /**
     * The index in [renditions] of the track to force for the pick, or null when nothing is forced (Auto, or a stream with fewer than
     * two rows to choose from). [maxHeight] picks the tallest height at or under it, else the lowest when every one is taller;
     * [maxBitrate] does the same for a stream whose renditions report no size. Of the tracks of that row the one with the best bitrate
     * wins. A track the device cannot decode is never picked.
     */
    fun indexFor(
        renditions: List<Rendition>,
        maxHeight: Int,
        maxBitrate: Int = 0,
    ): Int? {
        val row = QualityPreference.effective(QualityChoices.from(renditions), maxHeight, maxBitrate) ?: return null
        return renditions.indices
            .filter { onRow(renditions[it], row) }
            .maxByOrNull { renditions[it].bitrate }
    }

    private fun onRow(
        rendition: Rendition,
        row: QualityChoice,
    ): Boolean =
        rendition.supported &&
            if (row.sized) {
                rendition.height == row.height
            } else {
                rendition.height == 0 && rendition.bitrate > 0 && QualityChoices.mbps(rendition.bitrate) == row.label
            }
}
