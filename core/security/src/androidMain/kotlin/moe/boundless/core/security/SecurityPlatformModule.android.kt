package moe.boundless.core.security

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.security.sealed.AesGcmSealer
import moe.boundless.core.security.sealed.SealedFileSecretStore
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module
import java.security.SecureRandom

/**
 * Android keeps secrets sealed with a Keystore key in `files/secrets/v1.bin`. The app must exclude that path from backup
 * and data extraction, because a restored file cannot be opened without the key it was sealed with.
 */
public actual val securityPlatformModule: Module =
    module {
        single<SecureRandomBytes> {
            val random = SecureRandom()
            SecureRandomBytes { count -> ByteArray(count).also(random::nextBytes) }
        }
        single<SecretStore> {
            SealedFileSecretStore(
                fileSystem = FileSystem.SYSTEM,
                file = androidContext().filesDir.absolutePath.toPath() / SECRETS_DIRECTORY / SECRETS_FILE,
                sealer = AesGcmSealer(AndroidKeystoreKeys()),
                errorLog = getOrNull<ErrorLog>() ?: NoErrorLog,
            )
        }
    }

private const val SECRETS_DIRECTORY = "secrets"
private const val SECRETS_FILE = "v1.bin"
