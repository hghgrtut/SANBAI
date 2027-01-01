package by.rowing.sanbaiteam.core.data.local.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.core.util.newUuid
import by.rowing.sanbaiteam.core.util.nowInMillis

@AllowDetektPublic
class SyncLocalChanges(
    private val syncDao: SyncDao,
    private val notifier: SyncChangeNotifier = SyncChangeNotifier.NoOp,
    private val currentAccount: CurrentAccountProvider = CurrentAccountProvider.None,
) {

    suspend fun onAthleteCreated(localAthleteId: Long) {
        val meta = ensureAthleteMeta(localAthleteId)
        syncDao.enqueueOutbox(
            entityType = ENTITY_ATHLETE,
            entityKey = meta.syncId,
            nowMillis = nowInMillis(),
        )
        notifier.onLocalDataChanged()
    }

    suspend fun onAthleteUpdated(localAthleteId: Long) {
        onAthleteCreated(localAthleteId)
    }

    suspend fun onAthletesDeleted(localAthleteIds: List<Long>) {
        if (localAthleteIds.isEmpty()) return
        val now = nowInMillis()
        localAthleteIds.forEach { localId ->
            val meta = syncDao.getAthleteMeta(localId) ?: return@forEach
            syncDao.putTombstone(
                SyncTombstoneEntity(
                    entityType = ENTITY_ATHLETE,
                    entityKey = meta.syncId,
                    deletedAtMillis = now,
                )
            )
            syncDao.deleteOutbox(ENTITY_ATHLETE, meta.syncId)
            syncDao.deleteOutboxWeightForAthlete(meta.syncId)
        }
        syncDao.getTrainingIdsForAthletes(localAthleteIds).forEach { trainingId ->
            syncDao.getTrainingMeta(trainingId)?.let { trainingMeta ->
                syncDao.putTombstone(
                    SyncTombstoneEntity(
                        entityType = ENTITY_TRAINING,
                        entityKey = trainingMeta.syncId,
                        deletedAtMillis = now,
                    )
                )
                syncDao.deleteOutbox(ENTITY_TRAINING, trainingMeta.syncId)
            }
        }
        notifier.onLocalDataChanged()
    }

    suspend fun onWeightSaved(
        localAthleteId: Long,
        dateMillis: Long,
    ) {
        val meta = ensureAthleteMeta(localAthleteId)
        syncDao.enqueueOutbox(
            entityType = ENTITY_WEIGHT,
            entityKey = weightKey(
                athleteSyncId = meta.syncId,
                dateMillis = dateMillis
            ),
            nowMillis = nowInMillis(),
        )
        notifier.onLocalDataChanged()
    }

    suspend fun onWeightsSaved(
        localAthleteId: Long,
        dateMillisList: List<Long>,
    ) {
        val meta = ensureAthleteMeta(localAthleteId)
        syncDao.enqueueOutboxBatch(
            entries = dateMillisList.map { dateMillis ->
                ENTITY_WEIGHT to weightKey(meta.syncId, dateMillis)
            },
            nowMillis = nowInMillis(),
        )
        notifier.onLocalDataChanged()
    }

    suspend fun onWeightDeleted(
        localAthleteId: Long,
        dateMillis: Long,
    ) {
        val meta = syncDao.getAthleteMeta(localAthleteId) ?: return
        val key = weightKey(meta.syncId, dateMillis)
        syncDao.putTombstone(
            SyncTombstoneEntity(
                entityType = ENTITY_WEIGHT,
                entityKey = key,
                deletedAtMillis = nowInMillis(),
            )
        )
        syncDao.deleteOutbox(ENTITY_WEIGHT, key)
        notifier.onLocalDataChanged()
    }

    suspend fun onTrainingCreated(localTrainingId: Long) {
        val meta = ensureTrainingMeta(localTrainingId)
        syncDao.enqueueOutbox(
            entityType = ENTITY_TRAINING,
            entityKey = meta.syncId,
            nowMillis = nowInMillis(),
        )
        notifier.onLocalDataChanged()
    }

    suspend fun onTrainingUpdated(localTrainingId: Long) {
        onTrainingCreated(localTrainingId)
    }

    suspend fun onTrainingImportMetadataUpdated(localTrainingId: Long) {
        val meta = ensureTrainingMeta(localTrainingId)
        syncDao.markTrainingFileDirty(localTrainingId)
        syncDao.enqueueOutbox(
            entityType = ENTITY_TRAINING,
            entityKey = meta.syncId,
            nowMillis = nowInMillis(),
        )
        notifier.onLocalDataChanged()
    }

    suspend fun onTrainingDeleted(localTrainingIds: List<Long>) {
        if (localTrainingIds.isEmpty()) return
        val now = nowInMillis()
        localTrainingIds.forEach { localId ->
            val meta = syncDao.getTrainingMeta(localId) ?: return@forEach
            syncDao.putTombstone(
                SyncTombstoneEntity(
                    entityType = ENTITY_TRAINING,
                    entityKey = meta.syncId,
                    deletedAtMillis = now,
                )
            )
            syncDao.deleteOutbox(ENTITY_TRAINING, meta.syncId)
        }
        notifier.onLocalDataChanged()
    }

    private suspend fun ensureAthleteMeta(localAthleteId: Long): SyncAthleteMetaEntity {
        syncDao.getAthleteMeta(localAthleteId)?.let { return it }
        syncDao.insertAthleteMeta(
            SyncAthleteMetaEntity(
                localAthleteId = localAthleteId,
                syncId = newUuid(),
                ownerAccountId = currentAccount.currentUserId,
            )
        )
        return syncDao.getAthleteMeta(localAthleteId)
            ?: error("Athlete meta was not created")
    }

    private suspend fun ensureTrainingMeta(localTrainingId: Long): SyncTrainingMetaEntity {
        syncDao.getTrainingMeta(localTrainingId)?.let { return it }
        syncDao.insertTrainingMeta(
            SyncTrainingMetaEntity(
                localTrainingId = localTrainingId,
                syncId = newUuid(),
                ownerAccountId = currentAccount.currentUserId,
            )
        )
        return syncDao.getTrainingMeta(localTrainingId)
            ?: error("Training meta was not created")
    }

    companion object {

        const val ENTITY_ATHLETE = "ATHLETE"
        const val ENTITY_WEIGHT = "WEIGHT"
        const val ENTITY_TRAINING = "TRAINING"

        fun weightKey(
            athleteSyncId: String,
            dateMillis: Long,
        ): String = "$athleteSyncId|$dateMillis"
    }
}