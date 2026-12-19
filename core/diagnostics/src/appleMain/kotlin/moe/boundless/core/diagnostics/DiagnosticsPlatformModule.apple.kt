package moe.boundless.core.diagnostics

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSLocale
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSUserDomainMask
import platform.Foundation.currentLocale
import platform.Foundation.localeIdentifier
import platform.darwin.sysctlbyname
import platform.posix.size_tVar
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.native.Platform

@OptIn(ExperimentalForeignApi::class)
private fun logsPath(): String {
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
    return checkNotNull(url.path) + "/logs"
}

@OptIn(ExperimentalForeignApi::class)
private fun sysctlString(name: String): String? =
    memScoped {
        val size = alloc<size_tVar>()
        if (sysctlbyname(name, null, size.ptr, null, 0u) != 0 || size.value == 0uL) return@memScoped null
        val buffer = allocArray<ByteVar>(size.value.toLong())
        if (sysctlbyname(name, buffer, size.ptr, null, 0u) != 0) return@memScoped null
        buffer.toKString()
    }

@OptIn(ExperimentalNativeApi::class)
private fun headerLines(): List<String> {
    val bundle = NSBundle.mainBundle
    val info = bundle.infoDictionary
    val version = info?.get("CFBundleShortVersionString") as? String ?: "unknown"
    val build = info?.get("CFBundleVersion") as? String ?: "unknown"
    val family = if (Platform.osFamily == OsFamily.MACOSX) "macOS" else "iOS"
    val model = sysctlString(if (Platform.osFamily == OsFamily.MACOSX) "hw.model" else "hw.machine")
    return buildList {
        add("App ID: ${bundle.bundleIdentifier ?: "unknown"}")
        add("App version: $version ($build, ${if (Platform.isDebugBinary) "debug" else "release"})")
        add("OS: $family ${NSProcessInfo.processInfo.operatingSystemVersionString}")
        if (model != null) add("Device model: $model")
        add("Locale: ${NSLocale.currentLocale.localeIdentifier}")
    }
}

public actual val diagnosticsPlatformModule: Module =
    module {
        single(LogsDirectory) { logsPath() }
        single<ReportHeader> { ReportHeader { headerLines() } }
    }
