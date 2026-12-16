package by.rowing.sanbaiteam.calculator.presentation

import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorDirection
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorResult
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorResultRow
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorState
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorMode
import by.rowing.sanbaiteam.calculator.resources.Res
import by.rowing.sanbaiteam.calculator.resources.calculator_error_distance
import by.rowing.sanbaiteam.calculator.resources.calculator_error_pace
import by.rowing.sanbaiteam.calculator.resources.calculator_error_percent
import by.rowing.sanbaiteam.calculator.resources.calculator_error_record_pace
import by.rowing.sanbaiteam.calculator.resources.calculator_error_time
import by.rowing.sanbaiteam.calculator.resources.calculator_error_watts
import by.rowing.sanbaiteam.calculator.resources.calculator_metric_power
import by.rowing.sanbaiteam.calculator.resources.calculator_metric_speed
import by.rowing.sanbaiteam.calculator.resources.calculator_unit_meters
import by.rowing.sanbaiteam.calculator.resources.calculator_unit_pace
import by.rowing.sanbaiteam.calculator.resources.calculator_unit_watts
import by.rowing.sanbaiteam.core.presentation.compose.ComposeNavigator
import by.rowing.sanbaiteam.core.presentation.screen.base.ComposeBaseViewModel
import by.rowing.sanbaiteam.core.util.PersonalBestPercent
import by.rowing.sanbaiteam.core.util.RowingPower
import by.rowing.sanbaiteam.core.util.RowingTimeFormat
import by.rowing.sanbaiteam.core.util.formatTenths
import by.rowing.sanbaiteam.uikit.component.UiText
import org.jetbrains.compose.resources.StringResource

