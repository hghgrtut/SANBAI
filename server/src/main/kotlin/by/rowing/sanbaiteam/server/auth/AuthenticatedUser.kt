package by.rowing.sanbaiteam.server.auth

internal data class AuthenticatedUser(
    val id: String,
    val username: String,
    val inviteCode: String,
)