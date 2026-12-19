@file:OptIn(ExperimentalForeignApi::class)

package moe.boundless.core.security

import kotlinx.cinterop.ExperimentalForeignApi
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.sealed.storageFailure
import platform.Security.errSecInteractionNotAllowed

private const val LOCKED = "Unlock your device to use secure storage."

/**
 * The failure a Keychain call that returned [status] becomes. A locked Keychain (-25308) is the one a reader can fix, as
 * in a launch that happens while the phone is locked, so it says so. Reads do not wait for the unlock.
 */
internal fun keychainFailure(status: Int): Outcome.Failure =
    if (status == errSecInteractionNotAllowed) {
        storageFailure(LOCKED)
    } else {
        storageFailure("Secure storage refused the request (Keychain error $status). Try again.")
    }
