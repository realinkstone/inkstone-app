package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import okio.IOException

/** The messages a reader sees for a file that cannot be opened, and the mapping from a failed stream to them. */
internal object ContainerErrors {
    /** The one message for every failure to open an encrypted file, since a wrong password and damage both fail the tag. */
    const val WRONG_PASSWORD: String = "Wrong password, or this backup file is corrupted."
    const val TOO_LARGE: String = "That backup file is too large to open."
    const val TOO_LARGE_TO_ENCRYPT: String = "That backup is too large to encrypt."
    const val DAMAGED: String = "That backup file is damaged and cannot be read."
    const val UNREADABLE: String = "That backup file could not be read."
    const val UNWRITABLE: String = "The backup file could not be written."
    const val NO_PASSWORD: String = "Choose a password to encrypt the backup."

    /** Maps a failure met while reading a container stream: past the cap, or damaged gzip data. */
    fun of(failure: IOException): AppError =
        when (failure) {
            is ExpandedSizeException -> AppError.InvalidInput(TOO_LARGE)
            else -> AppError.InvalidInput(DAMAGED)
        }
}
