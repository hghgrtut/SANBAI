package by.rowing.sanbaiteam.sync.api.auth.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class AuthResponse(
    val token: String,
    val me: MeDto,
)