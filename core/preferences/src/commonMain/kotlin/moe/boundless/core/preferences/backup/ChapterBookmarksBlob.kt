package moe.boundless.core.preferences.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.preferences.ChapterBookmarks
import moe.boundless.core.preferences.ChapterStarsJson

/**
 * `chapter_bookmarks_store_v1` over [ChapterBookmarks]. The whole document is the blob, whose keys are the titles, so no field is
 * named and none rides in the retained blobs. A restore merges it in by chapter and time, as the Flutter store did: stars made
 * here since the file was written stay, and an unstar only removes a star it is newer than.
 */
internal class ChapterBookmarksBlob(
    private val bookmarks: ChapterBookmarks,
) : PreferenceBlob {
    override val key: String = StoreKeys.CHAPTER_BOOKMARKS
    override val section: BackupSectionId = BackupSections.ofStoreKey(key)

    override suspend fun read(): JsonObject? =
        try {
            ChapterStarsJson.encode(bookmarks.stars.first())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            null
        }

    override suspend fun write(blob: JsonObject): Outcome<Unit> =
        try {
            val incoming = ChapterStarsJson.decode(blob)
            bookmarks.update { it.merge(incoming) }
            Outcome.Success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Storage(STORAGE_FAILURE))
        }

    private companion object {
        const val STORAGE_FAILURE = "Your starred chapters could not be restored. Try again."
    }
}
