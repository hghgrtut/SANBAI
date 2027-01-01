package by.rowing.sanbaiteam.core.data.local.sync

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import by.rowing.sanbaiteam.athlete.data.entity.AthleteEntity
import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity

@AllowDetektPublic
@Entity(
    tableName = "sync_athlete_meta",
    foreignKeys = [
        ForeignKey(
            entity = AthleteEntity::class,
            parentColumns = ["id"],
            childColumns = ["localAthleteId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["localAthleteId"]),
        Index(
            value = ["syncId"],
            unique = true,
        ),
    ]
)
data class SyncAthleteMetaEntity(
    @PrimaryKey val localAthleteId: Long,
    val syncId: String,
    val ownerAccountId: String? = null,
)

@AllowDetektPublic
@Entity(
    tableName = "sync_training_meta",
    foreignKeys = [
        ForeignKey(
            entity = TrainingEntity::class,
            parentColumns = ["id"],
            childColumns = ["localTrainingId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["localTrainingId"]),
        Index(
            value = ["syncId"],
            unique = true,
        ),
    ]
)
data class SyncTrainingMetaEntity(
    @PrimaryKey val localTrainingId: Long,
    val syncId: String,
    val ownerAccountId: String? = null,
    val sourceFileSha256: String? = null,
    val sourceFileSizeBytes: Long? = null,
    val sourceFileExtension: String? = null,
    val sourceFileDirty: Boolean = false,
)

@AllowDetektPublic
@Entity(
    tableName = "sync_outbox",
    indices = [Index(
        value = ["entityType", "entityKey"],
        unique = true,
    )]
)
data class SyncOutboxEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val entityType: String,
    val entityKey: String,
    val version: Long = 1,
    val updatedAtMillis: Long,
)

@AllowDetektPublic
@Entity(
    tableName = "sync_tombstone",
    primaryKeys = ["entityType", "entityKey"]
)
data class SyncTombstoneEntity(
    val entityType: String,
    val entityKey: String,
    val deletedAtMillis: Long,
)

@AllowDetektPublic
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: String,
    val value: String,
)
