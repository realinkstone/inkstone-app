package moe.boundless.core.preferences.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.preferences.TitleOverrideJson
import moe.boundless.core.preferences.TitleOverrideStore

/**
 * `title_override_store_v1` over [TitleOverrideStore]. The whole document is the blob. A restore merges it in by title and time, as
 * the Flutter store did: an override edited here since the file was written is never replaced by an older one.
 */
internal class TitleOverridesBlob(
    private val overrides: TitleOverrideStore,
) : PreferenceBlob {
    override val key: String = StoreKeys.TITLE_OVERRIDES
    override val section: BackupSectionId = BackupSections.ofStoreKey(key)

    override suspend fun read(): JsonObject? =
        try {
            TitleOverrideJson.encode(overrides.overrides.first())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            null
        }

    override suspend fun write(blob: JsonObject): Outcome<Unit> =
        try {
            val incoming = TitleOverrideJson.decode(blob)
            overrides.update { it.merge(incoming) }
            Outcome.Success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Storage(STORAGE_FAILURE))
        }

    private companion object {
        const val STORAGE_FAILURE = "Your title details could not be restored. Try again."
    }
}
