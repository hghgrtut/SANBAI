package by.rowing.sanbaiteam.training.data.repository

import by.rowing.sanbaiteam.athlete.data.entity.AthletePersonalBestEntity
import by.rowing.sanbaiteam.athlete.data.repository.AthletesRepository
import by.rowing.sanbaiteam.core.data.local.sync.CurrentAccountProvider
import by.rowing.sanbaiteam.core.data.local.sync.ReadOnlyDataException
import by.rowing.sanbaiteam.core.data.local.sync.SyncDao
import by.rowing.sanbaiteam.core.data.local.sync.SyncLocalChanges
import by.rowing.sanbaiteam.core.util.PersonalBestPercent
import by.rowing.sanbaiteam.core.util.RowingTimeFormat
import by.rowing.sanbaiteam.core.util.TimeUtils
import by.rowing.sanbaiteam.core.util.formatTenths
import by.rowing.sanbaiteam.core.util.roundToTenths
import by.rowing.sanbaiteam.settings.data.repository.WorkDisplaySettingsRepository
import by.rowing.sanbaiteam.training.data.chart.TrainingChartReader
import by.rowing.sanbaiteam.training.data.chart.TrainingPower
import by.rowing.sanbaiteam.training.data.comparison.PieceDurationKey
import by.rowing.sanbaiteam.training.data.comparison.TrainingComparisonCalculator
import by.rowing.sanbaiteam.training.data.comparison.TrainingPieceMatcher
import by.rowing.sanbaiteam.training.data.entity.TrainingAthletePieceEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.data.entity.TrainingWorkDisplayMode
import by.rowing.sanbaiteam.training.data.local.TrainingDao
import by.rowing.sanbaiteam.training.data.models.chart.TrainingChartResult
import by.rowing.sanbaiteam.training.data.models.chart.TrainingPieceChartData
import by.rowing.sanbaiteam.training.data.models.comparison.ComparablePiece
import by.rowing.sanbaiteam.training.data.trainingimport.TrainingImportStorage
import by.rowing.sanbaiteam.training.presentation.detail.models.TrainingDetailPiece
import by.rowing.sanbaiteam.training.presentation.detail.models.TrainingDetailState
import by.rowing.sanbaiteam.training.presentation.list.models.ListTrainingPieceItem
import by.rowing.sanbaiteam.training.presentation.list.models.ListTrainingStateItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class TrainingRepository(
    private val dao: TrainingDao,
    private val athletesRepository: AthletesRepository,
    private val importStorage: TrainingImportStorage,
    private val chartReader: TrainingChartReader,
    private val workDisplaySettingsRepository: WorkDisplaySettingsRepository,
    private val syncDao: SyncDao? = null,
    private val syncLocalChanges: SyncLocalChanges? = null,
    private val currentAccount: CurrentAccountProvider = CurrentAccountProvider.None,
) {

    suspend fun saveTraining(
        dateMillis: Long,
        type: TrainingPieceType,
        pieces: List<TrainingAthletePieceEntity>,
    ): Long {
        val athleteIds = pieces.map { it.athleteId }.distinct()
        if (!areAthletesWritable(athleteIds)) {
            throw ReadOnlyDataException("Cannot create training with read-only athlete")
        }
        val trainingId = dao.saveTrainingWithPieces(
            training = TrainingEntity(
                dateMillis = dateMillis,
                type = type,
            ),
            pieces = pieces
        )
        syncLocalChanges?.onTrainingCreated(localTrainingId = trainingId)
        return trainingId
    }

    suspend fun updateTrainingImportMetadata(
        trainingId: Long,
        relativePath: String?,
    ) {
        if (isTrainingWritable(trainingId)) {
            dao.updateImportMetadata(
                trainingId = trainingId,
                relativePath = relativePath,
            )
            syncLocalChanges?.onTrainingImportMetadataUpdated(localTrainingId = trainingId)
        }
    }

    suspend fun deleteTrainings(trainingIds: List<Long>): Int = withContext(Dispatchers.Default) {
        val writableIds = filterWritableTrainingIds(trainingIds).ifEmpty { return@withContext 0 }
        dao.getImportPathsByIds(writableIds).forEach { relativePath ->
            runCatching { importStorage.deleteImportFile(relativePath) }
        }
        syncLocalChanges?.onTrainingDeleted(localTrainingIds = writableIds)
        dao.deleteTrainingsWithPieces(writableIds)
    }

    suspend fun countTrainingsForAthletes(athleteIds: List<Long>): Int = withContext(Dispatchers.Default) {
        dao.countTrainingsForAthletes(athleteIds)
    }

    suspend fun deleteTrainingsForAthletes(athleteIds: List<Long>): Int = withContext(Dispatchers.Default) {
        deleteTrainings(dao.getTrainingIdsForAthletes(athleteIds))
    }

    fun observeTrainingsList(): Flow<List<ListTrainingStateItem>> = combine(
        dao.observeAllTrainingEntities(),
        workDisplaySettingsRepository.modes,
        syncDao?.observeTrainingOwners() ?: flowOf(emptyList()),
        currentAccount.userIdFlow,
    ) { trainings, modes, owners, userId ->
        ListObservation(
            trainings = trainings,
            modes = modes,
            ownerByTrainingId = owners.associate { owner -> owner.localId to owner.ownerAccountId },
            userId = userId,
        )
    }
        .conflate()
        .map { observation ->
            toListItems(
                trainings = observation.trainings,
                modes = observation.modes,
                ownerByTrainingId = observation.ownerByTrainingId,
                userId = observation.userId,
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun getComparisonCandidates(trainingId: Long): List<ListTrainingStateItem> =
        withContext(Dispatchers.Default) {
            val baseType = dao.getTrainingById(trainingId)?.type ?: return@withContext emptyList()
            toListItems(
                trainings = dao.getAllTrainingEntities().filter { training ->
                    training.type == baseType && training.id != trainingId
                },
                modes = workDisplaySettingsRepository.modes.first(),
                ownerByTrainingId = syncDao?.getAllTrainingOwners().orEmpty().associate { owner ->
                    owner.localId to owner.ownerAccountId
                },
                userId = currentAccount.currentUserId,
            )
        }

    suspend fun getTrainingDetail(
        trainingId: Long,
        comparedTrainingIds: List<Long> = emptyList(),
    ): TrainingDetailState = withContext(Dispatchers.Default) {
        val training = dao.getTrainingById(trainingId) ?: return@withContext TrainingDetailState(
            isLoading = false,
            notFound = true
        )

        val pieces = dao.getPiecesForTraining(trainingId)
        val baseAthleteIds = pieces.map { it.athleteId }.distinct()
        val comparedSources = loadComparedSources(
            base = training,
            comparedTrainingIds = comparedTrainingIds,
        )

        val allAthleteIds = (baseAthleteIds + comparedSources.flatMap { it.athleteIds }).distinct()
        val personalBests = athletesRepository.getPersonalBestsForAthletes(
            athleteIds = allAthleteIds,
            boatType = training.type,
            distanceMeters = PersonalBestPercent.DEFAULT_PB_DISTANCE_METERS,
        )
        val nameMap = athletesRepository.getAthleteNameMap(baseAthleteIds)
        val baseDurations = pieces
            .distinctBy { it.order }
            .sortedBy { it.order }
            .map { piece ->
                PieceDurationKey(
                    order = piece.order,
                    distanceMeters = piece.distanceMeters,
                    timeMillis = piece.timeMillis,
                )
            }
        val comparedByOrder = comparedSources
            .flatMap { source ->
                comparablePiecesByBaseOrder(
                    source = source,
                    baseDurations = baseDurations,
                    pieceType = training.type,
                    personalBests = personalBests,
                )
            }
            .groupBy(
                keySelector = { it.first },
                valueTransform = { it.second },
            )

        TrainingDetailState(
            trainingId = training.id,
            dateFormatted = TimeUtils.formatDate(training.dateMillis),
            typeResId = training.type.uiResId,
            isReadOnly = !isTrainingWritable(training.id),
            athleteNames = baseAthleteIds.mapNotNull { nameMap[it] },
            pieces = buildDetailPieces(
                paceDistanceMeters = training.type.paceDistanceMeters,
                baseCrewPieces = pieces,
                baseAthleteIds = baseAthleteIds,
                personalBests = personalBests,
                comparedByOrder = comparedByOrder,
                chartDataByOrder = loadChartData(
                    training = training,
                    pieces = pieces,
                ),
                pieceType = training.type,
            ),
            comparedTrainingIds = comparedSources.map { it.trainingId },
            isLoading = false,
            notFound = false
        )
    }

    suspend fun getTrainingChart(
        trainingId: Long,
        order: Int,
    ): TrainingChartResult = withContext(Dispatchers.Default) {
        val training = dao.getTrainingById(trainingId) ?: return@withContext TrainingChartResult.PieceNotFound
        val piece = dao.getPiecesForTraining(trainingId).firstOrNull { it.order == order - 1 }
            ?: return@withContext TrainingChartResult.PieceNotFound
        TrainingChartResult.Success(
            data = chartReader.read(
                sourceFileIndex = piece.sourceFileIndex ?: return@withContext TrainingChartResult.SourceUnavailable,
                sourceFileBytes = getTrainingSourceBytes(training = training)
                    ?: return@withContext TrainingChartResult.SourceUnavailable,
                sourceIntervalIndex = piece.sourceIntervalIndex
                    ?: return@withContext TrainingChartResult.SourceUnavailable,
                pieceType = training.type,
            ) ?: return@withContext TrainingChartResult.SourceUnavailable,
            pieceType = training.type,
        )
    }

    private fun loadChartData(
        training: TrainingEntity,
        pieces: List<TrainingAthletePieceEntity>,
    ): Map<Int, TrainingPieceChartData> {
        if (pieces.all { it.sourceFileIndex == null || it.sourceIntervalIndex == null }) {
            return emptyMap()
        }
        val sourceBytes = getTrainingSourceBytes(training = training) ?: return emptyMap()
        val cache = mutableMapOf<Pair<Int, Int>, TrainingPieceChartData?>()
        return pieces
            .mapNotNull { piece ->
                val fileIndex = piece.sourceFileIndex ?: return@mapNotNull null
                val intervalIndex = piece.sourceIntervalIndex ?: return@mapNotNull null
                val data = cache.getOrPut(fileIndex to intervalIndex) {
                    chartReader.read(
                        sourceFileBytes = sourceBytes,
                        sourceFileIndex = fileIndex,
                        sourceIntervalIndex = intervalIndex,
                        pieceType = training.type,
                    )
                } ?: return@mapNotNull null
                piece.order to data
            }
            .toMap()
    }

    private fun getTrainingSourceBytes(training: TrainingEntity): ByteArray? =
        training.sourceFileRelativePath?.let { importStorage.readImportFile(it) }

    private fun buildDetailPieces(
        paceDistanceMeters: Int,
        baseCrewPieces: List<TrainingAthletePieceEntity>,
        baseAthleteIds: List<Long>,
        personalBests: Map<Long, AthletePersonalBestEntity>,
        comparedByOrder: Map<Int, List<ComparablePiece>>,
        chartDataByOrder: Map<Int, TrainingPieceChartData>,
        pieceType: TrainingPieceType,
    ): List<TrainingDetailPiece> = baseCrewPieces.map { piece ->
        val percentOfPb = personalBestPercent(
            piece = piece,
            athleteIds = baseAthleteIds,
            personalBests = personalBests,
        )
        val chartData = chartDataByOrder[piece.order]
        val averagePowerWatts = chartData?.averagePowerWatts ?: TrainingPower.estimatedWatts(
            pieceType = pieceType,
            distanceMeters = piece.distanceMeters,
            timeMillis = piece.timeMillis,
        )
        TrainingDetailPiece(
            order = piece.order + 1,
            distanceMeters = piece.distanceMeters,
            timeMillis = piece.timeMillis,
            timeFormatted = RowingTimeFormat.formatDuration(piece.timeMillis),
            paceFormatted = RowingTimeFormat.formatPace(
                timeMillis = piece.timeMillis,
                distanceMeters = piece.distanceMeters,
                paceDistanceMeters = paceDistanceMeters,
            ).orEmpty(),
            paceDistanceMeters = paceDistanceMeters,
            strokeRateFormatted = formatTenths(value = piece.strokeRate),
            averagePowerWatts = averagePowerWatts,
            averageHeartRate = piece.averageHeartRate,
            maxHeartRate = piece.maxHeartRate,
            recoveryHeartRate = piece.recoveryHeartRate,
            lactate = piece.lactate,
            percentOfPbFormatted = PersonalBestPercent.format(percentOfPb),
            chartMetrics = chartData?.availableMetrics.orEmpty(),
            chartData = chartData,
            comparison = TrainingComparisonCalculator.compare(
                paceDistanceMeters = paceDistanceMeters,
                base = ComparablePiece(
                    distanceMeters = piece.distanceMeters,
                    timeMillis = piece.timeMillis,
                    strokeRate = piece.strokeRate,
                    averagePowerWatts = averagePowerWatts,
                    averageHeartRate = piece.averageHeartRate,
                    maxHeartRate = piece.maxHeartRate,
                    recoveryHeartRate = piece.recoveryHeartRate,
                    lactate = piece.lactate,
                    percentOfPb = percentOfPb,
                ),
                compared = comparedByOrder[piece.order].orEmpty(),
            ),
        )
    }

    private fun comparablePiecesByBaseOrder(
        source: ComparedTrainingSource,
        baseDurations: List<PieceDurationKey>,
        pieceType: TrainingPieceType,
        personalBests: Map<Long, AthletePersonalBestEntity>,
    ): List<Pair<Int, ComparablePiece>> {
        val piecesByOrder = source.crewPieces.groupBy { it.order }
        val comparedDurations = source.crewPieces
            .distinctBy { it.order }
            .sortedBy { it.order }
            .map { piece ->
                PieceDurationKey(
                    order = piece.order,
                    distanceMeters = piece.distanceMeters,
                    timeMillis = piece.timeMillis,
                )
            }
        return TrainingPieceMatcher.match(
            base = baseDurations,
            compared = comparedDurations
        )?.flatMap { (baseOrder, comparedOrder) ->
            piecesByOrder[comparedOrder].orEmpty().map { piece ->
                baseOrder to toComparablePiece(
                    piece = piece,
                    source = source,
                    pieceType = pieceType,
                    personalBests = personalBests,
                )
            }
        } ?: piecesByOrder.flatMap { (order, comparedPieces) ->
            comparedPieces.map { piece ->
                order to toComparablePiece(
                    piece = piece,
                    source = source,
                    pieceType = pieceType,
                    personalBests = personalBests,
                )
            }
        }
    }

    private fun toComparablePiece(
        piece: TrainingAthletePieceEntity,
        source: ComparedTrainingSource,
        pieceType: TrainingPieceType,
        personalBests: Map<Long, AthletePersonalBestEntity>,
    ): ComparablePiece = ComparablePiece(
        distanceMeters = piece.distanceMeters,
        timeMillis = piece.timeMillis,
        strokeRate = piece.strokeRate,
        averagePowerWatts = source.chartDataByOrder[piece.order]?.averagePowerWatts
            ?: TrainingPower.estimatedWatts(
                pieceType = pieceType,
                distanceMeters = piece.distanceMeters,
                timeMillis = piece.timeMillis,
            ),
        averageHeartRate = piece.averageHeartRate,
        maxHeartRate = piece.maxHeartRate,
        recoveryHeartRate = piece.recoveryHeartRate,
        lactate = piece.lactate,
        percentOfPb = personalBestPercent(
            piece = piece,
            athleteIds = source.athleteIds,
            personalBests = personalBests,
        ),
    )

    private suspend fun loadComparedSources(
        base: TrainingEntity,
        comparedTrainingIds: List<Long>,
    ): List<ComparedTrainingSource> = comparedTrainingIds.distinct().mapNotNull { trainingId ->
        if (trainingId == base.id) return@mapNotNull null
        val training = dao.getTrainingById(trainingId)?.takeIf { it.type == base.type } ?: return@mapNotNull null
        val pieces = dao.getPiecesForTraining(trainingId).ifEmpty { return@mapNotNull null }
        ComparedTrainingSource(
            trainingId = trainingId,
            athleteIds = pieces.map { it.athleteId }.distinct(),
            crewPieces = pieces,
            chartDataByOrder = loadChartData(
                training = training,
                pieces = pieces
            ),
        )
    }

    private suspend fun toListItems(
        trainings: List<TrainingEntity>,
        modes: Map<TrainingPieceType, TrainingWorkDisplayMode>,
        ownerByTrainingId: Map<Long, String?>,
        userId: String?,
    ): List<ListTrainingStateItem> {
        if (trainings.isEmpty()) return emptyList()
        val piecesByTrainingId = dao.getPiecesForTrainings(trainings.map { it.id })
            .groupBy { it.trainingId }
        val nameMap = athletesRepository.getAthleteNameMap(
            athleteIds = piecesByTrainingId.values
                .flatMap { pieces -> pieces.map { it.athleteId } }
                .distinct()
        )
        return trainings.mapNotNull { training ->
            val ownerAccountId = ownerByTrainingId[training.id]
            toListItem(
                training = training,
                pieces = piecesByTrainingId[training.id].orEmpty(),
                nameMap = nameMap,
                modes = modes,
                isReadOnly = ownerAccountId != null && ownerAccountId != userId,
            )
        }
    }

    private fun toListItem(
        training: TrainingEntity,
        pieces: List<TrainingAthletePieceEntity>,
        nameMap: Map<Long, String>,
        modes: Map<TrainingPieceType, TrainingWorkDisplayMode>,
        isReadOnly: Boolean,
    ): ListTrainingStateItem? {
        if (pieces.isEmpty()) return null

        val athleteIds = pieces.map { it.athleteId }.distinct()
        val athleteNames = athleteIds.mapNotNull { nameMap[it] }

        return ListTrainingStateItem(
            trainingId = training.id,
            trainingType = training.type,
            trainingTypeResId = training.type.uiResId,
            trainingDate = TimeUtils.formatDate(training.dateMillis),
            trainingWork = formatWorkSummary(
                mode = modes.getValue(training.type),
                pieces = pieces
            ),
            athletes = athleteNames,
            dateMillis = training.dateMillis,
            isReadOnly = isReadOnly,
            athleteIds = athleteIds,
            pieces = pieces.map { piece ->
                ListTrainingPieceItem(
                    distanceMeters = piece.distanceMeters,
                    timeMillis = piece.timeMillis,
                    lactate = piece.lactate,
                )
            },
        )
    }

    private fun personalBestPercent(
        piece: TrainingAthletePieceEntity,
        athleteIds: List<Long>,
        personalBests: Map<Long, AthletePersonalBestEntity>,
    ): Double? = athleteIds.mapNotNull { athleteId ->
        val personalBest = personalBests[athleteId] ?: return@mapNotNull null
        PersonalBestPercent.calculate(
            pieceDistanceMeters = piece.distanceMeters,
            pieceTimeMillis = piece.timeMillis,
            pbDistanceMeters = personalBest.distanceMeters,
            pbTimeMillis = personalBest.timeMillis,
        )
    }.average().takeIf { !it.isNaN() }?.roundToTenths()

    private fun formatWorkSummary(
        mode: TrainingWorkDisplayMode,
        pieces: List<TrainingAthletePieceEntity>,
    ): String {
        val useTime = mode == TrainingWorkDisplayMode.MINUTES
        val groups = LinkedHashMap<Long, Int>()
        for (piece in pieces) {
            val value = if (useTime) {
                (piece.timeMillis + TimeUtils.MILLIS_PER_SECOND / 2) / TimeUtils.MILLIS_PER_SECOND
            } else {
                piece.distanceMeters.toLong()
            }
            groups[value] = (groups[value] ?: 0) + 1
        }
        return groups.entries.joinToString(separator = " + ") { (value, count) ->
            (if (count > 1) "$count×" else "") + (if (useTime) formatWorkTime(seconds = value) else "${value}м")
        }
    }

    private fun formatWorkTime(seconds: Long): String {
        val minutes = seconds / TimeUtils.SECONDS_PER_MINUTE
        val remainderSeconds = seconds % TimeUtils.SECONDS_PER_MINUTE
        return if (minutes > 0 && remainderSeconds == 0L) {
            "$minutes мин"
        } else {
            RowingTimeFormat.formatDurationMmSs(timeMillis = seconds * TimeUtils.MILLIS_PER_SECOND)
        }
    }

    private suspend fun isTrainingWritable(trainingId: Long): Boolean {
        val ownerAccountId = syncDao?.getTrainingMeta(trainingId)?.ownerAccountId ?: return true
        return ownerAccountId == currentAccount.currentUserId
    }

    private suspend fun filterWritableTrainingIds(trainingIds: List<Long>): List<Long> {
        val owners = syncDao?.getAllTrainingOwners()?.associate { owner -> owner.localId to owner.ownerAccountId }
            ?: return trainingIds
        return trainingIds.filter { id -> isOwnerWritable(owners[id]) }
    }

    private suspend fun areAthletesWritable(athleteIds: List<Long>): Boolean {
        if (athleteIds.isEmpty()) {
            return true
        }
        val owners = syncDao?.getAllAthleteOwners()?.associate { owner -> owner.localId to owner.ownerAccountId }
            ?: return true
        return athleteIds.all { athleteId -> isOwnerWritable(owners[athleteId]) }
    }

    private fun isOwnerWritable(ownerAccountId: String?): Boolean =
        ownerAccountId == null || ownerAccountId == currentAccount.currentUserId

    private data class ListObservation(
        val trainings: List<TrainingEntity>,
        val modes: Map<TrainingPieceType, TrainingWorkDisplayMode>,
        val ownerByTrainingId: Map<Long, String?>,
        val userId: String?,
    )

    private data class ComparedTrainingSource(
        val trainingId: Long,
        val athleteIds: List<Long>,
        val crewPieces: List<TrainingAthletePieceEntity>,
        val chartDataByOrder: Map<Int, TrainingPieceChartData>,
    )
}