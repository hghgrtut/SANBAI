package by.rowing.sanbaiteam.sync.api.auth.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class MeDto(
    val userId: String,
    val username: String,
    val inviteCode: String,
)
