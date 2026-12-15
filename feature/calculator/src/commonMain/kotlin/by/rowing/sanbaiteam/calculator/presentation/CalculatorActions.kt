package by.rowing.sanbaiteam.calculator.presentation

import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorDirection
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorMode
import by.rowing.sanbaiteam.core.presentation.compose.NavigateBackAware

/** Действия экрана калькулятора; реализуется вьюмоделью. */
internal interface CalculatorActions : NavigateBackAware {

    fun changeMode(calculatorMode: CalculatorMode)

    fun changeDirection(direction: CalculatorDirection)

    fun changeRecordPace(text: String)

    fun changePace(text: String)

    fun changePercent(text: String)

    fun changeWatts(text: String)

    fun changeDistance(text: String)

    fun changeTime(text: String)

    companion object {

        fun empty() = object : CalculatorActions {

            override fun changeMode(calculatorMode: CalculatorMode) {}
            override fun changeDirection(direction: CalculatorDirection) {}
            override fun changeRecordPace(text: String) {}
            override fun changePace(text: String) {}
            override fun changePercent(text: String) {}
            override fun changeWatts(text: String) {}
            override fun changeDistance(text: String) {}
            override fun changeTime(text: String) {}
            override fun navigateBack() {}
        }
    }
}