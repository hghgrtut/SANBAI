package by.rowing.sanbaiteam.training.data.repository

import by.rowing.sanbaiteam.training.data.models.detail.TrainingDetailField
import by.rowing.sanbaiteam.training.data.models.detail.canToggle
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class TrainingDetailSettingsRepositoryTest {

    @Test
    fun `all fields are visible by default`() {
        val repository = TrainingDetailSettingsRepository(settings = MapSettings())

        assertTrue(repository.hiddenFields.value.isEmpty())
    }

    @Test
    fun `hidden field is stored and restored`() {
        val settings = MapSettings()
        val repository = TrainingDetailSettingsRepository(settings = settings)

        for (field in listOf(TrainingDetailField.MAX_HEART_RATE, TrainingDetailField.LACTATE)) {
            repository.setVisible(
                field = field,
                visible = false,
            )
        }

        val restored = TrainingDetailSettingsRepository(settings = settings)
        assertEquals(
            setOf(TrainingDetailField.MAX_HEART_RATE, TrainingDetailField.LACTATE),
            restored.hiddenFields.value,
        )
    }

    @Test
    fun `visible field is removed from hidden`() {
        val settings = MapSettings()
        TrainingDetailSettingsRepository(settings = settings).apply {
            setVisible(
                field = TrainingDetailField.LACTATE,
                visible = false
            )
            setVisible(
                field = TrainingDetailField.MAX_HEART_RATE,
                visible = false
            )
        }

        val repository = TrainingDetailSettingsRepository(settings = settings)
        repository.setVisible(
            field = TrainingDetailField.LACTATE,
            visible = true,
        )

        assertEquals(
            setOf(TrainingDetailField.MAX_HEART_RATE),
            repository.hiddenFields.value,
        )
    }

    @Test
    fun `show all clears hidden fields`() {
        val settings = MapSettings()
        val repository = TrainingDetailSettingsRepository(settings = settings)
        repository.setVisible(
            field = TrainingDetailField.LACTATE,
            visible = false
        )

        repository.showAll()

        assertTrue(repository.hiddenFields.value.isEmpty())
        assertTrue(TrainingDetailSettingsRepository(settings = settings).hiddenFields.value.isEmpty())
    }

    @Test
    fun `unknown saved field is ignored`() {
        val settings = MapSettings().apply {
            putString(
                "training_detail_hidden_fields",
                "${TrainingDetailField.MAX_HEART_RATE.name},UNKNOWN_FIELD",
            )
        }
        val repository = TrainingDetailSettingsRepository(settings = settings)

        assertEquals(
            setOf(TrainingDetailField.MAX_HEART_RATE),
            repository.hiddenFields.value,
        )
    }

    @Test
    fun `last visible field cannot be hidden`() {
        val lastField = TrainingDetailField.entries.last()
        val hiddenFields = TrainingDetailField.entries.dropLast(1).toSet()

        assertFalse(hiddenFields.canToggle(field = lastField))
    }

    @Test
    fun `hidden field can always be shown`() {
        val lastField = TrainingDetailField.entries.last()
        val hiddenFields = TrainingDetailField.entries.toSet()

        assertTrue(hiddenFields.canToggle(field = lastField))
    }
}