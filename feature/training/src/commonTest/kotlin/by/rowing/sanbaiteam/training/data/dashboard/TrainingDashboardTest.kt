package by.rowing.sanbaiteam.training.data.dashboard

import by.rowing.sanbaiteam.core.util.TimeUtils
import by.rowing.sanbaiteam.training.data.entity.TrainingAthletePieceEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingEntity
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.data.repository.RecentTrainingsFilterRepository
import by.rowing.sanbaiteam.training.data.repository.testTrainingRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class TrainingDashboardTest {

    @Test
    fun `recent contains at most four trainings and total count stays full`() = runTest {
        val dashboard = dashboard(trainings = trainings(count = 6))

        val data = dashboard.observeDashboard().first()

        assertEquals(6, data.trainingCount)
        assertEquals(listOf(6L, 5L, 4L, 3L), data.recent.map { item -> item.trainingId })
        assertTrue(data.recentFilter.isEmpty)
    }

    @Test
    fun `training type filter narrows recent but keeps total count`() = runTest {
        val filterRepository = RecentTrainingsFilterRepository(settings = MapSettings())
        val dashboard = dashboard(
            trainings = trainings(count = 6),
            filterRepository = filterRepository,
        )

        filterRepository.update(
            filter = RecentTrainingsFilter(trainingTypes = setOf(TrainingPieceType.DOUBLE)),
        )
        val data = dashboard.observeDashboard().first()

        assertEquals(6, data.trainingCount)
        assertEquals(listOf(6L, 4L, 2L), data.recent.map { item -> item.trainingId })
        assertEquals(1, data.recentFilter.activeParametersCount)
    }

    @Test
    fun `piece time filter keeps trainings with matching piece`() = runTest {
        val trainings = trainings(count = 3)
        val pieces = (1L..3L).map { id ->
            piece(
                trainingId = id,
                timeMillis = id * 60_000L
            )
        }
        val filterRepository = RecentTrainingsFilterRepository(settings = MapSettings())
        val dashboard = dashboard(
            trainings = trainings,
            pieces = pieces,
            filterRepository = filterRepository,
        )

        filterRepository.update(
            filter = RecentTrainingsFilter(pieceTimeRange = 90_000L..150_000L),
        )
        val data = dashboard.observeDashboard().first()

        assertEquals(3, data.trainingCount)
        assertEquals(listOf(2L), data.recent.map { item -> item.trainingId })
    }

    @Test
    fun `athlete filter keeps trainings of selected athlete`() = runTest {
        val trainings = trainings(count = 2)
        val pieces = (1L..3L).map { id ->
            piece(
                trainingId = id,
                athleteId = id * 10L,
                timeMillis = id * 60_000L
            )
        }
        val filterRepository = RecentTrainingsFilterRepository(settings = MapSettings())
        val dashboard = dashboard(
            trainings = trainings,
            pieces = pieces,
            filterRepository = filterRepository,
        )

        filterRepository.update(filter = RecentTrainingsFilter(athleteIds = setOf(20L)))
        val data = dashboard.observeDashboard().first()

        assertEquals(listOf(2L), data.recent.map { item -> item.trainingId })
    }

    @Test
    fun `dashboard facade updates and resets filter`() = runTest {
        val dashboard = dashboard(trainings = trainings(count = 2))
        val filter = RecentTrainingsFilter(
            athleteIds = setOf(1L),
            trainingTypes = setOf(TrainingPieceType.SINGLE),
        )

        dashboard.updateRecentFilter(filter = filter)
        assertEquals(filter, dashboard.observeDashboard().first().recentFilter)

        dashboard.resetRecentFilter()
        assertTrue(dashboard.observeDashboard().first().recentFilter.isEmpty)
    }

    private fun dashboard(
        trainings: List<TrainingEntity>,
        pieces: List<TrainingAthletePieceEntity> = trainings.map { training ->
            piece(trainingId = training.id)
        },
        filterRepository: RecentTrainingsFilterRepository =
            RecentTrainingsFilterRepository(settings = MapSettings()),
    ): TrainingDashboard = TrainingDashboardImpl(
        repository = testTrainingRepository(
            trainings = trainings,
            pieces = pieces,
        ),
        recentFilterRepository = filterRepository,
    )

    private fun trainings(count: Int): List<TrainingEntity> = (1..count).map { index ->
        TrainingEntity(
            id = index.toLong(),
            dateMillis = index * TimeUtils.MILLIS_PER_DAY,
            type = if (index % 2 == 0) TrainingPieceType.DOUBLE else TrainingPieceType.SINGLE,
        )
    }

    private fun piece(
        trainingId: Long,
        athleteId: Long = 1L,
        timeMillis: Long = 100_000L,
    ): TrainingAthletePieceEntity = TrainingAthletePieceEntity(
        trainingId = trainingId,
        athleteId = athleteId,
        order = 0,
        distanceMeters = 500,
        timeMillis = timeMillis,
        strokeRate = 30.0,
    )
}