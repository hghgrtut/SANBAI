package by.rowing.sanbaiteam.core.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class RowingPowerTest {

    @Test
    fun wattsFromPace_usesConcept2RowErgFormula() {
        assertEquals(203, RowingPower.wattsFromPaceRowErg(paceMillis = 120_000L))
        assertEquals(302, RowingPower.wattsFromPaceRowErg(paceMillis = 105_000L))
    }

    @Test
    fun paceMillisFromWatts_isInverseOfWattsFromPace() {
        assertEquals(111_900L, RowingPower.paceMillisFromWatts(watts = 250.0))

        val pace = RowingPower.paceMillisFromWatts(watts = 302.0)
        assertEquals(302, RowingPower.wattsFromPaceRowErg(paceMillis = pace!!))
    }

    @Test
    fun calculations_returnNullForInvalidInput() {
        assertNull(RowingPower.wattsFromPaceRowErg(paceMillis = 0L))
        assertNull(RowingPower.paceMillisFromWatts(watts = 0.0))
        assertNull(
            RowingPower.paceMillisFromWatts(
                watts = 250.0,
                coefficient = 0.0
            )
        )
        assertNull(RowingPower.wattsFromSpeed(speedMetersPerSecond = 0.0))
    }
}