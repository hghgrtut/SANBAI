package by.rowing.sanbaiteam.sync.api.link.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class LinkResponse(
    val trainerUsername: String,
    val alreadyLinked: Boolean,
)