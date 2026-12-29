package by.rowing.sanbaiteam.server.auth

import at.favre.lib.crypto.bcrypt.BCrypt

internal class PasswordHasher(private val cost: Int) {

    fun hash(password: String): String = BCrypt.withDefaults().hashToString(cost, password.toCharArray())

    fun verify(
        password: String,
        passwordHash: String,
    ): Boolean = runCatching {
        BCrypt.verifyer().verify(password.toCharArray(), passwordHash).verified
    }.getOrDefault(false)
}