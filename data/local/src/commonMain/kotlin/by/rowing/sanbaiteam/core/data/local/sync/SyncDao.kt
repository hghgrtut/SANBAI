package by.rowing.sanbaiteam.core.data.local.sync

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import by.rowing.sanbaiteam.athlete.data.entity.AthleteEntity
import by.rowing.sanbaiteam.athlete.data.entity.AthleteWeightEntity
import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.training.data.entity.TrainingAthletePieceEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.data.local.SavedTrainingFilterDao
import kotlinx.coroutines.flow.Flow

@AllowDetektPublic
data class SyncCounts(
    val pendingChanges: Int,
    val unownedAthletes: Int,
    val unownedTrainings: Int,
)

@AllowDetektPublic
data class SyncOwnerRow(
    val localId: Long,
    val ownerAccountId: String?,
)

@AllowDetektPublic
data class AthleteForApply(
    val syncId: String,
    val ownerAccountId: String?,
    val name: String,
    val dateOfBirthMillis: Long,
    val isMale: Boolean,
    val speedCoachSerial: String?,
)

@AllowDetektPublic
data class WeightForApply(
    val athleteSyncId: String,
    val dateMillis: Long,
    val weightTenths: Int,
)

@AllowDetektPublic
data class PieceForApply(
    val athleteSyncId: String,
    val order: Int,
    val distanceMeters: Int,
    val timeMillis: Long,
    val strokeRate: Double,
    val averageHeartRate: Int?,
    val maxHeartRate: Int?,
    val recoveryHeartRate: Int?,
    val lactate: Double?,
    val sourceFileIndex: Int?,
    val sourceIntervalIndex: Int?,
)

@AllowDetektPublic
data class TrainingForApply(
    val syncId: String,
    val ownerAccountId: String?,
    val dateMillis: Long,
    val type: TrainingPieceType,
    val pieces: List<PieceForApply>,
    val sourceFileExtension: String?,
    val sourceFileSha256: String?,
    val sourceFileSizeBytes: Long?,
)

@AllowDetektPublic
data class OutboxCompletion(
    val id: Long,
    val version: Long,
)

@AllowDetektPublic
data class TrainingFileCompletion(
    val syncId: String,
    val sha256: String?,
    val sizeBytes: Long?,
    val extension: String?,
)

@AllowDetektPublic
@Dao
interface SyncDao {

    @Query("SELECT * FROM sync_athlete_meta WHERE localAthleteId = :localAthleteId")
    suspend fun getAthleteMeta(localAthleteId: Long): SyncAthleteMetaEntity?

    @Query("SELECT * FROM sync_athlete_meta WHERE syncId = :syncId")
    suspend fun getAthleteMetaBySyncId(syncId: String): SyncAthleteMetaEntity?

    @Query("SELECT * FROM sync_athlete_meta")
    suspend fun getAllAthleteMeta(): List<SyncAthleteMetaEntity>

    @Query("SELECT * FROM sync_athlete_meta")
    fun observeAllAthleteMeta(): Flow<List<SyncAthleteMetaEntity>>

    @Query("SELECT localAthleteId AS localId, ownerAccountId FROM sync_athlete_meta")
    fun observeAthleteOwners(): Flow<List<SyncOwnerRow>>

    @Query("SELECT localAthleteId AS localId, ownerAccountId FROM sync_athlete_meta")
    suspend fun getAllAthleteOwners(): List<SyncOwnerRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAthleteMeta(meta: SyncAthleteMetaEntity)

    @Query("DELETE FROM sync_athlete_meta WHERE localAthleteId = :localAthleteId")
    suspend fun deleteAthleteMeta(localAthleteId: Long)

    @Query("UPDATE sync_athlete_meta SET ownerAccountId = :ownerAccountId WHERE localAthleteId = :localAthleteId")
    suspend fun updateAthleteOwner(
        localAthleteId: Long,
        ownerAccountId: String?,
    )

    @Query("UPDATE sync_athlete_meta SET ownerAccountId = :ownerAccountId WHERE ownerAccountId IS NULL")
    suspend fun claimUnownedAthletes(ownerAccountId: String)

