package by.rowing.sanbaiteam.data.sync

internal expect class SecureCrypto() {

    fun encrypt(plainText: String): String

    fun decrypt(encoded: String): String?

    fun clear()
}
