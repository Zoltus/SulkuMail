package fi.sulku.sulkumail.auth

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import kotlinx.cinterop.refTo
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault

@OptIn(ExperimentalForeignApi::class)
internal actual fun secureRandomBytes(count: Int): ByteArray = ByteArray(count).also {
    check(SecRandomCopyBytes(kSecRandomDefault, count.convert(), it.refTo(0)) == errSecSuccess) { "No random numbers" }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun sha256(bytes: ByteArray): ByteArray = UByteArray(CC_SHA256_DIGEST_LENGTH).also {
    CC_SHA256(bytes.refTo(0), bytes.size.convert(), it.refTo(0))
}.asByteArray()
