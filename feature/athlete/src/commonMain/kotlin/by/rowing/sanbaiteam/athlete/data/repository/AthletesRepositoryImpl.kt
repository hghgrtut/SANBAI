package by.rowing.sanbaiteam.athlete.data.repository

import by.rowing.sanbaiteam.athlete.data.entity.AthleteEntity
import by.rowing.sanbaiteam.athlete.data.entity.AthletePersonalBestEntity
import by.rowing.sanbaiteam.athlete.data.entity.AthleteWeightEntity
import by.rowing.sanbaiteam.athlete.data.local.AthleteDao
import by.rowing.sanbaiteam.athlete.data.local.AthletePersonalBestDao
import by.rowing.sanbaiteam.athlete.data.local.AthleteWeightDao
import by.rowing.sanbaiteam.athlete.data.model.AthleteItemModel
import by.rowing.sanbaiteam.core.data.local.sync.CurrentAccountProvider
import by.rowing.sanbaiteam.core.data.local.sync.SyncDao
import by.rowing.sanbaiteam.core.data.local.sync.SyncLocalChanges
import by.rowing.sanbaiteam.core.util.TimeUtils
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal class AthletesRepositoryImpl(
    private val dao: AthleteDao,
    private val personalBestDao: AthletePersonalBestDao,
    private val weightDao: AthleteWeightDao,
    private val syncDao: SyncDao,
    private val syncLocalChanges: SyncLocalChanges,
    private val currentAccount: CurrentAccountProvider,
) : AthletesRepository {

    override val allAthletes: Flow<List<AthleteItemModel>> = combine(
        dao.getAllAthletes(),
        syncDao.observeAllAthleteMeta(),
        currentAccount.userIdFlow,
    ) { athleteEntities, metas, userId ->
        val ownerByLocalId = metas.associate { it.localAthleteId to it.ownerAccountId }
        athleteEntities.map { athlete ->
            AthleteItemModel(
                id = athlete.id,
                name = athlete.name,
                dateOfBirth = TimeUtils.formatDateWithMonthName(athlete.dateOfBirth),
                isMale = athlete.isMale,
                speedCoachSerial = athlete.speedCoachSerial,
                age = TimeUtils.ageInYearsNow(birthTimeInMillis = athlete.dateOfBirth),
                isReadOnly = ownerByLocalId[athlete.id]?.takeIf { it != userId } != null
            )
        }
    }

    override suspend fun getAllAthletesOnce(): List<AthleteEntity> = dao.getAllAthletes().first()

    override suspend fun addAthlete(athlete: AthleteEntity): Long {
        val id = dao.addAthlete(athlete = athlete)
        syncLocalChanges.onAthleteCreated(localAthleteId = id)
        return id
    }

    override suspend fun deleteAthletes(athleteIds: List<Long>) {
        val writableIds = athleteIds.filter { id -> isAthleteWritable(id) }.ifEmpty { return }
        syncLocalChanges.onAthletesDeleted(localAthleteIds = writableIds)
        dao.deleteAthletes(athleteIds = writableIds)
    }

    override suspend fun getAthlete(athleteId: Long): AthleteEntity? = dao.getById(athleteId = athleteId)

    override suspend fun updateAthlete(athlete: AthleteEntity) {
        if (isAthleteWritable(athlete.id)) {
            dao.updateAthlete(athlete = athlete)
            syncLocalChanges.onAthleteUpdated(localAthleteId = athlete.id)
        }
    }

    override suspend fun getPersonalBests(athleteId: Long): List<AthletePersonalBestEntity> =
        personalBestDao.getByAthlete(athleteId = athleteId)

    override suspend fun upsertPersonalBests(bests: List<AthletePersonalBestEntity>) {
        personalBestDao.upsertAll(bests = bests.filter { best -> isAthleteWritable(best.athleteId) })
    }

    override suspend fun replacePersonalBests(
        athleteId: Long,
        bests: List<AthletePersonalBestEntity>,
    ) {
        personalBestDao.replaceAllForAthlete(
            athleteId = athleteId,
            bests = bests.map {
                it.copy(
                    id = 0,
                    athleteId = athleteId
                )
            },
        )
    }

    override suspend fun getPersonalBestsForAthletes(
        athleteIds: List<Long>,
        boatType: TrainingPieceType,
        distanceMeters: Int,
    ): Map<Long, AthletePersonalBestEntity> = withContext(Dispatchers.Default) {
        if (athleteIds.isEmpty()) {
            emptyMap()
        } else {
            personalBestDao.getBestsForAthletes(
                athleteIds = athleteIds,
                boatType = boatType,
                distanceMeters = distanceMeters
            ).associateBy { it.athleteId }
        }
    }

    override suspend fun getAthleteNameMap(athleteIds: List<Long>): Map<Long, String> =
        withContext(Dispatchers.Default) {
            if (athleteIds.isEmpty()) emptyMap() else dao.getAthletesByIds(athleteIds).associate { it.id to it.name }
        }

    override suspend fun findAthleteIdBySpeedCoachSerial(serial: String): Long? =
        dao.getAthleteBySpeedCoachSerial(serial = serial)?.id

    override suspend fun getWeights(athleteId: Long): List<AthleteWeightEntity> =
        weightDao.getByAthlete(athleteId = athleteId)

    override suspend fun upsertWeights(weights: List<AthleteWeightEntity>) {
        val writableWeights = weights.filter { weight -> isAthleteWritable(weight.athleteId) }
        weightDao.upsertAll(weights = writableWeights)
        writableWeights.forEach { weight ->
            syncLocalChanges.onWeightSaved(
                localAthleteId = weight.athleteId,
                dateMillis = weight.dateMillis,
            )
        }
    }

    override suspend fun saveWeight(
        athleteId: Long,
        dateMillis: Long,
        weightTenths: Int,
    ) {
        if (!isAthleteWritable(athleteId)) return
        val normalizedDateMillis = TimeUtils.noonOfDay(timeInMillis = dateMillis)
        weightDao.upsert(
            weight = AthleteWeightEntity(
                athleteId = athleteId,
                dateMillis = normalizedDateMillis,
                weightTenths = weightTenths,
            )
        )
        syncLocalChanges.onWeightSaved(
            localAthleteId = athleteId,
            dateMillis = normalizedDateMillis,
        )
    }

    override suspend fun deleteWeight(
        athleteId: Long,
        dateMillis: Long,
    ) {
        if (!isAthleteWritable(athleteId)) return
        val normalizedDateMillis = TimeUtils.noonOfDay(timeInMillis = dateMillis)
        weightDao.deleteByDate(
            athleteId = athleteId,
            dateMillis = normalizedDateMillis,
        )
        syncLocalChanges.onWeightDeleted(
            localAthleteId = athleteId,
            dateMillis = normalizedDateMillis,
        )
    }

    override suspend fun isAthleteReadOnly(athleteId: Long): Boolean = !isAthleteWritable(athleteId)

    private suspend fun isAthleteWritable(athleteId: Long): Boolean {
        val ownerAccountId = syncDao.getAthleteMeta(localAthleteId = athleteId)?.ownerAccountId ?: return true
        return ownerAccountId == currentAccount.currentUserId
    }
}