package by.rowing.sanbaiteam.data.sync

import kotlin.io.encoding.Base64

internal fun encodeBase64(bytes: ByteArray): String = Base64.encode(bytes)

/** SHA-256 в hex (нижний регистр) на платформенной реализации. */
internal expect fun sha256Hex(input: ByteArray): String

internal fun ByteArray.toHexString(): String = joinToString(separator = "") { byte ->
    (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
}