internal class CalculatorViewModel(
    private val composeNavigator: ComposeNavigator,
) : ComposeBaseViewModel<CalculatorState>(initialState = CalculatorState()), CalculatorActions {

    override fun navigateBack() {
        composeNavigator.navigateBack()
    }

    override fun changeMode(calculatorMode: CalculatorMode) {
        update { copy(activeCalculatorMode = calculatorMode) }
    }

    override fun changeDirection(direction: CalculatorDirection) {
        update { copy(direction = direction) }
    }

    override fun changeRecordPace(text: String) {
        update { copy(recordPaceText = RowingTimeFormat.sanitizeTimeInput(text)) }
    }

    override fun changePace(text: String) {
        update { copy(paceText = RowingTimeFormat.sanitizeTimeInput(text)) }
    }

    override fun changePercent(text: String) {
        update { copy(percentText = sanitizeDecimalInput(text)) }
    }

    override fun changeWatts(text: String) {
        update { copy(wattsText = sanitizeDecimalInput(text)) }
    }

    override fun changeDistance(text: String) {
        update { copy(distanceText = text.filter { it.isDigit() }.take(MAX_DISTANCE_DIGITS)) }
    }

    override fun changeTime(text: String) {
        update { copy(timeText = RowingTimeFormat.sanitizeTimeInput(text)) }
    }

    private fun update(action: CalculatorState.() -> CalculatorState) {
        changeState(action)
        recalculate()
    }

    private fun recalculate() {
        val current = state
        val recordPace = parsePaceInput(current.recordPaceText)
        val pace = parsePaceInput(current.paceText)
        val percent = RowingTimeFormat.parsePositiveDecimal(current.percentText)
        val watts = parsePositiveDecimal(current.wattsText)
        val distance = current.distanceText.toIntOrNull()?.takeIf { it > 0 }
        val time = parsePaceInput(current.timeText)

        val result = when (current.activeCalculatorMode) {
            CalculatorMode.PERCENT -> percentResult(
                direction = current.direction,
                recordPace = recordPace,
                pace = pace,
                percent = percent,
            )

            CalculatorMode.POWER -> powerResult(
                direction = current.direction,
                pace = pace,
                watts = watts,
            )

            CalculatorMode.DISTANCE -> distanceResult(
                direction = current.direction,
                pace = pace,
                distance = distance,
                time = time,
            )
        }

        changeState {
            copy(
                recordPaceError = paceInputError(
                    text = current.recordPaceText,
                    value = recordPace,
                    error = Res.string.calculator_error_record_pace
                ),
                paceError = paceInputError(
                    text = current.paceText,
                    value = pace,
                    error = Res.string.calculator_error_pace
                ),
                percentError = decimalInputError(
                    text = current.percentText,
                    value = percent,
                    error = Res.string.calculator_error_percent
                ),
                wattsError = decimalInputError(
                    text = current.wattsText,
                    value = watts,
                    error = Res.string.calculator_error_watts
                ),
                distanceError = UiText.of(Res.string.calculator_error_distance).takeIf {
                    current.distanceText.isNotBlank() && distance == null
                },
                timeError = paceInputError(
                    text = current.timeText,
                    value = time,
                    error = Res.string.calculator_error_time
                ),
                result = result,
            )
        }
    }

    private fun percentResult(
        direction: CalculatorDirection,
        recordPace: Long?,
        pace: Long?,
        percent: Double?,
    ): CalculatorResult? = when (direction) {
        CalculatorDirection.FORWARD -> (if (recordPace != null && pace != null) {
            PersonalBestPercent.percentFromPaces(
                recordPaceMillis = recordPace,
                paceMillis = pace,
            )
        } else {
            null
        })?.let { percentOfBest ->
            CalculatorResult(
                primary = PersonalBestPercent.format(percent = percentOfBest),
                primaryUnit = null,
                rows = derivedRows(
                    pace = pace,
                    includePower = true
                ),
            )
        }

        CalculatorDirection.REVERSE -> paceResult(
            pace = if (recordPace != null && percent != null) {
                PersonalBestPercent.paceFromPercent(
                    recordPaceMillis = recordPace,
                    percent = percent,
                )
            } else {
                null
            }
        )
    }

    private fun powerResult(
        direction: CalculatorDirection,
        pace: Long?,
        watts: Double?,
    ): CalculatorResult? = when (direction) {
        CalculatorDirection.FORWARD -> pace?.let { RowingPower.wattsFromPaceRowErg(paceMillis = it) }?.let { power ->
            CalculatorResult(
                primary = power.toString(),
                primaryUnit = UiText.of(Res.string.calculator_unit_watts),
                rows = derivedRows(
                    pace = pace,
                    includePower = false
                ),
            )
        }

        CalculatorDirection.REVERSE -> paceResult(pace = watts?.let { RowingPower.paceMillisFromWatts(watts = it) })
    }

    private fun distanceResult(
        direction: CalculatorDirection,
        pace: Long?,
        distance: Int?,
        time: Long?,
    ): CalculatorResult? = when (direction) {
        CalculatorDirection.FORWARD -> (if (pace != null && distance != null) {
            RowingTimeFormat.timeMillisForDistance(
                paceMillis = pace,
                distanceMeters = distance,
            )
        } else {
            null
        })?.let { time ->
            CalculatorResult(
                primary = RowingTimeFormat.formatDuration(time),
                primaryUnit = null,
                rows = derivedRows(
                    pace = pace,
                    includePower = true
                ),
            )
        }

        CalculatorDirection.REVERSE -> (if (pace != null && time != null) {
            RowingTimeFormat.distanceMetersForTime(
                paceMillis = pace,
                timeMillis = time,
            )?.toString()
        } else {
            null
        })?.let { distance ->
            CalculatorResult(
                primary = distance,
                primaryUnit = UiText.of(Res.string.calculator_unit_meters),
                rows = derivedRows(
                    pace = pace,
                    includePower = true
                ),
            )
        }
    }

    private fun paceResult(pace: Long?) = pace?.let {
        CalculatorResult(
            primary = RowingTimeFormat.formatDuration(timeMillis = pace),
            primaryUnit = UiText.of(Res.string.calculator_unit_pace),
            rows = derivedRows(
                pace = pace,
                includePower = true
            ),
        )
    }

    private fun derivedRows(
        pace: Long?,
        includePower: Boolean
    ): List<CalculatorResultRow> {
        if (pace == null) return emptyList()
        val rows = mutableListOf<CalculatorResultRow>()
        RowingTimeFormat.speedKmh(paceMillis = pace)?.let { speed ->
            rows += CalculatorResultRow(
                label = UiText.of(Res.string.calculator_metric_speed),
                value = formatTenths(speed),
            )
        }
        if (includePower) {
            RowingPower.wattsFromPaceRowErg(paceMillis = pace)?.let { watts ->
                rows += CalculatorResultRow(
                    label = UiText.of(Res.string.calculator_metric_power),
                    value = watts.toString(),
                )
            }
        }
        return rows
    }

    private fun parsePaceInput(text: String): Long? =
        RowingTimeFormat.parseTimeInput(text)?.takeIf { it > 0 }

    private fun paceInputError(
        text: String,
        value: Long?,
        error: StringResource,
    ): UiText? = if (text.isNotBlank() && value == null) UiText.of(error) else null

    private fun decimalInputError(
        text: String,
        value: Double?,
        error: StringResource,
    ): UiText? = if (text.isNotBlank() && value == null) UiText.of(error) else null

    private fun sanitizeDecimalInput(text: String): String {
        val result = StringBuilder()
        var hasSeparator = false
        text.forEach { symbol ->
            when {
                symbol.isDigit() -> result.append(symbol)
                (symbol == '.' || symbol == ',') && !hasSeparator -> {
                    hasSeparator = true
                    result.append('.')
                }
            }
        }
        return result.toString()
    }

    companion object {

        private const val MAX_DISTANCE_DIGITS = 6
    }
}