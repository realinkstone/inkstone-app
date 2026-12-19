package moe.boundless.core.security

import org.koin.core.module.Module
import org.koin.dsl.module

/** Supplies the platform's [SecretStore]: Keystore on Android, Keychain on Apple, memory on the JVM. */
public expect val securityPlatformModule: Module

/** Koin module of `core/security`: the platform's [SecretStore]. The composition roots list it. */
public val securityModule: Module =
    module {
        includes(securityPlatformModule)
    }
