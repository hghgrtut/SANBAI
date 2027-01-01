package by.rowing.sanbaiteam.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals

internal class SyncCryptoTest {

    @Test
    fun sha256MatchesKnownVectors() {
        assertEquals(
            expected = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            actual = sha256Hex(ByteArray(0)),
        )
        assertEquals(
            expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            actual = sha256Hex("abc".encodeToByteArray()),
        )
        assertEquals(
            expected = "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            actual = sha256Hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()),
        )
    }

    @Test
    fun sha256HandlesMultiBlockInput() {
        val input = ByteArray(1000) { index -> (index and 0xff).toByte() }
        assertEquals(
            expected = "a8af099bf2e878609558dbf69d8f88f4a31040a8cf84b549a0cfa912f12ffc3f",
            actual = sha256Hex(input),
        )
    }

    @Test
    fun base64EncodesWithoutLineBreaks() {
        assertEquals(
            expected = "YWJj",
            actual = encodeBase64("abc".encodeToByteArray()),
        )
        assertEquals(
            expected = "AAECAwQ=",
            actual = encodeBase64(byteArrayOf(0, 1, 2, 3, 4)),
        )
    }
}
