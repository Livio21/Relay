@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.relay.music.phone

import dev.relay.music.tracking.SecretPlace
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
import platform.CoreFoundation.CFTypeRefVar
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
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/** An entry in the iPhone's keychain. It stays readable while the phone is locked, since music plays on then. */
internal class PhoneSecret(private val service: String) : SecretPlace {
    override fun read(): String? = memScoped {
        val found = alloc<CFTypeRefVar>()
        val status = withEntry { entry ->
            CFDictionaryAddValue(entry, kSecReturnData, kCFBooleanTrue)
            SecItemCopyMatching(entry, found.ptr)
        }
        if (status != errSecSuccess) return@memScoped null
        (CFBridgingRelease(found.value) as? NSData)?.let { NSString.create(it, NSUTF8StringEncoding)?.toString() }
    }

    override fun write(secret: String?) {
        val removed = withEntry(::SecItemDelete)
        check(removed == errSecSuccess || removed == errSecItemNotFound) { "The keychain answered $removed." }
        if (secret == null) return
        val added = withEntry { entry ->
            val data = CFBridgingRetain(NSString.create(string = secret).dataUsingEncoding(NSUTF8StringEncoding))
            CFDictionaryAddValue(entry, kSecValueData, data)
            CFDictionaryAddValue(entry, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            SecItemAdd(entry, null).also { CFRelease(data) }
        }
        check(added == errSecSuccess) { "The keychain answered $added." }
    }

    private fun <T> withEntry(use: (CFMutableDictionaryRef?) -> T): T {
        val entry = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val name = CFBridgingRetain("dev.relay.music.$service")
        val account = CFBridgingRetain("relay")
        CFDictionaryAddValue(entry, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(entry, kSecAttrService, name)
        CFDictionaryAddValue(entry, kSecAttrAccount, account)
        return try {
            use(entry)
        } finally {
            CFRelease(name)
            CFRelease(account)
            CFRelease(entry)
        }
    }
}
