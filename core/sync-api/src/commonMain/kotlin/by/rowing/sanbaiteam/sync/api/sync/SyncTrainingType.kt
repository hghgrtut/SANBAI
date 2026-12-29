package by.rowing.sanbaiteam.sync.api.sync

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic

/**
 * Допустимые значения `TrainingDto.type`.
 *
 * Имена совпадают с клиентским `by.rowing.sanbaiteam.training.data.entity.TrainingPieceType`
 * и не могут произвольно расширяться без новой версии контракта.
 */
@AllowDetektPublic
enum class SyncTrainingType {
    CONCEPT_ROW_ERG,
    RP_3,
    CONCEPT_BIKE_ERG,
    WATT_BIKE,
    SINGLE,
    DOUBLE,
    QUADRUPLE,
    PAIR,
    FOUR,
    EIGHT,
}
