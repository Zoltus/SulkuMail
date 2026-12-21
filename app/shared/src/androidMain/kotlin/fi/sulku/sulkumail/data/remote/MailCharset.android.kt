package fi.sulku.sulkumail.data.remote

import java.nio.charset.Charset

internal actual fun decodeCharset(bytes: ByteArray, charset: String): String? =
    runCatching { Charset.forName(charset) }.getOrNull()?.let { String(bytes, it) }
