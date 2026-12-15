package by.rowing.sanbaiteam.core.util

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Мощность Concept2, рассчитанная из скорости: `W = coefficient · v³`.
 *
 * Для RowErg коэффициент `2.8` и темп на 500 м, для BikeErg — `0.35` и темп на 1000 м
 * (коэффициент по типу лодки выбирает `TrainingPower` в `feature/training`).
 */
@AllowDetektPublic
object RowingPower {

    const val ROW_ERG_COEFFICIENT = 2.80
    const val BIKE_ERG_COEFFICIENT = 0.35

    private const val PACE_DISTANCE_METERS = 500.0
    private const val MILLIS_PER_SECOND = 1000.0
    private const val CUBE_ROOT_EXPONENT = 1.0 / 3.0
    private const val MILLIS_PER_TENTH = 100L

    /** Мощность по темпу на 500 м (миллисекунды на 500 м). */
    fun wattsFromPaceRowErg(paceMillis: Long): Int? {
        if (paceMillis <= 0L) return null
        val paceSeconds = paceMillis / MILLIS_PER_SECOND
        return wattsFromSpeed(speedMetersPerSecond = PACE_DISTANCE_METERS / paceSeconds)
    }

    /** Мощность по скорости в м/с. */
    fun wattsFromSpeed(
        speedMetersPerSecond: Double,
        coefficient: Double = ROW_ERG_COEFFICIENT,
    ): Int? {
        if (speedMetersPerSecond <= 0.0 || coefficient <= 0.0) return null
        return (coefficient * speedMetersPerSecond.pow(3)).roundToInt().takeIf { it > 0 }
    }

    /** Темп на 500 м, при котором мощность равна [watts] (округление до 0.1 с). */
    fun paceMillisFromWatts(
        watts: Double,
        coefficient: Double = ROW_ERG_COEFFICIENT,
    ): Long? {
        if (watts <= 0.0 || coefficient <= 0.0) return null
        val speed = (watts / coefficient).pow(CUBE_ROOT_EXPONENT)
        if (speed <= 0.0) return null
        val paceMillis = PACE_DISTANCE_METERS / speed * MILLIS_PER_SECOND
        return (paceMillis / MILLIS_PER_TENTH).roundToLong() * MILLIS_PER_TENTH
    }
}