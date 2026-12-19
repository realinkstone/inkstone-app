package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef

/**
 * The covers the reader picked for their titles (the Flutter `CustomCoverService` and `LibraryStore.setCustomCover`): a photo, a
 * file, or another source's cover, kept as an image file on this device. The cover the source sends is never touched, so putting
 * it back is a delete. The files and their list stay on this device: backups and the cloud see the original cover.
 */
public interface CustomCovers {
    /** The `file://` address of each custom cover by title key (`sourceId:mangaId`), now and after every change. */
    public val covers: Flow<Map<String, String>>

    /**
     * Makes the image at [path] the cover of [series]: the file is moved into the covers folder under a new name, so a picture drawn
     * from the old address is never shown for the new one, and the old file is deleted. A failure leaves the old cover.
     */
    public suspend fun adopt(
        series: SeriesRef,
        path: String,
    ): Outcome<Unit>

    /** Puts back the original cover of [series] and deletes the picked file. A title with no custom cover is left alone. */
    public suspend fun reset(series: SeriesRef)

    /** Gives [to] a copy of the custom cover of [from], when it has one (Library Migration: Carry Over Custom Cover). */
    public suspend fun carry(
        from: SeriesRef,
        to: SeriesRef,
    )

    /** The bytes the covers take on this device, for the Storage page. */
    public suspend fun sizeBytes(): Long
}
