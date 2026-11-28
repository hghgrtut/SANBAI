package by.rowing.sanbaiteam.training.data.repository

import by.rowing.sanbaiteam.training.data.models.detail.TrainingDetailField
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Хранит набор показателей, скрытых пользователем на экране детали тренировки.
 *
 * В key-value лежат только скрытые показатели: отсутствие значения означает, что показатель отображается.
 * Неизвестные значения игнорируются, чтобы новые enum-поля были видимы по умолчанию.
 */
internal class TrainingDetailSettingsRepository(private val settings: Settings) {

    private val _hiddenFields = MutableStateFlow(readHiddenFields())
    val hiddenFields: StateFlow<Set<TrainingDetailField>> = _hiddenFields.asStateFlow()

    fun setVisible(
        field: TrainingDetailField,
        visible: Boolean,
    ) {
        val updated = if (visible) _hiddenFields.value - field else _hiddenFields.value + field
        persist(fields = updated)
        _hiddenFields.value = updated
    }

    fun showAll() {
        settings.remove(KEY_HIDDEN_FIELDS)
        _hiddenFields.value = emptySet()
    }

    private fun readHiddenFields(): Set<TrainingDetailField> {
        val raw = settings.getStringOrNull(KEY_HIDDEN_FIELDS).orEmpty()
        if (raw.isBlank()) return emptySet()
        val knownFields = TrainingDetailField.entries.associateBy { field -> field.name }
        return raw.split(SEPARATOR)
            .mapNotNullTo(mutableSetOf()) { name -> knownFields[name] }
    }

    private fun persist(fields: Set<TrainingDetailField>) {
        if (fields.isEmpty()) {
            settings.remove(KEY_HIDDEN_FIELDS)
        } else {
            settings.putString(KEY_HIDDEN_FIELDS, fields.joinToString(SEPARATOR) { it.name })
        }
    }

    private companion object {

        const val KEY_HIDDEN_FIELDS = "training_detail_hidden_fields"
        const val SEPARATOR = ","
    }
}