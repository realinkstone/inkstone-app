package moe.boundless.core.preferences

import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.native.Platform

@OptIn(ExperimentalForeignApi::class)
private fun applicationSupportPath(): String {
    val url =
        checkNotNull(
            NSFileManager.defaultManager.URLForDirectory(
                directory = NSApplicationSupportDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = null,
            ),
        )
    return checkNotNull(url.path)
}

@OptIn(ExperimentalNativeApi::class)
public actual val preferencesPlatformModule: Module =
    module {
        single(PreferencesDirectory) { applicationSupportPath() }
        single(SynopsisExpandsByDefault) { Platform.osFamily == OsFamily.MACOSX }
    }
