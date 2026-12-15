package by.rowing.sanbaiteam.calculator.presentation.models

import by.rowing.sanbaiteam.uikit.component.UiText

internal data class CalculatorResult(
    val primary: String,
    val primaryUnit: UiText?,
    val rows: List<CalculatorResultRow>,
)