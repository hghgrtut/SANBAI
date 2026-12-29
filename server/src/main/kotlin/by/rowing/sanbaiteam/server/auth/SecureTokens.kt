package by.rowing.sanbaiteam.server.auth

import java.security.SecureRandom
import java.util.Base64

internal object SecureTokens {

    private const val TOKEN_BYTES = 32
    private const val INVITE_CODE_LENGTH = 10
    private const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val random = SecureRandom()

    fun newSessionToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun newInviteCode(): String = buildString(INVITE_CODE_LENGTH) {
        repeat(INVITE_CODE_LENGTH) {
            append(INVITE_ALPHABET[random.nextInt(INVITE_ALPHABET.length)])
        }
    }
}