    @Query("SELECT COUNT(*) FROM sync_athlete_meta WHERE ownerAccountId IS NULL")
    suspend fun countUnownedAthletes(): Int

    @Query("SELECT * FROM sync_training_meta WHERE localTrainingId = :localTrainingId")
    suspend fun getTrainingMeta(localTrainingId: Long): SyncTrainingMetaEntity?

    @Query("SELECT * FROM sync_training_meta WHERE syncId = :syncId")
    suspend fun getTrainingMetaBySyncId(syncId: String): SyncTrainingMetaEntity?

    @Query("SELECT * FROM sync_training_meta")
    suspend fun getAllTrainingMeta(): List<SyncTrainingMetaEntity>

    @Query("SELECT * FROM sync_training_meta")
    fun observeAllTrainingMeta(): Flow<List<SyncTrainingMetaEntity>>

    @Query("SELECT localTrainingId AS localId, ownerAccountId FROM sync_training_meta")
    fun observeTrainingOwners(): Flow<List<SyncOwnerRow>>

    @Query("SELECT localTrainingId AS localId, ownerAccountId FROM sync_training_meta")
    suspend fun getAllTrainingOwners(): List<SyncOwnerRow>

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM sync_outbox) AS pendingChanges,
            (SELECT COUNT(*) FROM sync_athlete_meta WHERE ownerAccountId IS NULL) AS unownedAthletes,
            (SELECT COUNT(*) FROM sync_training_meta WHERE ownerAccountId IS NULL) AS unownedTrainings
        """
    )
    suspend fun getSyncCounts(): SyncCounts

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrainingMeta(meta: SyncTrainingMetaEntity)

    @Query("DELETE FROM sync_training_meta WHERE localTrainingId = :localTrainingId")
    suspend fun deleteTrainingMeta(localTrainingId: Long)

    @Query("UPDATE sync_training_meta SET ownerAccountId = :ownerAccountId WHERE localTrainingId = :localTrainingId")
    suspend fun updateTrainingOwner(
        localTrainingId: Long,
        ownerAccountId: String?,
    )

    @Query("UPDATE sync_training_meta SET ownerAccountId = :ownerAccountId WHERE ownerAccountId IS NULL")
    suspend fun claimUnownedTrainings(ownerAccountId: String)

    @Query("SELECT COUNT(*) FROM sync_training_meta WHERE ownerAccountId IS NULL")
    suspend fun countUnownedTrainings(): Int

    @Transaction
    suspend fun claimUnownedData(ownerAccountId: String) {
        claimUnownedAthletes(ownerAccountId = ownerAccountId)
        claimUnownedTrainings(ownerAccountId = ownerAccountId)
    }

    @Query("UPDATE sync_training_meta SET sourceFileDirty = 1 WHERE localTrainingId = :localTrainingId")
    suspend fun markTrainingFileDirty(localTrainingId: Long)

    @Query(
        """
        UPDATE sync_training_meta
        SET sourceFileDirty = 0,
            sourceFileSha256 = :sha256,
            sourceFileSizeBytes = :sizeBytes,
            sourceFileExtension = :extension
        WHERE localTrainingId = :localTrainingId
        """
    )
    suspend fun markTrainingFileSynced(
        localTrainingId: Long,
        sha256: String?,
        sizeBytes: Long?,
        extension: String?,
    )

    @Query("SELECT * FROM sync_outbox WHERE entityType = :entityType AND entityKey = :entityKey")
    suspend fun getOutbox(
        entityType: String,
        entityKey: String,
    ): SyncOutboxEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOutbox(entry: SyncOutboxEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOutboxList(entries: List<SyncOutboxEntity>)

    @Query("SELECT * FROM sync_outbox")
    suspend fun getAllOutbox(): List<SyncOutboxEntity>

    @Query("UPDATE sync_outbox SET version = version + 1, updatedAtMillis = :nowMillis WHERE id = :id")
    suspend fun bumpOutbox(
        id: Long,
        nowMillis: Long,
    )

    @Transaction
    suspend fun enqueueOutbox(
        entityType: String,
        entityKey: String,
        nowMillis: Long,
    ) {
        val existing = getOutbox(
            entityType = entityType,
            entityKey = entityKey,
        )
        if (existing == null) {
            insertOutbox(
                SyncOutboxEntity(
                    entityType = entityType,
                    entityKey = entityKey,
                    updatedAtMillis = nowMillis,
                )
            )
        } else {
            bumpOutbox(
                id = existing.id,
                nowMillis = nowMillis,
            )
        }
    }

    @Transaction
    suspend fun enqueueOutboxBatch(
        entries: List<Pair<String, String>>,
        nowMillis: Long,
    ) {
        val existing = getAllOutbox().associateBy { entry -> entry.entityType to entry.entityKey }
        val newEntries = mutableListOf<SyncOutboxEntity>()
        entries.distinct().forEach { (entityType, entityKey) ->
            existing[entityType to entityKey]?.let { current ->
                bumpOutbox(
                    id = current.id,
                    nowMillis = nowMillis,
                )
            } ?: run {
                newEntries += SyncOutboxEntity(
                    entityType = entityType,
                    entityKey = entityKey,
                    updatedAtMillis = nowMillis,
                )
            }
        }
        insertOutboxList(entries = newEntries)
    }

    @Query(
        """
        SELECT * FROM sync_outbox
        ORDER BY
            CASE entityType
                WHEN 'ATHLETE' THEN 0
                WHEN 'WEIGHT' THEN 1
                ELSE 2
            END,
            id
        """
    )
    suspend fun getOutboxEntries(): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun countOutbox(): Int

    @Query("DELETE FROM sync_outbox WHERE id = :id AND version = :version")
    suspend fun deleteOutboxVersion(
        id: Long,
        version: Long,
    )

    @Query("DELETE FROM sync_outbox WHERE id IN (:ids) AND version = :version")
    suspend fun deleteOutboxVersions(
        ids: List<Long>,
        version: Long,
    )

    @Query("DELETE FROM sync_outbox WHERE entityType = :entityType AND entityKey = :entityKey")
    suspend fun deleteOutbox(
        entityType: String,
        entityKey: String,
    )

    @Query("DELETE FROM sync_outbox WHERE entityType = 'WEIGHT' AND entityKey LIKE :athleteSyncId || '|%'")
    suspend fun deleteOutboxWeightForAthlete(athleteSyncId: String)

    @Transaction
    suspend fun completePush(
        entries: List<OutboxCompletion>,
        files: List<TrainingFileCompletion>,
    ) {
        entries.groupBy { entry -> entry.version }.forEach { (version, group) ->
            deleteOutboxVersions(
                ids = group.map { entry -> entry.id },
                version = version,
            )
        }
        if (files.isEmpty()) return
        val metaBySyncId = getAllTrainingMeta().associateBy { meta -> meta.syncId }
        val outboxKeys = getAllOutbox().map { entry -> entry.entityType to entry.entityKey }.toHashSet()
        files.forEach { file ->
            val meta = metaBySyncId[file.syncId] ?: return@forEach
            val hasNewerChange = (SyncLocalChanges.ENTITY_TRAINING to file.syncId) in outboxKeys
            if (!hasNewerChange) {
                markTrainingFileSynced(
                    localTrainingId = meta.localTrainingId,
                    sha256 = file.sha256,
                    sizeBytes = file.sizeBytes,
                    extension = file.extension,
                )
            }
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putTombstone(tombstone: SyncTombstoneEntity)

    @Query("SELECT * FROM sync_tombstone")
    suspend fun getAllTombstones(): List<SyncTombstoneEntity>

    @Query("SELECT COUNT(*) FROM sync_tombstone WHERE entityType = :entityType AND entityKey = :entityKey")
    suspend fun countTombstone(
        entityType: String,
        entityKey: String,
    ): Int

    @Query("DELETE FROM sync_tombstone")
    suspend fun deleteAllTombstones()

    @Query("SELECT value FROM sync_state WHERE `key` = :key LIMIT 1")
    suspend fun getState(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putState(state: SyncStateEntity)

    @Query("DELETE FROM sync_state")
    suspend fun deleteAllState()

    @Query("SELECT * FROM athlete_entity WHERE id = :localId LIMIT 1")
    suspend fun getAthlete(localId: Long): AthleteEntity?

    @Query(
        """
        SELECT a.* FROM athlete_entity a
        INNER JOIN sync_athlete_meta m ON a.id = m.localAthleteId
        WHERE m.syncId = :syncId
        LIMIT 1
        """
    )
    suspend fun getAthleteBySyncId(syncId: String): AthleteEntity?

    @Insert
    suspend fun insertAthlete(athlete: AthleteEntity): Long

    @Update
    suspend fun updateAthlete(athlete: AthleteEntity)

    @Query("SELECT * FROM table_training WHERE id = :localId LIMIT 1")
    suspend fun getTraining(localId: Long): TrainingEntity?

    @Query(
        """
        SELECT t.* FROM table_training t
        INNER JOIN sync_training_meta m ON t.id = m.localTrainingId
        WHERE m.syncId = :syncId
        LIMIT 1
        """
    )
    suspend fun getTrainingBySyncId(syncId: String): TrainingEntity?

    @Insert
    suspend fun insertTraining(training: TrainingEntity): Long

    @Update
    suspend fun updateTraining(training: TrainingEntity)

    @Query("UPDATE table_training SET sourceFileRelativePath = :relativePath WHERE id = :localTrainingId")
    suspend fun updateTrainingSourcePath(
        localTrainingId: Long,
        relativePath: String,
    )

    @Query("SELECT * FROM athlete_weight WHERE athleteId = :athleteId AND dateMillis = :dateMillis LIMIT 1")
    suspend fun getWeight(
        athleteId: Long,
        dateMillis: Long,
    ): AthleteWeightEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeight(weight: AthleteWeightEntity)

    @Query("SELECT * FROM table_training_athlete_piece WHERE trainingId = :trainingId ORDER BY athleteId, `order`")
    suspend fun getPiecesForTraining(trainingId: Long): List<TrainingAthletePieceEntity>

    @Query("DELETE FROM table_training_athlete_piece WHERE trainingId = :trainingId")
    suspend fun deletePiecesForTraining(trainingId: Long)

    @Insert
    suspend fun insertPieces(pieces: List<TrainingAthletePieceEntity>)

    @Query("SELECT * FROM athlete_weight WHERE athleteId = :athleteId ORDER BY dateMillis ASC")
    suspend fun getWeightsForAthlete(athleteId: Long): List<AthleteWeightEntity>

    @Query(
        """
        SELECT DISTINCT trainingId FROM table_training_athlete_piece
        WHERE athleteId IN (:athleteIds)
        """
    )
    suspend fun getTrainingIdsForAthletes(athleteIds: List<Long>): List<Long>

    @Query("SELECT sourceFileRelativePath FROM table_training WHERE sourceFileRelativePath IS NOT NULL")
    suspend fun getAllImportPaths(): List<String>

    @Transaction
    suspend fun applyPullBatch(
        athletes: List<AthleteForApply>,
        weights: List<WeightForApply>,
        trainings: List<TrainingForApply>,
    ) {
        val tombstoneKeys =
            getAllTombstones().map { tombstone -> tombstone.entityType to tombstone.entityKey }.toHashSet()
        val athleteMetaBySyncId = getAllAthleteMeta().associateBy { meta -> meta.syncId }.toMutableMap()
        val trainingMetaBySyncId = getAllTrainingMeta().associateBy { meta -> meta.syncId }.toMutableMap()
        val tombstonedAthleteIds = mutableSetOf<String>()
        athletes.forEach { athlete ->
            if ((SyncLocalChanges.ENTITY_ATHLETE to athlete.syncId) in tombstoneKeys) {
                tombstonedAthleteIds += athlete.syncId
                return@forEach
            }
            applyPullAthlete(
                athlete = athlete,
                metaBySyncId = athleteMetaBySyncId,
            )
        }
        weights.forEach { weight ->
            if (weight.athleteSyncId in tombstonedAthleteIds ||
                (SyncLocalChanges.ENTITY_ATHLETE to weight.athleteSyncId) in tombstoneKeys) {
                return@forEach
            }
            val weightKey = SyncLocalChanges.weightKey(
                athleteSyncId = weight.athleteSyncId,
                dateMillis = weight.dateMillis,
            )
            if ((SyncLocalChanges.ENTITY_WEIGHT to weightKey) in tombstoneKeys) {
                return@forEach
            }
            upsertWeight(
                AthleteWeightEntity(
                    athleteId = athleteMetaBySyncId[weight.athleteSyncId]?.localAthleteId ?: return@forEach,
                    dateMillis = weight.dateMillis,
                    weightTenths = weight.weightTenths,
                )
            )
        }
        trainings.forEach { training ->
            if ((SyncLocalChanges.ENTITY_TRAINING to training.syncId) in tombstoneKeys) {
                return@forEach
            }
            applyPullTraining(
                training = training,
                athleteMetaBySyncId = athleteMetaBySyncId,
                trainingMetaBySyncId = trainingMetaBySyncId,
                tombstoneKeys = tombstoneKeys,
            )
        }
    }

    @Query("DELETE FROM athlete_entity")
    suspend fun deleteAllAthletes()

    @Query("DELETE FROM table_training_athlete_piece")
    suspend fun deleteAllPieces()

    @Query("DELETE FROM table_training")
    suspend fun deleteAllTrainings()

    @Query("DELETE FROM athlete_personal_best")
    suspend fun deleteAllPersonalBests()

    @Query("DELETE FROM ${SavedTrainingFilterDao.TABLE_SAVED_TRAINING_FILTER}")
    suspend fun deleteAllSavedFilters()

    @Query("DELETE FROM sync_outbox")
    suspend fun deleteAllOutbox()

    @Query("DELETE FROM sync_athlete_meta")
    suspend fun deleteAllAthleteMeta()

    @Query("DELETE FROM sync_training_meta")
    suspend fun deleteAllTrainingMeta()

    @Transaction
    suspend fun clearAllAccountData() {
        deleteAllOutbox()
        deleteAllTombstones()
        deleteAllState()
        deleteAllPieces()
        deleteAllTrainings()
        deleteAllPersonalBests()
        deleteAllSavedFilters()
        deleteAllAthletes()
        deleteAllTrainingMeta()
        deleteAllAthleteMeta()
    }

    private suspend fun applyPullAthlete(
        athlete: AthleteForApply,
        metaBySyncId: MutableMap<String, SyncAthleteMetaEntity>,
    ) {
        val meta = metaBySyncId[athlete.syncId]
        if (meta == null) {
            val newId = insertAthlete(
                AthleteEntity(
                    name = athlete.name,
                    dateOfBirth = athlete.dateOfBirthMillis,
                    isMale = athlete.isMale,
                    speedCoachSerial = athlete.speedCoachSerial,
                )
            )
            val newMeta = SyncAthleteMetaEntity(
                localAthleteId = newId,
                syncId = athlete.syncId,
                ownerAccountId = athlete.ownerAccountId,
            )
            insertAthleteMeta(newMeta)
            metaBySyncId[athlete.syncId] = newMeta
            return
        }
        val existing = getAthlete(meta.localAthleteId)
        if (existing == null) {
            val newId = insertAthlete(
                AthleteEntity(
                    name = athlete.name,
                    dateOfBirth = athlete.dateOfBirthMillis,
                    isMale = athlete.isMale,
                    speedCoachSerial = athlete.speedCoachSerial,
                )
            )
            deleteAthleteMeta(localAthleteId = meta.localAthleteId)
            val newMeta = SyncAthleteMetaEntity(
                localAthleteId = newId,
                syncId = athlete.syncId,
                ownerAccountId = athlete.ownerAccountId,
            )
            insertAthleteMeta(newMeta)
            metaBySyncId[athlete.syncId] = newMeta
            return
        }
        updateAthlete(
            existing.copy(
                name = athlete.name,
                dateOfBirth = athlete.dateOfBirthMillis,
                isMale = athlete.isMale,
                speedCoachSerial = athlete.speedCoachSerial,
            )
        )
        if (meta.ownerAccountId != athlete.ownerAccountId) {
            updateAthleteOwner(meta.localAthleteId, athlete.ownerAccountId)
            metaBySyncId[athlete.syncId] = meta.copy(ownerAccountId = athlete.ownerAccountId)
        }
    }

    private suspend fun applyPullTraining(
        training: TrainingForApply,
        athleteMetaBySyncId: Map<String, SyncAthleteMetaEntity>,
        trainingMetaBySyncId: MutableMap<String, SyncTrainingMetaEntity>,
        tombstoneKeys: Set<Pair<String, String>>,
    ) {
        val meta = trainingMetaBySyncId[training.syncId]
        val localTrainingId = if (meta == null) {
            val newId = insertTraining(
                TrainingEntity(
                    dateMillis = training.dateMillis,
                    type = training.type,
                )
            )
            val newMeta = SyncTrainingMetaEntity(
                localTrainingId = newId,
                syncId = training.syncId,
                ownerAccountId = training.ownerAccountId,
                sourceFileSha256 = training.sourceFileSha256,
                sourceFileSizeBytes = training.sourceFileSizeBytes,
                sourceFileExtension = training.sourceFileExtension,
                sourceFileDirty = false,
            )
            insertTrainingMeta(newMeta)
            trainingMetaBySyncId[training.syncId] = newMeta
            newId
        } else {
            val existing = getTraining(meta.localTrainingId)
            if (existing == null) {
                val newId = insertTraining(
                    TrainingEntity(
                        dateMillis = training.dateMillis,
                        type = training.type,
                    )
                )
                deleteTrainingMeta(localTrainingId = meta.localTrainingId)
                val newMeta = SyncTrainingMetaEntity(
                    localTrainingId = newId,
                    syncId = training.syncId,
                    ownerAccountId = training.ownerAccountId,
                    sourceFileSha256 = training.sourceFileSha256,
                    sourceFileSizeBytes = training.sourceFileSizeBytes,
                    sourceFileExtension = training.sourceFileExtension,
                    sourceFileDirty = false,
                )
                insertTrainingMeta(newMeta)
                trainingMetaBySyncId[training.syncId] = newMeta
                newId
            } else {
                updateTraining(
                    existing.copy(
                        dateMillis = training.dateMillis,
                        type = training.type,
                    )
                )
                var updatedMeta = meta
                if (meta.ownerAccountId != training.ownerAccountId) {
                    updateTrainingOwner(meta.localTrainingId, training.ownerAccountId)
                    updatedMeta = updatedMeta.copy(ownerAccountId = training.ownerAccountId)
                }
                if (!meta.sourceFileDirty) {
                    markTrainingFileSynced(
                        localTrainingId = meta.localTrainingId,
                        sha256 = training.sourceFileSha256,
                        sizeBytes = training.sourceFileSizeBytes,
                        extension = training.sourceFileExtension,
                    )
                    updatedMeta = updatedMeta.copy(
                        sourceFileSha256 = training.sourceFileSha256,
                        sourceFileSizeBytes = training.sourceFileSizeBytes,
                        sourceFileExtension = training.sourceFileExtension,
                    )
                }
                trainingMetaBySyncId[training.syncId] = updatedMeta
                meta.localTrainingId
            }
        }
        val resolvedPieces = training.pieces.mapNotNull { piece ->
            if ((SyncLocalChanges.ENTITY_ATHLETE to piece.athleteSyncId) in tombstoneKeys) {
                return@mapNotNull null
            }
            TrainingAthletePieceEntity(
                trainingId = localTrainingId,
                athleteId = athleteMetaBySyncId[piece.athleteSyncId]?.localAthleteId ?: return@mapNotNull null,
                order = piece.order,
                distanceMeters = piece.distanceMeters,
                timeMillis = piece.timeMillis,
                strokeRate = piece.strokeRate,
                averageHeartRate = piece.averageHeartRate,
                maxHeartRate = piece.maxHeartRate,
                recoveryHeartRate = piece.recoveryHeartRate,
                lactate = piece.lactate,
                sourceFileIndex = piece.sourceFileIndex,
                sourceIntervalIndex = piece.sourceIntervalIndex,
            )
        }
        deletePiecesForTraining(localTrainingId)
        if (resolvedPieces.isNotEmpty()) {
            insertPieces(resolvedPieces)
        }
    }
}