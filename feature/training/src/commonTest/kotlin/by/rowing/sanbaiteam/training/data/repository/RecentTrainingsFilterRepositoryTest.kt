package by.rowing.sanbaiteam.training.data.repository

import by.rowing.sanbaiteam.training.data.dashboard.RecentTrainingsFilter
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class RecentTrainingsFilterRepositoryTest {

    @Test
    fun `filter is empty by default`() {
        val repository = RecentTrainingsFilterRepository(settings = MapSettings())

        assertTrue(repository.filter.value.isEmpty)
        assertEquals(0, repository.filter.value.activeParametersCount)
    }

    @Test
    fun `filter is stored and restored`() {
        val settings = MapSettings()
        val filter = RecentTrainingsFilter(
            athleteIds = setOf(1L, 2L),
            trainingTypes = setOf(TrainingPieceType.SINGLE, TrainingPieceType.FOUR),
            pieceTimeRange = 45_000L..120_000L,
            pieceDistanceRange = 500..2000,
        )

        RecentTrainingsFilterRepository(settings = settings).update(filter = filter)

        val restored = RecentTrainingsFilterRepository(settings = settings).filter.value
        assertEquals(filter, restored)
        assertEquals(4, restored.activeParametersCount)
    }

    @Test
    fun `empty filter removes stored value`() {
        val settings = MapSettings()
        val repository = RecentTrainingsFilterRepository(settings = settings)
        repository.update(filter = RecentTrainingsFilter(athleteIds = setOf(1L)))

        repository.update(filter = RecentTrainingsFilter())

        assertNull(settings.getStringOrNull("recent_trainings_filter"))
        assertTrue(RecentTrainingsFilterRepository(settings = settings).filter.value.isEmpty)
    }

    @Test
    fun `reset clears stored filter`() {
        val settings = MapSettings()
        val repository = RecentTrainingsFilterRepository(settings = settings)
        repository.update(filter = RecentTrainingsFilter(athleteIds = setOf(1L)))

        repository.reset()

        assertTrue(repository.filter.value.isEmpty)
        assertTrue(RecentTrainingsFilterRepository(settings = settings).filter.value.isEmpty)
    }

    @Test
    fun `unknown training type is ignored`() {
        val settings = MapSettings().apply {
            putString(
                "recent_trainings_filter",
                """{"athleteIds":[5],"trainingTypes":["SINGLE","UNKNOWN_TYPE"]}""",
            )
        }

        val filter = RecentTrainingsFilterRepository(settings = settings).filter.value

        assertEquals(setOf(5L), filter.athleteIds)
        assertEquals(setOf(TrainingPieceType.SINGLE), filter.trainingTypes)
    }

    @Test
    fun `corrupted value is ignored`() {
        val settings = MapSettings().apply {
            putString("recent_trainings_filter", "not a json")
        }

        assertTrue(RecentTrainingsFilterRepository(settings = settings).filter.value.isEmpty)
    }
}