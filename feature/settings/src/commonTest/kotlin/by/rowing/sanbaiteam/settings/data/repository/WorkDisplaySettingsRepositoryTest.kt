package by.rowing.sanbaiteam.settings.data.repository

import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.data.entity.TrainingWorkDisplayMode
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

internal class WorkDisplaySettingsRepositoryTest {

    @Test
    fun `uses defaults for every training type`() {
        val repository = WorkDisplaySettingsRepository(settings = MapSettings())

        val modes = repository.modes.value

        assertEquals(TrainingPieceType.entries.toSet(), modes.keys)
        TrainingPieceType.entries.forEach { type ->
            assertEquals(
                if (type.isWater) TrainingWorkDisplayMode.METERS else TrainingWorkDisplayMode.MINUTES,
                modes.getValue(type),
            )
        }
    }

    @Test
    fun `stores selected mode and keeps other defaults`() {
        val settings = MapSettings()
        val repository = WorkDisplaySettingsRepository(settings = settings)

        repository.setMode(
            pieceType = TrainingPieceType.SINGLE,
            mode = TrainingWorkDisplayMode.MINUTES,
        )
        repository.setMode(
            pieceType = TrainingPieceType.CONCEPT_ROW_ERG,
            mode = TrainingWorkDisplayMode.METERS,
        )

        val restored = WorkDisplaySettingsRepository(settings = settings).modes.value
        assertEquals(TrainingWorkDisplayMode.MINUTES, restored.getValue(TrainingPieceType.SINGLE))
        assertEquals(TrainingWorkDisplayMode.METERS, restored.getValue(TrainingPieceType.CONCEPT_ROW_ERG))
        assertEquals(TrainingWorkDisplayMode.METERS, restored.getValue(TrainingPieceType.DOUBLE))
        assertEquals(TrainingWorkDisplayMode.MINUTES, restored.getValue(TrainingPieceType.RP_3))
    }

    @Test
    fun `repeated selection replaces the stored value`() {
        val settings = MapSettings()
        val repository = WorkDisplaySettingsRepository(settings = settings)

        repository.setMode(
            pieceType = TrainingPieceType.EIGHT,
            mode = TrainingWorkDisplayMode.MINUTES,
        )
        repository.setMode(
            pieceType = TrainingPieceType.EIGHT,
            mode = TrainingWorkDisplayMode.METERS,
        )

        assertEquals(
            TrainingWorkDisplayMode.METERS,
            WorkDisplaySettingsRepository(settings = settings).modes.value.getValue(TrainingPieceType.EIGHT),
        )
    }

    @Test
    fun `unknown stored mode falls back to default`() {
        val settings = MapSettings().apply {
            putString("training_work_display_mode_SINGLE", "UNKNOWN_MODE")
        }

        assertEquals(
            TrainingWorkDisplayMode.METERS,
            WorkDisplaySettingsRepository(settings = settings).modes.value.getValue(TrainingPieceType.SINGLE),
        )
    }
}