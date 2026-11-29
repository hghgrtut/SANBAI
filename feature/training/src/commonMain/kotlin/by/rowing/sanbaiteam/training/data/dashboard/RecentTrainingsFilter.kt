package by.rowing.sanbaiteam.training.data.dashboard

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.presentation.filter.TrainingFilter

/**
 * Упрощённый фильтр блока «Последние тренировки» на главном экране.
 *
 * Пустые значения означают отсутствие ограничения по параметру. Параметры объединяются через AND,
 * значения внутри одного параметра — через OR. Фильтр хранится в настройках и переживает
 * перезапуск приложения.
 */
@AllowDetektPublic
data class RecentTrainingsFilter(
    val athleteIds: Set<Long> = emptySet(),
    val trainingTypes: Set<TrainingPieceType> = emptySet(),
    val pieceTimeRange: LongRange? = null,
    val pieceDistanceRange: IntRange? = null,
) {

    val isEmpty: Boolean
        get() = athleteIds.isEmpty() &&
                trainingTypes.isEmpty() &&
                pieceTimeRange == null &&
                pieceDistanceRange == null

    val activeParametersCount: Int
        get() = listOf(
            athleteIds.isNotEmpty(),
            trainingTypes.isNotEmpty(),
            pieceTimeRange != null,
            pieceDistanceRange != null,
        ).count { it }
}

internal fun RecentTrainingsFilter.toTrainingFilter(): TrainingFilter = TrainingFilter(
    athleteIds = athleteIds,
    trainingTypes = trainingTypes,
    pieceTimeRange = pieceTimeRange,
    pieceDistanceRange = pieceDistanceRange,
)

internal fun TrainingFilter.toRecentTrainingsFilter(): RecentTrainingsFilter = RecentTrainingsFilter(
    athleteIds = athleteIds,
    trainingTypes = trainingTypes,
    pieceTimeRange = pieceTimeRange,
    pieceDistanceRange = pieceDistanceRange,
)