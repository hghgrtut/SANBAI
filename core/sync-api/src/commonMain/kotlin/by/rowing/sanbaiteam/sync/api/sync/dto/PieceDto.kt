package by.rowing.sanbaiteam.sync.api.sync.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class PieceDto(
    val athleteId: String,
    val order: Int,
    val distanceMeters: Int,
    val timeMillis: Long,
    val strokeRate: Double,
    val averageHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val recoveryHeartRate: Int? = null,
    val lactate: Double? = null,
    val sourceFileIndex: Int? = null,
    val sourceIntervalIndex: Int? = null,
)