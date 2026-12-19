package moe.boundless.feature.backup.drive

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.Path

/** The Google account the backup goes to. */
public data class DriveAccount(
    val email: String,
)

/** The backup file in the app's hidden folder of the reader's Drive. */
public data class DriveFile(
    val sizeBytes: Long,
    /** When Drive last changed it, in epoch milliseconds, or null when it does not say. */
    val modifiedAtEpochMillis: Long?,
)

/**
 * The reader's own Google Drive, as the platform gives it: one app data folder that only this app can see, reached with the
 * `drive.appdata` permission. Signing in and the transfers are the platform's, so every call can take a while and a failure is a
 * value, never a throw.
 */
public interface DriveStore {
    /** True when this build can reach Google Drive at all. */
    public val supported: Boolean

    /** The signed in account, or null. */
    public suspend fun account(): DriveAccount?

    /** Asks the reader to choose a Google account and allow the app folder. */
    public suspend fun signIn(): Outcome<DriveAccount>

    /** Forgets the account on this device. The backup in Drive stays. */
    public suspend fun signOut(): Outcome<Unit>

    /** Copies [local] into the app folder as [name], replacing what was there. */
    public suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit>

    /** Copies [name] from the app folder to [into]. Fails with NotFound when there is no such file. */
    public suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit>

    /** What [name] is now, or null when there is none. */
    public suspend fun info(name: String): Outcome<DriveFile?>
}

/** The store of a platform that has no Google Drive sign in yet. */
public object NoDriveStore : DriveStore {
    private val nothing = Outcome.Failure(AppError.Storage("Google Drive backup is not available on this device yet."))

    override val supported: Boolean = false

    override suspend fun account(): DriveAccount? = null

    override suspend fun signIn(): Outcome<DriveAccount> = nothing

    override suspend fun signOut(): Outcome<Unit> = nothing

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> = nothing

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> = nothing

    override suspend fun info(name: String): Outcome<DriveFile?> = nothing
}
