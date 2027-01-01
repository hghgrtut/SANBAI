package by.rowing.sanbaiteam.data.sync

import java.security.MessageDigest

internal actual fun sha256Hex(input: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(input).toHexString()