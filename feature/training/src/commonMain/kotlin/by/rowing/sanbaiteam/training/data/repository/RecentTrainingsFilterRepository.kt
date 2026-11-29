package by.rowing.sanbaiteam.training.data.repository

import by.rowing.sanbaiteam.training.data.dashboard.RecentTrainingsFilter
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class RecentTrainingsFilterPayload(
    val athleteIds: List<Long> = emptyList(),
    val trainingTypes: List<String> = emptyList(),
    val pieceTimeFrom: Long? = null,
    val pieceTimeTo: Long? = null,
    val pieceDistanceFrom: Int? = null,
    val pieceDistanceTo: Int? = null,
)

/**
 * Хранит фильтр блока «Последние тренировки» в системном key-value хранилище.
 *
 * Неизвестные типы тренировок и повреждённый JSON игнорируются: в этом случае фильтр считается
 * пустым, чтобы главный экран не оставался пустым из-за настроек.
 */
internal class RecentTrainingsFilterRepository(private val settings: Settings) {

    private val _filter = MutableStateFlow(readFilter())
    val filter: StateFlow<RecentTrainingsFilter> = _filter.asStateFlow()

    fun update(filter: RecentTrainingsFilter) {
        if (filter.isEmpty) {
            settings.remove(KEY_FILTER)
        } else {
            settings.putString(
                KEY_FILTER,
                json.encodeToString(
                    RecentTrainingsFilterPayload(
                        athleteIds = filter.athleteIds.toList(),
                        trainingTypes = filter.trainingTypes.map { type -> type.name },
                        pieceTimeFrom = filter.pieceTimeRange?.first,
                        pieceTimeTo = filter.pieceTimeRange?.last,
                        pieceDistanceFrom = filter.pieceDistanceRange?.first,
                        pieceDistanceTo = filter.pieceDistanceRange?.last,
                    )
                )
            )
        }
        _filter.value = filter
    }

    fun reset() {
        settings.remove(KEY_FILTER)
        _filter.value = RecentTrainingsFilter()
    }

    private fun readFilter(): RecentTrainingsFilter {
        val payload = runCatching {
            json.decodeFromString<RecentTrainingsFilterPayload>(settings.getStringOrNull(KEY_FILTER)!!)
        }.getOrNull() ?: return RecentTrainingsFilter()
        return RecentTrainingsFilter(
            athleteIds = payload.athleteIds.toSet(),
            trainingTypes = payload.trainingTypes.mapNotNullTo(mutableSetOf()) { type ->
                try {
                    TrainingPieceType.valueOf(type)
                } catch (_: IllegalArgumentException) {
                    null
                }
            },
            pieceTimeRange = payload.pieceTimeFrom?.let { from ->
                payload.pieceTimeTo?.let { to -> from..to }
            },
            pieceDistanceRange = payload.pieceDistanceFrom?.let { from ->
                payload.pieceDistanceTo?.let { to -> from..to }
            },
        )
    }

    companion object {

        private val json = Json { ignoreUnknownKeys = true }

        private const val KEY_FILTER = "recent_trainings_filter"
    }
}
