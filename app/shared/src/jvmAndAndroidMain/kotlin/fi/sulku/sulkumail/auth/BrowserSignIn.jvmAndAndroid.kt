package fi.sulku.sulkumail.auth

import java.security.MessageDigest
import java.security.SecureRandom

internal actual fun secureRandomBytes(count: Int): ByteArray = ByteArray(count).also(SecureRandom()::nextBytes)

internal actual fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
