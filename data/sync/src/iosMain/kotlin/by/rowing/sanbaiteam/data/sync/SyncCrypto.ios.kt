package by.rowing.sanbaiteam.data.sync

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256

private const val SHA256_DIGEST_BYTES = 32

@OptIn(ExperimentalForeignApi::class)
internal actual fun sha256Hex(input: ByteArray): String {
    val digest = ByteArray(SHA256_DIGEST_BYTES)
    if (input.isEmpty()) {
        digest.usePinned { digestPinned ->
            CC_SHA256(null, 0u, digestPinned.addressOf(0).reinterpret())
        }
    } else {
        input.usePinned { inputPinned ->
            digest.usePinned { digestPinned ->
                CC_SHA256(
                    inputPinned.addressOf(0),
                    input.size.toUInt(),
                    digestPinned.addressOf(0).reinterpret(),
                )
            }
        }
    }
    return digest.toHexString()
}