package by.rowing.sanbaiteam.training.data.repository

import by.rowing.sanbaiteam.athlete.data.entity.AthletePersonalBestEntity
import by.rowing.sanbaiteam.core.util.PersonalBestPercent
import by.rowing.sanbaiteam.training.data.FakeTrainingDao
import by.rowing.sanbaiteam.training.data.entity.TrainingAthletePieceEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

internal class TrainingRepositoryPersonalBestTypeTest {

    @Test
    fun `erg training percent uses erg record`() = runTest {
        val athletesRepository = StubAthletesRepository(
            bests = listOf(
                best(
                    boatType = TrainingPieceType.SINGLE,
                    distanceMeters = 2000,
                    timeMillis = 420_000L
                ),
                best(
                    boatType = TrainingPieceType.CONCEPT_ROW_ERG,
                    distanceMeters = 2000,
                    timeMillis = 380_000L
                ),
            )
        )
        val repository = repository(TrainingPieceType.CONCEPT_ROW_ERG, athletesRepository)

        val state = repository.getTrainingDetail(TRAINING_ID)

        assertEquals("95.0%", state.pieces.single().percentOfPbFormatted)
        assertEquals(TrainingPieceType.CONCEPT_ROW_ERG, athletesRepository.requestedBoatType)
        assertEquals(
            PersonalBestPercent.DEFAULT_PB_DISTANCE_METERS,
            athletesRepository.requestedDistanceMeters,
        )
    }

    @Test
    fun `water training percent uses water record`() = runTest {
        val athletesRepository = StubAthletesRepository(
            bests = listOf(
                best(
                    boatType = TrainingPieceType.CONCEPT_ROW_ERG,
                    distanceMeters = 2000,
                    timeMillis = 380_000L
                ),
                best(
                    boatType = TrainingPieceType.SINGLE,
                    distanceMeters = 2000,
                    timeMillis = 420_000L
                ),
            )
        )
        val repository = repository(TrainingPieceType.SINGLE, athletesRepository)

        val state = repository.getTrainingDetail(TRAINING_ID)

        assertEquals("105.0%", state.pieces.single().percentOfPbFormatted)
        assertEquals(TrainingPieceType.SINGLE, athletesRepository.requestedBoatType)
    }

    @Test
    fun `percent is dash when no record for training type`() = runTest {
        val athletesRepository = StubAthletesRepository(
            bests = listOf(
                best(
                    boatType = TrainingPieceType.SINGLE,
                    distanceMeters = 2000,
                    timeMillis = 420_000L
                )
            )
        )
        val repository = repository(
            type = TrainingPieceType.CONCEPT_BIKE_ERG,
            athletesRepository = athletesRepository
        )

        val state = repository.getTrainingDetail(TRAINING_ID)

        assertEquals("—", state.pieces.single().percentOfPbFormatted)
    }

    @Test
    fun `percent is dash when record of training type has other distance`() = runTest {
        val athletesRepository = StubAthletesRepository(
            bests = listOf(best(TrainingPieceType.CONCEPT_ROW_ERG, 5000, 1_200_000L))
        )
        val repository = repository(TrainingPieceType.CONCEPT_ROW_ERG, athletesRepository)

        val state = repository.getTrainingDetail(TRAINING_ID)

        assertEquals("—", state.pieces.single().percentOfPbFormatted)
        assertEquals(
            PersonalBestPercent.DEFAULT_PB_DISTANCE_METERS,
            athletesRepository.requestedDistanceMeters,
        )
    }

    private fun repository(
        type: TrainingPieceType,
        athletesRepository: StubAthletesRepository,
    ) = testTrainingRepository(
        dao = FakeTrainingDao(
            trainings = listOf(
                TrainingEntity(
                    id = TRAINING_ID,
                    dateMillis = DATE_MILLIS,
                    type = type
                )
            ),
            pieces = listOf(
                TrainingAthletePieceEntity(
                    trainingId = TRAINING_ID,
                    athleteId = ATHLETE_ID,
                    order = 0,
                    distanceMeters = 2000,
                    timeMillis = 400_000L,
                    strokeRate = 24.0,
                )
            ),
        ),
        athletesRepository = athletesRepository,
    )

    private fun best(
        boatType: TrainingPieceType,
        distanceMeters: Int,
        timeMillis: Long,
    ) = AthletePersonalBestEntity(
        athleteId = ATHLETE_ID,
        boatType = boatType,
        distanceMeters = distanceMeters,
        timeMillis = timeMillis,
    )

    companion object {

        private const val TRAINING_ID = 7L
        private const val ATHLETE_ID = 3L
        private const val DATE_MILLIS = 1_700_000_000_000L
    }
}