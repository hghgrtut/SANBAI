package by.rowing.sanbaiteam.sync.api.sync.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class SyncPushRequest(
    val athletes: List<AthleteDto> = emptyList(),
    val weights: List<WeightDto> = emptyList(),
    val trainings: List<TrainingDto> = emptyList(),
)