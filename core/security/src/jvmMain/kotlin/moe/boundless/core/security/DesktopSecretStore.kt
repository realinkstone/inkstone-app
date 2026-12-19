package moe.boundless.core.security

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.security.sealed.AesGcmSealer
import moe.boundless.core.security.sealed.SealedFileSecretStore
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.nio.file.Path

/**
 * The secret store of the desktop app: every secret sealed with AES-GCM in `secrets/v1.bin` under [directory], the key in
 * `secrets/key.bin` wrapped by Windows DPAPI, or sealed under a login Keychain key on a Mac. Elsewhere the key is not wrapped, which is for
 * development only.
 */
public fun desktopSecretStore(
    directory: Path,
    errorLog: ErrorLog = NoErrorLog,
): SecretStore = secretStoreWith(directory, hostProtector(), errorLog)

private fun hostProtector(): KeyProtector =
    when {
        isWindows() -> DpapiKeyProtector()
        isMac() -> MacKeychainKeyProtector()
        else -> PlainKeyProtector
    }

private fun isMac(): Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)

internal fun secretStoreWith(
    directory: Path,
    protector: KeyProtector,
    errorLog: ErrorLog = NoErrorLog,
): SecretStore {
    val secrets = directory.resolve(SECRETS_DIRECTORY)
    return SealedFileSecretStore(
        fileSystem = FileSystem.SYSTEM,
        file = secrets.resolve(SECRETS_FILE).toOkioPath(),
        sealer = AesGcmSealer(FileKeySource(secrets.resolve(KEY_FILE), protector)),
        errorLog = errorLog,
    )
}

private fun isWindows(): Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

private const val SECRETS_DIRECTORY = "secrets"
private const val SECRETS_FILE = "v1.bin"
private const val KEY_FILE = "key.bin"
