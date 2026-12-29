package by.rowing.sanbaiteam.sync.api

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class ApiError(
    val error: String,
    val message: String? = null,
)