package by.rowing.sanbaiteam.sync.api.sync.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class WeightDto(
    val athleteId: String,
    val ownerAccountId: String? = null,
    val dateMillis: Long,
    val weightTenths: Int,
)