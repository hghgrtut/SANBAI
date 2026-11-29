package by.rowing.sanbaiteam.training.data.dashboard

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.training.data.repository.TrainingRepository
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.StringResource

@AllowDetektPublic
data class TrainingDashboardItem(
    val trainingId: Long,
    val typeResId: StringResource,
    val date: String,
    val work: String,
    val athletes: List<String>,
)

@AllowDetektPublic
data class TrainingDashboardData(
    val trainingCount: Int,
    val recent: List<TrainingDashboardItem>,
    val recentFilter: RecentTrainingsFilter = RecentTrainingsFilter(),
)

/**
 * Публичный фасад над [TrainingRepository] для главного экрана.
 * Отдаёт только те данные, которые уже используются списком тренировок.
 */
@AllowDetektPublic
interface TrainingDashboard {

    fun observeDashboard(): Flow<TrainingDashboardData>

    fun updateRecentFilter(filter: RecentTrainingsFilter)

    fun resetRecentFilter()
}