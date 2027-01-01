package by.rowing.sanbaiteam.data.sync

import by.rowing.sanbaiteam.core.data.local.sync.AthleteForApply
import by.rowing.sanbaiteam.core.data.local.sync.OutboxCompletion
import by.rowing.sanbaiteam.core.data.local.sync.PieceForApply
import by.rowing.sanbaiteam.core.data.local.sync.SyncDao
import by.rowing.sanbaiteam.core.data.local.sync.SyncLocalChanges
import by.rowing.sanbaiteam.core.data.local.sync.SyncOutboxEntity
import by.rowing.sanbaiteam.core.data.local.sync.SyncStateEntity
import by.rowing.sanbaiteam.core.data.local.sync.SyncTrainingMetaEntity
import by.rowing.sanbaiteam.core.data.local.sync.TrainingFileCompletion
import by.rowing.sanbaiteam.core.data.local.sync.TrainingForApply
import by.rowing.sanbaiteam.core.data.local.sync.WeightForApply
import by.rowing.sanbaiteam.core.util.TimeUtils
import by.rowing.sanbaiteam.sync.api.sync.dto.AthleteDto
import by.rowing.sanbaiteam.sync.api.sync.dto.PieceDto
import by.rowing.sanbaiteam.sync.api.sync.dto.SyncPullResponse
import by.rowing.sanbaiteam.sync.api.sync.dto.TrainingDto
import by.rowing.sanbaiteam.sync.api.sync.dto.WeightDto
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.data.trainingimport.FIT_FILE_EXTENSION
import by.rowing.sanbaiteam.training.data.trainingimport.TrainingImportSource
import by.rowing.sanbaiteam.training.data.trainingimport.TrainingImportStorage
import by.rowing.sanbaiteam.training.data.trainingimport.normalizeTrainingFileExtension
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class SyncEngine(
    private val gateway: SyncGateway,
    private val sessionStore: SessionStore,
    private val syncDao: SyncDao,
    private val importStorage: TrainingImportStorage,
) {

    private val mutex = Mutex()

    /**
     * Возвращает `null` при успехе либо вид ошибки, при которой данные остались неотправленными
     * (например, слишком большой файл или недоступный файл при скачивании).
     */
    suspend fun sync(): SyncErrorKind? = mutex.withLock {
        val session = sessionStore.requireSession()
        val pushError = pushAll(session = session)
        pullAll(session = session)
        val filesDownloaded = downloadMissingFiles(session = session)
        when {
            pushError != null -> pushError
            !filesDownloaded -> SyncErrorKind.FILE_UNAVAILABLE
            else -> null
        }
    }

    private suspend fun pushAll(session: SyncSession): SyncErrorKind? {
        var iterations = 0
        var skippedKind: SyncErrorKind? = null
        while (iterations < MAX_PUSH_ITERATIONS) {
            iterations++
            val entries = syncDao.getOutboxEntries()
            if (entries.isEmpty()) return skippedKind
            val built = buildPushItems(
                entries = entries,
                ownerId = session.userId,
            )
            built.stale.forEach { entry -> syncDao.deleteOutboxVersion(
                id = entry.id,
                version = entry.version,
            ) }
            if (built.items.isEmpty()) {
                continue
            }
            val batch = PushBatchPlanner.plan(items = built.items)
            if (skippedKind == null) {
                skippedKind = batch.skipped.firstOrNull()?.oversizedKind()
            }
            if (batch.selected.isEmpty()) {
                return skippedKind
            }
            val materialized = batch.selected.map { item -> materializePushItem(item = item) }
            retryRateLimit {
                gateway.push(
                    token = session.token,
                    request = PushBatchPlanner.buildRequest(items = materialized),
                )
            }
            syncDao.completePush(
                entries = materialized.map { item ->
                    OutboxCompletion(
                        id = item.outboxId,
                        version = item.outboxVersion,
                    )
                },
                files = materialized.mapNotNull { item -> item.fileCompletion },
            )
        }
        throw SyncException(kind = SyncErrorKind.SERVER_ERROR)
    }

    private suspend fun buildPushItems(
        entries: List<SyncOutboxEntity>,
        ownerId: String,
    ): BuiltPushItems {
        val items = mutableListOf<PushItem>()
        val stale = mutableListOf<SyncOutboxEntity>()
        entries.forEach { entry ->
            val item = when (entry.entityType) {
                SyncLocalChanges.ENTITY_ATHLETE -> buildAthleteItem(
                    entry = entry,
                    ownerId = ownerId,
                )
                SyncLocalChanges.ENTITY_WEIGHT -> buildWeightItem(
                    entry = entry,
                    ownerId = ownerId,
                )
                SyncLocalChanges.ENTITY_TRAINING -> buildTrainingItem(
                    entry = entry,
                    ownerId = ownerId,
                )
                else -> null
            }
            if (item == null) stale += entry else items += item
        }
        return BuiltPushItems(
            items = items,
            stale = stale,
        )
    }

    private suspend fun buildAthleteItem(
        entry: SyncOutboxEntity,
        ownerId: String,
    ): PushItem? {
        val meta = syncDao.getAthleteMetaBySyncId(syncId = entry.entityKey) ?: return null
        if (meta.ownerAccountId != null && meta.ownerAccountId != ownerId) return null
        val athlete = syncDao.getAthlete(localId = meta.localAthleteId) ?: return null
        return PushItem(
            outboxId = entry.id,
            outboxVersion = entry.version,
            athlete = AthleteDto(
                id = meta.syncId,
                name = athlete.name,
                dateOfBirthMillis = athlete.dateOfBirth,
                isMale = athlete.isMale,
                speedCoachSerial = athlete.speedCoachSerial,
            ),
        )
    }

    private suspend fun buildWeightItem(
        entry: SyncOutboxEntity,
        ownerId: String,
    ): PushItem? {
        val separator = entry.entityKey.lastIndexOf('|')
        if (separator <= 0) return null
        val athleteSyncId = entry.entityKey.substring(0, separator)
        val dateMillis = entry.entityKey.substring(separator + 1).toLongOrNull() ?: return null
        val athleteMeta = syncDao.getAthleteMetaBySyncId(syncId = athleteSyncId) ?: return null
        if (athleteMeta.ownerAccountId != null && athleteMeta.ownerAccountId != ownerId) return null
        val weight = syncDao.getWeight(
            athleteId = athleteMeta.localAthleteId,
            dateMillis = dateMillis,
        ) ?: return null
        return PushItem(
            outboxId = entry.id,
            outboxVersion = entry.version,
            weight = WeightDto(
                athleteId = athleteSyncId,
                dateMillis = weight.dateMillis,
                weightTenths = weight.weightTenths,
            ),
        )
    }

    private suspend fun buildTrainingItem(
        entry: SyncOutboxEntity,
        ownerId: String,
    ): PushItem? {
        val meta = syncDao.getTrainingMetaBySyncId(syncId = entry.entityKey) ?: return null
        if (meta.ownerAccountId != null && meta.ownerAccountId != ownerId) return null
        val training = syncDao.getTraining(localId = meta.localTrainingId) ?: return null
        val payload = buildTrainingPayload(
            meta = meta,
            training = training,
        )
        return PushItem(
            outboxId = entry.id,
            outboxVersion = entry.version,
            training = payload.dto,
            fileCompletion = payload.fileCompletion,
            pendingFile = payload.pendingFile,
        )
    }

    private suspend fun buildTrainingPayload(
        meta: SyncTrainingMetaEntity,
        training: TrainingEntity,
    ): TrainingPushPayload {
        val pieces = syncDao.getPiecesForTraining(trainingId = training.id).mapNotNull { piece ->
            val athleteSyncId = syncDao.getAthleteMeta(localAthleteId = piece.athleteId)?.syncId
                ?: return@mapNotNull null
            PieceDto(
                athleteId = athleteSyncId,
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
        val path = training.sourceFileRelativePath
        val extension = normalizeTrainingFileExtension(path?.substringAfterLast('.', "")) ?: meta.sourceFileExtension
        val shouldSendFile = meta.sourceFileDirty || (path != null && meta.sourceFileSha256 == null)
        if (!shouldSendFile) {
            return TrainingPushPayload(
                dto = TrainingDto(
                    id = meta.syncId,
                    dateMillis = training.dateMillis,
                    type = training.type.name,
                    pieces = pieces,
                    sourceFileExtension = extension,
                    sourceFileSha256 = meta.sourceFileSha256,
                    sourceFileSizeBytes = meta.sourceFileSizeBytes,
                ),
            )
        }
        val fallbackExtension = meta.sourceFileExtension ?: extension
        val fileSize = path?.let { relativePath -> importStorage.importFileSize(relativePath = relativePath) }
        if (path == null || fileSize == null) {
            return TrainingPushPayload(
                dto = TrainingDto(
                    id = meta.syncId,
                    dateMillis = training.dateMillis,
                    type = training.type.name,
                    pieces = pieces,
                    sourceFileExtension = fallbackExtension,
                    sourceFileSha256 = meta.sourceFileSha256,
                    sourceFileSizeBytes = meta.sourceFileSizeBytes,
                ),
                fileCompletion = TrainingFileCompletion(
                    syncId = meta.syncId,
                    sha256 = meta.sourceFileSha256,
                    sizeBytes = meta.sourceFileSizeBytes,
                    extension = fallbackExtension,
                ),
            )
        }
        val resolvedExtension = extension ?: FIT_FILE_EXTENSION
        return TrainingPushPayload(
            dto = TrainingDto(
                id = meta.syncId,
                dateMillis = training.dateMillis,
                type = training.type.name,
                pieces = pieces,
                sourceFileExtension = resolvedExtension,
                sourceFileSha256 = meta.sourceFileSha256,
                sourceFileSizeBytes = fileSize,
            ),
            pendingFile = PendingPushFile(
                relativePath = path,
                extension = resolvedExtension,
                fallbackExtension = fallbackExtension,
                fallbackSha256 = meta.sourceFileSha256,
                fallbackSizeBytes = meta.sourceFileSizeBytes,
                sizeBytes = fileSize,
            ),
        )
    }

    private fun materializePushItem(item: PushItem): PushItem {
        val pending = item.pendingFile ?: return item
        val training = item.training ?: return item
        importStorage.readImportFile(relativePath = pending.relativePath)?.let { bytes ->
            val sha256 = sha256Hex(input = bytes)
            return item.copy(
                training = training.copy(
                    sourceFileExtension = pending.extension,
                    sourceFileBase64 = encodeBase64(bytes = bytes),
                    sourceFileSha256 = sha256,
                    sourceFileSizeBytes = bytes.size.toLong(),
                ),
                pendingFile = null,
                fileCompletion = TrainingFileCompletion(
                    syncId = training.id,
                    sha256 = sha256,
                    sizeBytes = bytes.size.toLong(),
                    extension = pending.extension,
                ),
            )
        }
        val preservedExtension = pending.fallbackExtension ?: pending.extension
        return item.copy(
            training = training.copy(
                sourceFileExtension = preservedExtension,
                sourceFileBase64 = null,
                sourceFileSha256 = pending.fallbackSha256,
                sourceFileSizeBytes = pending.fallbackSizeBytes,
            ),
            pendingFile = null,
            fileCompletion = TrainingFileCompletion(
                syncId = training.id,
                sha256 = pending.fallbackSha256,
                sizeBytes = pending.fallbackSizeBytes,
                extension = preservedExtension,
            ),
        )
    }

    private suspend fun pullAll(session: SyncSession) {
        val revisionKey = "revision_${session.serverUrl}_${session.userId}"
        var iterations = 0
        while (iterations < MAX_PULL_ITERATIONS) {
            iterations++
            val since = syncDao.getState(key = revisionKey)?.toLongOrNull() ?: 0L
            val response = retryRateLimit {
                gateway.pull(
                    token = session.token,
                    since = since,
                )
            }
            applyPullResponse(response = response)
            syncDao.putState(state = SyncStateEntity(
                key = revisionKey,
                value = response.revision.toString(),
            ))
            val isUnchangedRevision = response.revision <= since
            val hasNoRows = response.athletes.isEmpty() && response.weights.isEmpty() && response.trainings.isEmpty()
            if (isUnchangedRevision || hasNoRows) return
        }
        // Лимит итераций исчерпан, а на сервере ещё есть изменения: курсор сохранён,
        // следующая синхронизация продолжит с него, но пользователь должен увидеть ошибку.
        throw SyncException(kind = SyncErrorKind.SERVER_ERROR)
    }

    private suspend fun applyPullResponse(response: SyncPullResponse) {
        val athletes = response.athletes.map { dto ->
            AthleteForApply(
                syncId = dto.id.lowercase(),
                ownerAccountId = dto.ownerAccountId,
                name = dto.name,
                dateOfBirthMillis = dto.dateOfBirthMillis,
                isMale = dto.isMale,
                speedCoachSerial = dto.speedCoachSerial,
            )
        }
        val weights = response.weights.map { dto ->
            WeightForApply(
                athleteSyncId = dto.athleteId.lowercase(),
                dateMillis = TimeUtils.noonOfDay(timeInMillis = dto.dateMillis),
                weightTenths = dto.weightTenths,
            )
        }
        val trainings = response.trainings.map { dto ->
            val type = runCatching { TrainingPieceType.valueOf(dto.type) }.getOrNull()
                ?: throw SyncException(kind = SyncErrorKind.SERVER_ERROR)
            TrainingForApply(
                syncId = dto.id.lowercase(),
                ownerAccountId = dto.ownerAccountId,
                dateMillis = dto.dateMillis,
                type = type,
                pieces = dto.pieces.map { piece ->
                    PieceForApply(
                        athleteSyncId = piece.athleteId.lowercase(),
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
                },
                sourceFileExtension = normalizeTrainingFileExtension(dto.sourceFileExtension),
                sourceFileSha256 = dto.sourceFileSha256,
                sourceFileSizeBytes = dto.sourceFileSizeBytes,
            )
        }
        syncDao.applyPullBatch(
            athletes = athletes,
            weights = weights,
            trainings = trainings,
        )
    }

    private suspend fun downloadMissingFiles(session: SyncSession): Boolean {
        var allDownloaded = true
        val metas = syncDao.getAllTrainingMeta()
        for (meta in metas) {
            val expectedSha = meta.sourceFileSha256 ?: continue
            val training = syncDao.getTraining(localId = meta.localTrainingId) ?: continue
            val existingPath = training.sourceFileRelativePath
            val isExistingValid = isExistingFileValid(
                relativePath = existingPath ?: continue,
                expectedSha = expectedSha,
                expectedSize = meta.sourceFileSizeBytes,
            )
            if (isExistingValid) {
                continue
            }
            val downloaded = downloadFile(
                session = session,
                meta = meta,
                existingPath = existingPath,
            )
            if (!downloaded) {
                allDownloaded = false
            }
        }
        return allDownloaded
    }

    private fun isExistingFileValid(
        relativePath: String,
        expectedSha: String,
        expectedSize: Long?,
    ): Boolean {
        val fileSize = importStorage.importFileSize(relativePath = relativePath) ?: return false
        if (expectedSize != null) {
            return fileSize == expectedSize
        }
        val bytes = importStorage.readImportFile(relativePath = relativePath) ?: return false
        return sha256Hex(input = bytes) == expectedSha
    }

    private suspend fun downloadFile(
        session: SyncSession,
        meta: SyncTrainingMetaEntity,
        existingPath: String?,
    ): Boolean {
        val bytes = try {
            gateway.downloadFile(
                token = session.token,
                trainingId = meta.syncId,
            )
        } catch (_: Throwable) {
            return false
        }
        val expectedSha = meta.sourceFileSha256
        if (expectedSha != null && sha256Hex(bytes) != expectedSha) return false
        val expectedSize = meta.sourceFileSizeBytes
        if (expectedSize != null && bytes.size.toLong() != expectedSize) return false
        val extension = normalizeTrainingFileExtension(meta.sourceFileExtension) ?: FIT_FILE_EXTENSION
        val newPath = importStorage.saveImportFile(
            trainingId = meta.localTrainingId,
            source = sourceForExtension(extension = extension),
            serial = null,
            fileExtension = extension,
            bytes = bytes,
        )
        if (existingPath != null && existingPath != newPath) {
            runCatching { importStorage.deleteImportFile(relativePath = existingPath) }
        }
        syncDao.updateTrainingSourcePath(
            localTrainingId = meta.localTrainingId,
            relativePath = newPath,
        )
        return true
    }

    private suspend fun <T> retryRateLimit(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (error: SyncException) {
                if (error.kind != SyncErrorKind.TOO_MANY_REQUESTS || attempt >= MAX_RATE_LIMIT_RETRIES) throw error
                attempt++
                delay(RATE_LIMIT_BACKOFF_MILLIS * attempt)
            }
        }
    }

    private fun sourceForExtension(extension: String): TrainingImportSource = when (extension) {
        "fit" -> TrainingImportSource.CONCEPT2_FIT
        "csv" -> TrainingImportSource.RP3_CSV
        else -> TrainingImportSource.SPEED_COACH
    }

    companion object {

        private const val MAX_PUSH_ITERATIONS = 10_000
        private const val MAX_PULL_ITERATIONS = 100
        private const val MAX_RATE_LIMIT_RETRIES = 2
        private const val RATE_LIMIT_BACKOFF_MILLIS = 1_000L

        fun lastSyncKey(
            serverUrl: String,
            userId: String,
        ): String = "last_sync_${serverUrl}_$userId"
    }

    private data class BuiltPushItems(
        val items: List<PushItem>,
        val stale: List<SyncOutboxEntity>,
    )

    private data class TrainingPushPayload(
        val dto: TrainingDto,
        val fileCompletion: TrainingFileCompletion? = null,
        val pendingFile: PendingPushFile? = null,
    )
}