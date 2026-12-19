package moe.boundless.feature.backup.icloud

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.Path

/** One file in the app's iCloud container. */
public data class ICloudFile(
    val name: String,
    val sizeBytes: Long,
    /** When iCloud last changed it, in epoch milliseconds, or null when it does not say. */
    val modifiedAtEpochMillis: Long?,
)

/**
 * The app's folder in the owner's iCloud Drive, as the platform gives it. Only Apple has one; the files are plain files moved by
 * `NSFileCoordinator`, so every call can take a while and a failure is a value, never a throw.
 */
public interface ICloudContainer {
    /** True when this device is signed in to iCloud and the app's container is reachable. */
    public suspend fun isAvailable(): Boolean

    /** The files in the container now. */
    public suspend fun list(): Outcome<List<ICloudFile>>

    /** Copies the local file [local] into the container as [name], replacing what was there, and returns once it is handed over. */
    public suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit>

    /** Makes the container's [name] available on this device and copies it to [into]. Fails with NotFound when there is no such file. */
    public suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit>

    /** Removes [name] from the container. A file that is already gone is a success. */
    public suspend fun delete(name: String): Outcome<Unit>

    /** Emits the files in the container whenever another device changes it. Empty where there is nothing to watch. */
    public val changes: Flow<List<ICloudFile>>
}

/** The container of a platform with no iCloud. */
public object NoICloudContainer : ICloudContainer {
    private val nothing = Outcome.Failure(AppError.Storage("iCloud is not available on this device."))

    override suspend fun isAvailable(): Boolean = false

    override suspend fun list(): Outcome<List<ICloudFile>> = nothing

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> = nothing

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> = nothing

    override suspend fun delete(name: String): Outcome<Unit> = nothing

    override val changes: Flow<List<ICloudFile>> = emptyFlow()
}
