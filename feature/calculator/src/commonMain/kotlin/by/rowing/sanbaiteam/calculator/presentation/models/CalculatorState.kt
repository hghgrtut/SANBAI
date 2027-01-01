package by.rowing.sanbaiteam.calculator.presentation.models

import by.rowing.sanbaiteam.uikit.component.UiText

internal data class CalculatorState(
    val activeCalculatorMode: CalculatorMode = CalculatorMode.PERCENT,
    val direction: CalculatorDirection = CalculatorDirection.FORWARD,
    val recordPaceText: String = "",
    val paceText: String = "",
    val percentText: String = "",
    val wattsText: String = "",
    val distanceText: String = "",
    val timeText: String = "",
    val recordPaceError: UiText? = null,
    val paceError: UiText? = null,
    val percentError: UiText? = null,
    val wattsError: UiText? = null,
    val distanceError: UiText? = null,
    val timeError: UiText? = null,
    val result: CalculatorResult? = null,
)