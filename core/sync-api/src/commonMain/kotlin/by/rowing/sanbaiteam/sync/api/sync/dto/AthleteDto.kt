package by.rowing.sanbaiteam.sync.api.sync.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class AthleteDto(
    val id: String,
    val ownerAccountId: String? = null,
    val name: String,
    val dateOfBirthMillis: Long,
    val isMale: Boolean,
    val speedCoachSerial: String? = null,
)