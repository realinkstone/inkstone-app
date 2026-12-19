@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class, BetaInteropApi::class)

package moe.boundless.core.security

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.sealed.storageFailure
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFArrayRef
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import kotlin.coroutines.cancellation.CancellationException
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.native.Platform

/**
 * The Keychain service. The sandboxed test copy of the Mac app (bundle id ending in `.macqa`, built by `scripts/qa/mac-qa.sh`) keeps
 * items of its own, so it never asks for the reader's.
 */
internal val KEYCHAIN_SERVICE: String =
    if (NSBundle.mainBundle.bundleIdentifier?.endsWith(".macqa") == true) "moe.boundless.secrets.macqa" else "moe.boundless.secrets"

// The first byte of every stored value. It keeps the data from ever being empty, which the Keychain may refuse, and
// leaves room to change the layout later.
private const val FORMAT: Byte = 1

/**
 * A [SecretStore] over Keychain generic passwords: service [service], account = the key, the value as the data.
 *
 * On iOS an item is `AfterFirstUnlockThisDeviceOnly`, so a launch the system starts in the background can read it and
 * nothing syncs to another device. On the Mac the login keychain is used and the data protection keychain is not: the
 * direct build is not team signed, and every call failed there with -34018 in the Flutter app.
 *
 * A locked Keychain (-25308) is a `Storage` failure that asks the reader to unlock; reads do not wait for it. An
 * unsigned simulator build hangs on Keychain access, so this needs a signed run.
 */
internal class KeychainSecretStore(
    private val service: String = KEYCHAIN_SERVICE,
    private val dispatcher: CoroutineDispatcher = DefaultDispatcherProvider.io,
    private val errorLog: ErrorLog = NoErrorLog,
) : SecretStore {
    // The Keychain is safe to call from many threads, but a save is an update then an add, and a removal by prefix lists
    // then deletes, so one change runs at a time.
    private val changes = Mutex()

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> = changes.withLock { call("save") { save(key, value) } }

    override suspend fun get(key: String): Outcome<String?> = call("read") { load(key) }

    override suspend fun remove(key: String): Outcome<Unit> = changes.withLock { call("remove") { erase(key) } }

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> = changes.withLock { call("remove") { eraseMatching(prefix) } }

    private suspend fun <T> call(
        operation: String,
        block: () -> Outcome<T>,
    ): Outcome<T> =
        withContext(dispatcher) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorLog.record("Secure storage could not $operation: ${e::class.simpleName}: ${e.message}", LogLevel.Warning)
                storageFailure()
            }
        }

    private fun save(
        key: String,
        value: String,
    ): Outcome<Unit> =
        withCoreFoundation {
            val attributes = valueAttributes(data(byteArrayOf(FORMAT) + value.encodeToByteArray()))
            when (val updated = SecItemUpdate(item(key), dictionary(*attributes))) {
                errSecSuccess -> Outcome.Success(Unit)
                errSecItemNotFound -> added(SecItemAdd(item(key, *attributes), null))
                else -> keychainFailure(updated)
            }
        }

    private fun load(key: String): Outcome<String?> =
        withCoreFoundation {
            val query = item(key, kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)
            memScoped {
                val found = alloc<CFTypeRefVar>()
                when (val status = SecItemCopyMatching(query, found.ptr)) {
                    errSecSuccess -> Outcome.Success(payloadText(CFBridgingRelease(found.value) as? NSData))
                    errSecItemNotFound -> Outcome.Success(null)
                    else -> keychainFailure(status)
                }
            }
        }

    private fun erase(key: String): Outcome<Unit> = withCoreFoundation { erased(SecItemDelete(item(key))) }

    private fun eraseMatching(prefix: String): Outcome<Unit> {
        val names =
            when (val listed = accounts()) {
                is Outcome.Failure -> return listed
                is Outcome.Success -> listed.value
            }
        for (account in names) {
            if (!account.startsWith(prefix)) continue
            val result = erase(account)
            if (result is Outcome.Failure) return result
        }
        return Outcome.Success(Unit)
    }

    // Every account this service holds. Only attributes are asked for, so no value is decrypted and nothing prompts.
    private fun accounts(): Outcome<List<String>> =
        withCoreFoundation {
            val query = item(null, kSecReturnAttributes to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitAll)
            memScoped {
                val found = alloc<CFTypeRefVar>()
                when (val status = SecItemCopyMatching(query, found.ptr)) {
                    errSecSuccess -> Outcome.Success(accountNames(found.value))
                    errSecItemNotFound -> Outcome.Success(emptyList())
                    else -> keychainFailure(status)
                }
            }
        }

    // The generic password items of this service, narrowed to one account when [key] is given.
    private fun CoreFoundationScope.item(
        key: String?,
        vararg extra: Pair<CFTypeRef?, CFTypeRef?>,
    ): CFDictionaryRef? {
        val entries =
            mutableListOf<Pair<CFTypeRef?, CFTypeRef?>>(
                kSecClass to kSecClassGenericPassword,
                kSecAttrService to text(service),
            )
        if (key != null) entries.add(kSecAttrAccount to text(key))
        entries.addAll(extra)
        return dictionary(*entries.toTypedArray())
    }
}

private fun valueAttributes(payload: CFTypeRef?): Array<Pair<CFTypeRef?, CFTypeRef?>> =
    if (Platform.osFamily == OsFamily.MACOSX) {
        arrayOf(kSecValueData to payload)
    } else {
        arrayOf(kSecValueData to payload, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
    }

private fun added(status: Int): Outcome<Unit> = if (status == errSecSuccess) Outcome.Success(Unit) else keychainFailure(status)

// Removing what is not there is not a failure.
private fun erased(status: Int): Outcome<Unit> =
    if (status == errSecSuccess ||
        status == errSecItemNotFound
    ) {
        Outcome.Success(Unit)
    } else {
        keychainFailure(status)
    }

private fun payloadText(data: NSData?): String? {
    val bytes = data?.toByteArray() ?: return null
    return if (bytes.isNotEmpty() && bytes[0] == FORMAT) bytes.decodeToString(startIndex = 1) else null
}

// Takes over [result], a copied array of attribute dictionaries, and gives it back before returning.
private fun accountNames(result: CFTypeRef?): List<String> {
    if (result == null) return emptyList()
    try {
        val entries: CFArrayRef? = result.reinterpret()
        return (0L until CFArrayGetCount(entries)).mapNotNull { index ->
            val entry: CFDictionaryRef? = CFArrayGetValueAtIndex(entries, index)?.reinterpret()
            val name = CFDictionaryGetValue(entry, kSecAttrAccount) ?: return@mapNotNull null
            asText(CFBridgingRelease(CFRetain(name)))
        }
    } finally {
        CFRelease(result)
    }
}

private fun asText(value: Any?): String? =
    when (value) {
        is String -> value
        is NSString -> value.toString()
        else -> null
    }
