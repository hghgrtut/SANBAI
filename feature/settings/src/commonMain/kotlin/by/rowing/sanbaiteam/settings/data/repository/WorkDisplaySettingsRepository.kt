package by.rowing.sanbaiteam.settings.data.repository

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.data.entity.TrainingWorkDisplayMode
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Хранит выбранный пользователем режим отображения объёма работы в системном key-value хранилище.
 *
 * Отдаёт полную карту по всем типам тренировок: для типов без сохранённого
 * значения подставляется режим по умолчанию.
 */
@AllowDetektPublic
class WorkDisplaySettingsRepository(private val settings: Settings) {

    private val _modes = MutableStateFlow(readModes())
    val modes: StateFlow<Map<TrainingPieceType, TrainingWorkDisplayMode>> = _modes.asStateFlow()

    fun setMode(
        pieceType: TrainingPieceType,
        mode: TrainingWorkDisplayMode,
    ) {
        settings.putString(keyFor(pieceType = pieceType), mode.name)
        _modes.value = _modes.value + (pieceType to mode)
    }

    private fun readModes(): Map<TrainingPieceType, TrainingWorkDisplayMode> =
        TrainingPieceType.entries.associateWith { type ->
            settings.getStringOrNull(keyFor(pieceType = type))
                ?.let { stored -> TrainingWorkDisplayMode.entries.firstOrNull { it.name == stored } }
                ?: defaultMode(type = type)
        }

    companion object {

        private const val KEY_PREFIX = "training_work_display_mode_"

        private fun keyFor(pieceType: TrainingPieceType): String = "$KEY_PREFIX${pieceType.name}"

        private fun defaultMode(type: TrainingPieceType): TrainingWorkDisplayMode =
            if (type.isWater) TrainingWorkDisplayMode.METERS else TrainingWorkDisplayMode.MINUTES
    }
}