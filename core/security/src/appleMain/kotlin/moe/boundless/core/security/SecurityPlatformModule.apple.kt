package moe.boundless.core.security

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

/** Apple keeps secrets in the Keychain as generic passwords of the service `moe.boundless.secrets`. */
@OptIn(ExperimentalForeignApi::class)
public actual val securityPlatformModule: Module =
    module {
        single<SecureRandomBytes> {
            SecureRandomBytes { count ->
                val bytes = ByteArray(count)
                bytes.usePinned { pinned ->
                    check(SecRandomCopyBytes(kSecRandomDefault, count.toULong(), pinned.addressOf(0)) == 0) {
                        "The system could not provide random bytes."
                    }
                }
                bytes
            }
        }
        single<SecretStore> { KeychainSecretStore(errorLog = getOrNull<ErrorLog>() ?: NoErrorLog) }
    }
