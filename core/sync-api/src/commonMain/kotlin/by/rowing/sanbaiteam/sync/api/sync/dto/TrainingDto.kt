package by.rowing.sanbaiteam.sync.api.sync.dto

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlinx.serialization.Serializable

@AllowDetektPublic
@Serializable
data class TrainingDto(
    val id: String,
    val ownerAccountId: String? = null,
    val dateMillis: Long,
    val type: String,
    val pieces: List<PieceDto> = emptyList(),
    val sourceFileExtension: String? = null,
    val sourceFileBase64: String? = null,
    val sourceFileSha256: String? = null,
    val sourceFileSizeBytes: Long? = null,
)