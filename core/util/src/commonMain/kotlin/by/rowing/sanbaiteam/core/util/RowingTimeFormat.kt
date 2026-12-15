package by.rowing.sanbaiteam.core.util

import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@AllowDetektPublic
object RowingTimeFormat {

    private const val MILLIS_PER_MINUTE = TimeUtils.MILLIS_PER_SECOND * TimeUtils.SECONDS_PER_MINUTE
    private const val SECONDS_PER_HOUR = 3_600
    private const val METERS_PER_KILOMETER = 1_000.0
    private const val TENTH_PER_SECOND = 10L
    private const val PACE_DISTANCE_METERS = 500
    private const val MAX_MINUTE_DIGITS = 3
    private const val MAX_SECOND_DIGITS = 2
    private const val MAX_TENTH_DIGITS = 1

    /**
     * Formats elapsed duration as `m:ss.t` or `mm:ss.t` (tenths of a second).
     */
    fun formatDuration(timeMillis: Long): String {
        if (timeMillis < 0) return "0:00.0"
        // to compensate rounding of 0.0xxx (1:37.997 for example)
        val timeMillis = timeMillis + TimeUtils.MILLIS_PER_TENTH / 2
        val tenths = (timeMillis) / TimeUtils.MILLIS_PER_TENTH % TENTH_PER_SECOND
        return "${formatDurationMmSs(timeMillis = timeMillis)}.$tenths"
    }

    /** milliseconds cuts (1:37.997 will be retuned as "1:37") */
    fun formatDurationMmSs(timeMillis: Long): String {
        val totalSeconds = (timeMillis / TimeUtils.MILLIS_PER_SECOND).coerceAtLeast(0L)
        val minutes = totalSeconds / TimeUtils.SECONDS_PER_MINUTE
        val seconds = totalSeconds % TimeUtils.SECONDS_PER_MINUTE
        return "$minutes:${seconds.toString().padStart(2, '0')}"
    }

    /**
     * Keeps only characters valid for an `m:ss.t` input field: digits, a single `:` and a single `.`.
     * Before `:` a `.` is allowed as well, in which case the value is treated as seconds (`ss.t`).
     * Segment lengths are capped (up to 3 minute digits, 2 seconds, 1 tenth).
     */
    fun sanitizeTimeInput(text: String): String {
        val result = StringBuilder()
        var hasColon = false
        var hasDot = false
        var minuteDigits = 0
        var secondDigits = 0
        var tenthDigits = 0
        text.forEach { symbol ->
            when {
                symbol.isDigit() && hasDot && tenthDigits < MAX_TENTH_DIGITS -> {
                    tenthDigits++
                    result.append(symbol)
                }

                symbol.isDigit() && hasColon && secondDigits < MAX_SECOND_DIGITS -> {
                    secondDigits++
                    result.append(symbol)
                }

                symbol.isDigit() && !hasColon && !hasDot && minuteDigits < MAX_MINUTE_DIGITS -> {
                    minuteDigits++
                    result.append(symbol)
                }

                symbol == ':' && !hasColon && !hasDot && minuteDigits > 0 -> {
                    hasColon = true
                    result.append(symbol)
                }

                symbol == '.' && !hasDot && minuteDigits > 0 -> {
                    hasDot = true
                    result.append(symbol)
                }
            }
        }
        return result.toString()
    }

    /**
     * Parses `m:ss.t` / `m:ss` or, when no `:` is present, a plain seconds value `ss.t` / `ss`.
     * Seconds must be below 60.
     */
    fun parseTimeInput(input: String): Long? = input.trim().ifEmpty { null }?.let { trimmed ->
        parseDurationMmSsTenths(input = trimmed) ?: parseDurationMmSsTenths(input = "0:$trimmed")
    }

    /**
     * Время на [paceDistanceMeters] метров при равномерном прохождении [distanceMeters] за [timeMillis].
     */
    fun paceMillis(
        timeMillis: Long,
        distanceMeters: Int,
        paceDistanceMeters: Int = PACE_DISTANCE_METERS,
    ): Long? = if (distanceMeters <= 0 || timeMillis <= 0 || paceDistanceMeters <= 0) {
        null
    } else {
        (timeMillis.toDouble() * paceDistanceMeters / distanceMeters).roundToTenths().roundToLong()
    }

    fun formatPace(
        timeMillis: Long,
        distanceMeters: Int,
        paceDistanceMeters: Int = PACE_DISTANCE_METERS,
    ): String? {
        val pace = paceMillis(
            timeMillis = timeMillis,
            distanceMeters = distanceMeters,
            paceDistanceMeters = paceDistanceMeters,
        ) ?: return null
        return "${formatDuration(pace)} /${paceDistanceMeters}м"
    }

    /**
     * Время на [distanceMeters] метров при равномерном темпе [paceMillis] на [paceDistanceMeters] метров.
     */
    fun timeMillisForDistance(
        paceMillis: Long,
        distanceMeters: Int,
        paceDistanceMeters: Int = PACE_DISTANCE_METERS,
    ): Long? = if (paceMillis <= 0 || distanceMeters <= 0 || paceDistanceMeters <= 0) {
        null
    } else {
        (paceMillis.toDouble() * distanceMeters / paceDistanceMeters).roundToTenths().roundToLong()
    }

    /**
     * Дистанция в метрах, которую пройдут за [timeMillis] при равномерном темпе [paceMillis]
     * на [paceDistanceMeters] метров.
     */
    fun distanceMetersForTime(
        paceMillis: Long,
        timeMillis: Long,
        paceDistanceMeters: Int = PACE_DISTANCE_METERS,
    ): Int? = if (paceMillis <= 0 || timeMillis <= 0 || paceDistanceMeters <= 0) {
        null
    } else {
        (timeMillis.toDouble() * paceDistanceMeters / paceMillis).roundToInt()
    }

    /** Скорость в км/ч по темпу с округлением до десятых. */
    fun speedKmh(
        paceMillis: Long,
        paceDistanceMeters: Int = PACE_DISTANCE_METERS,
    ): Double? = if (paceMillis <= 0 || paceDistanceMeters <= 0) {
        null
    } else {
        val paceSeconds = paceMillis / TimeUtils.MILLIS_PER_SECOND.toDouble()
        (paceDistanceMeters / paceSeconds * SECONDS_PER_HOUR / METERS_PER_KILOMETER).roundToTenths()
    }

    fun parsePositiveDecimal(input: String): Double? =
        input.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }?.roundToTenths()

    /**
     * Parses `m:ss.t` / `mm:ss.t` or `m:ss` into millis rounded to tenths.
     */
    private fun parseDurationMmSsTenths(input: String): Long? {
        val matchResult = Regex("""^(\d+):(\d{1,2})\.(\d)$""").matchEntire(input) // `m:ss.t`
            ?: Regex("""^(\d+):(\d{1,2})$""").matchEntire(input) // `m:ss`
            ?: return null
        val minutes = matchResult.groupValues[1].toLong()
        val seconds = matchResult.groupValues[2].toLong()
        val tenths = matchResult.groupValues.getOrNull(3)?.toLong() ?: 0L
        return if (seconds >= TimeUtils.SECONDS_PER_MINUTE) {
            null
        } else {
            minutes * MILLIS_PER_MINUTE + seconds * TimeUtils.MILLIS_PER_SECOND + tenths * TimeUtils.MILLIS_PER_TENTH
        }
    }
}