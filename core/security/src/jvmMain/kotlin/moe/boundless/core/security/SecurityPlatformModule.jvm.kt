package moe.boundless.core.security

import org.koin.core.module.Module
import org.koin.dsl.module
import java.security.SecureRandom

/** The JVM target exists for tests and tools, so its store is memory only and dies with the process. */
public actual val securityPlatformModule: Module =
    module {
        single<SecureRandomBytes> {
            val random = SecureRandom()
            SecureRandomBytes { count -> ByteArray(count).also(random::nextBytes) }
        }
        single<SecretStore> { InMemorySecretStore() }
    }
