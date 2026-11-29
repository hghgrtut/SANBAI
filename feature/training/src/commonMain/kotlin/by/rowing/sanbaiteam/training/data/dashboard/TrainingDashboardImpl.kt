package by.rowing.sanbaiteam.training.data.dashboard

import by.rowing.sanbaiteam.training.data.repository.RecentTrainingsFilterRepository
import by.rowing.sanbaiteam.training.data.repository.TrainingRepository
import by.rowing.sanbaiteam.training.presentation.filter.applyTrainingFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

private const val RECENT_TRAININGS_LIMIT = 4

internal class TrainingDashboardImpl(
    private val repository: TrainingRepository,
    private val recentFilterRepository: RecentTrainingsFilterRepository,
) : TrainingDashboard {

    override fun observeDashboard(): Flow<TrainingDashboardData> = combine(
        repository.observeTrainingsList(),
        recentFilterRepository.filter,
    ) { trainings, filter -> trainings to filter }
        .map { (trainings, filter) ->
            TrainingDashboardData(
                trainingCount = trainings.size,
                recent = trainings
                    .applyTrainingFilter(trainingFilter = filter.toTrainingFilter())
                    .take(n = RECENT_TRAININGS_LIMIT)
                    .map { training ->
                        TrainingDashboardItem(
                            trainingId = training.trainingId,
                            typeResId = training.trainingTypeResId,
                            date = training.trainingDate,
                            work = training.trainingWork,
                            athletes = training.athletes,
                        )
                    },
                recentFilter = filter,
            )
        }

    override fun updateRecentFilter(filter: RecentTrainingsFilter) {
        recentFilterRepository.update(filter = filter)
    }

    override fun resetRecentFilter() {
        recentFilterRepository.reset()
    }
}