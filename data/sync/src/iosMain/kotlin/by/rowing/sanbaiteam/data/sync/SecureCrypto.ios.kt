package by.rowing.sanbaiteam.data.sync

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Токен хранится только в Keychain. В настройках лежит непрозрачный маркер [KEYCHAIN_MARKER],
 * чтобы `SessionStore` знал, что сессия сохранена; сам токен в настройки не попадает.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal actual class SecureCrypto actual constructor() {

    actual fun encrypt(plainText: String): String {
        val data = (plainText as NSString).dataUsingEncoding(NSUTF8StringEncoding)
            ?: error("Cannot encode token")
        deleteItem()
        val query = baseQuery() ?: error("Cannot create keychain query")
        val value = CFBridgingRetain(data)
        CFDictionaryAddValue(query, kSecValueData, value)
        val status = SecItemAdd(query, null)
        releaseAll(query, value)
        check(status == errSecSuccess) { "Keychain save failed: $status" }
        return KEYCHAIN_MARKER
    }

    @Suppress("UNUSED_PARAMETER")
    actual fun decrypt(encoded: String): String? {
        val query = baseQuery() ?: return null
        CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
        var status = errSecSuccess
        val result = memScoped {
            val pointer = alloc<CFTypeRefVar>()
            status = SecItemCopyMatching(query, pointer.ptr)
            if (status == errSecSuccess) {
                CFBridgingRelease(pointer.value) as? NSData
            } else {
                null
            }
        }
        CFRelease(query)
        if (status != errSecSuccess) return null
        val data = result ?: return null
        return NSString.create(
            data = data,
            encoding = NSUTF8StringEncoding,
        ) as? String?
    }

    actual fun clear() {
        deleteItem()
    }

    private fun deleteItem() {
        val query = baseQuery() ?: return
        SecItemDelete(query)
        CFRelease(query)
    }

    private fun baseQuery(): CFMutableDictionaryRef? {
        val query = CFDictionaryCreateMutable(
            allocator = kCFAllocatorDefault,
            capacity = 0,
            keyCallBacks = kCFTypeDictionaryKeyCallBacks.ptr,
            valueCallBacks = kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: return null
        CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
        val service = CFBridgingRetain(SERVICE as NSString)
        val account = CFBridgingRetain(ACCOUNT as NSString)
        CFDictionaryAddValue(query, kSecAttrService, service)
        CFDictionaryAddValue(query, kSecAttrAccount, account)
        CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        releaseAll(service, account)
        return query
    }

    private fun releaseAll(vararg refs: CFTypeRef?) {
        refs.forEach { ref -> ref?.let { CFRelease(it) } }
    }

    companion object {

        private const val SERVICE = "by.rowing.sanbaiteam.sync"
        private const val ACCOUNT = "bearer_token"
        private const val KEYCHAIN_MARKER = "keychain"
    }
}
