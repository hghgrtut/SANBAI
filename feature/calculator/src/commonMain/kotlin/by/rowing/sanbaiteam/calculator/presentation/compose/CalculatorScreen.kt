package by.rowing.sanbaiteam.calculator.presentation.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import by.rowing.sanbaiteam.calculator.presentation.CalculatorActions
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorDirection
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorResult
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorState
import by.rowing.sanbaiteam.calculator.presentation.models.CalculatorMode
import by.rowing.sanbaiteam.calculator.presentation.CalculatorViewModel
import by.rowing.sanbaiteam.calculator.resources.Res
import by.rowing.sanbaiteam.calculator.resources.calculator_direction_pace_to_percent
import by.rowing.sanbaiteam.calculator.resources.calculator_direction_pace_to_power
import by.rowing.sanbaiteam.calculator.resources.calculator_direction_pace_to_time
import by.rowing.sanbaiteam.calculator.resources.calculator_direction_percent_to_pace
import by.rowing.sanbaiteam.calculator.resources.calculator_direction_power_to_pace
import by.rowing.sanbaiteam.calculator.resources.calculator_direction_time_to_distance
import by.rowing.sanbaiteam.calculator.resources.calculator_distance_label
import by.rowing.sanbaiteam.calculator.resources.calculator_distance_placeholder
import by.rowing.sanbaiteam.calculator.resources.calculator_distance_preset
import by.rowing.sanbaiteam.calculator.resources.calculator_pace_label
import by.rowing.sanbaiteam.calculator.resources.calculator_pace_placeholder
import by.rowing.sanbaiteam.calculator.resources.calculator_percent_label
import by.rowing.sanbaiteam.calculator.resources.calculator_percent_placeholder
import by.rowing.sanbaiteam.calculator.resources.calculator_record_pace_label
import by.rowing.sanbaiteam.calculator.resources.calculator_result_label
import by.rowing.sanbaiteam.calculator.resources.calculator_subtitle
import by.rowing.sanbaiteam.calculator.resources.calculator_time_label
import by.rowing.sanbaiteam.calculator.resources.calculator_time_placeholder
import by.rowing.sanbaiteam.calculator.resources.calculator_title
import by.rowing.sanbaiteam.calculator.resources.calculator_tool_distance
import by.rowing.sanbaiteam.calculator.resources.calculator_tool_percent
import by.rowing.sanbaiteam.calculator.resources.calculator_tool_power
import by.rowing.sanbaiteam.calculator.resources.calculator_watts_label
import by.rowing.sanbaiteam.calculator.resources.calculator_watts_placeholder
import by.rowing.sanbaiteam.uikit.component.Chip
import by.rowing.sanbaiteam.uikit.component.ChipRow
import by.rowing.sanbaiteam.uikit.component.DataCard
import by.rowing.sanbaiteam.uikit.component.MetricRow
import by.rowing.sanbaiteam.uikit.component.SimpleTopAppBar
import by.rowing.sanbaiteam.uikit.component.TextField
import by.rowing.sanbaiteam.uikit.component.UiText
import by.rowing.sanbaiteam.uikit.component.decimal
import by.rowing.sanbaiteam.uikit.component.number
import by.rowing.sanbaiteam.uikit.component.time
import by.rowing.sanbaiteam.uikit.modifier.scaffoldContentInsets
import by.rowing.sanbaiteam.uikit.theme.Spacing
import by.rowing.sanbaiteam.uikit.theme.TypographyPalette
import by.rowing.sanbaiteam.uikit.theme.TypographyPaletteSp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val FIELD_ICON_SIZE = 20.dp
private val RESULT_ANIMATION_OFFSET = 12.dp
private const val RESULT_ANIMATION_DURATION = 260

private val DISTANCE_PRESETS_METERS = listOf(1000, 2000, 5000, 10_000)

@Composable
internal fun CalculatorScreen(viewModel: CalculatorViewModel) {
    CalculatorScreenContent(
        state = viewModel.state,
        actions = viewModel,
    )
}

@Composable
private fun CalculatorScreenContent(
    state: CalculatorState,
    actions: CalculatorActions,
) {
    Scaffold(
        topBar = {
            SimpleTopAppBar(
                title = stringResource(Res.string.calculator_title),
                onNavIconClick = actions::navigateBack,
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .scaffoldContentInsets(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.M),
            verticalArrangement = Arrangement.spacedBy(Spacing.M),
        ) {
            Text(
                text = stringResource(Res.string.calculator_subtitle),
                style = TypographyPalette.Body2Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            CalculatorModeSelector(
                selectedTool = state.activeCalculatorMode,
                actions = actions,
            )

            CalculatorDirectionSelector(
                mode = state.activeCalculatorMode,
                selectedDirection = state.direction,
                actions = actions,
            )

            CalculatorInputs(
                state = state,
                actions = actions,
            )

            CalculatorResultCard(result = state.result)
        }
    }
}

@Composable
private fun CalculatorModeSelector(
    selectedTool: CalculatorMode,
    actions: CalculatorActions,
) {
    ChipRow(contentPadding = PaddingValues()) {
        CalculatorMode.entries.forEach { mode ->
            Chip(
                text = stringResource(
                    when (mode) {
                        CalculatorMode.PERCENT -> Res.string.calculator_tool_percent
                        CalculatorMode.POWER -> Res.string.calculator_tool_power
                        CalculatorMode.DISTANCE -> Res.string.calculator_tool_distance
                    }
                ),
                selected = selectedTool == mode,
                onClick = { actions.changeMode(mode) },
            )
        }
    }
}

@Composable
private fun CalculatorDirectionSelector(
    mode: CalculatorMode,
    selectedDirection: CalculatorDirection,
    actions: CalculatorActions,
) {
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = MaterialTheme.colorScheme.primary,
        activeContentColor = MaterialTheme.colorScheme.onPrimary,
        inactiveContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val directions = listOf(
        CalculatorDirection.FORWARD to stringResource(
            when (mode) {
                CalculatorMode.PERCENT -> Res.string.calculator_direction_pace_to_percent
                CalculatorMode.POWER -> Res.string.calculator_direction_pace_to_power
                CalculatorMode.DISTANCE -> Res.string.calculator_direction_pace_to_time
            }
        ),
        CalculatorDirection.REVERSE to stringResource(
            when (mode) {
                CalculatorMode.PERCENT -> Res.string.calculator_direction_percent_to_pace
                CalculatorMode.POWER -> Res.string.calculator_direction_power_to_pace
                CalculatorMode.DISTANCE -> Res.string.calculator_direction_time_to_distance
            }
        ),
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        directions.forEachIndexed { index, (direction, title) ->
            SegmentedButton(
                selected = selectedDirection == direction,
                onClick = { actions.changeDirection(direction) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = directions.size,
                ),
                colors = colors,
                modifier = Modifier.weight(1f),
                label = {
                    Text(
                        text = title,
                        style = TypographyPalette.Body2Medium,
                    )
                },
            )
        }
    }
}

@Composable
private fun CalculatorInputs(
    state: CalculatorState,
    actions: CalculatorActions,
) {
    when (state.activeCalculatorMode) {
        CalculatorMode.PERCENT -> {
            PaceInput(
                value = state.recordPaceText,
                label = Res.string.calculator_record_pace_label,
                placeholder = Res.string.calculator_pace_placeholder,
                error = state.recordPaceError,
                onValueChange = actions::changeRecordPace,
            )
            when (state.direction) {
                CalculatorDirection.FORWARD -> PaceField(
                    value = state.paceText,
                    error = state.paceError,
                    onValueChange = actions::changePace,
                )

                CalculatorDirection.REVERSE -> TextField(
                    value = state.percentText,
                    onValueChange = actions::changePercent,
                    label = stringResource(Res.string.calculator_percent_label),
                    placeholder = stringResource(Res.string.calculator_percent_placeholder),
                    leadingIcon = { FieldIcon(icon = Icons.Default.Percent) },
                    keyboardOptions = KeyboardOptions.decimal(imeAction = ImeAction.Done),
                    error = state.percentError != null,
                    supportingText = state.percentError?.resolve(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        CalculatorMode.POWER -> {
            when (state.direction) {
                CalculatorDirection.FORWARD -> PaceField(
                    value = state.paceText,
                    error = state.paceError,
                    onValueChange = actions::changePace,
                )

                CalculatorDirection.REVERSE -> WattsField(
                    value = state.wattsText,
                    error = state.wattsError,
                    onValueChange = actions::changeWatts,
                )
            }
        }

        CalculatorMode.DISTANCE -> {
            PaceField(
                value = state.paceText,
                error = state.paceError,
                onValueChange = actions::changePace,
            )
            when (state.direction) {
                CalculatorDirection.FORWARD -> DistanceField(
                    value = state.distanceText,
                    error = state.distanceError,
                    onValueChange = actions::changeDistance,
                )

                CalculatorDirection.REVERSE -> TextField(
                    value = state.timeText,
                    onValueChange = actions::changeTime,
                    label = stringResource(Res.string.calculator_time_label),
                    placeholder = stringResource(Res.string.calculator_time_placeholder),
                    leadingIcon = { FieldIcon(icon = Icons.Default.Timer) },
                    keyboardOptions = KeyboardOptions.time(imeAction = ImeAction.Done),
                    error = state.timeError != null,
                    supportingText = state.timeError?.resolve(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PaceField(
    value: String,
    error: UiText?,
    onValueChange: (String) -> Unit,
) {
    PaceInput(
        value = value,
        label = Res.string.calculator_pace_label,
        placeholder = Res.string.calculator_pace_placeholder,
        error = error,
        onValueChange = onValueChange,
    )
}

@Composable
private fun PaceInput(
    value: String,
    label: StringResource,
    placeholder: StringResource,
    error: UiText?,
    onValueChange: (String) -> Unit,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(label),
        placeholder = stringResource(placeholder),
        textStyle = TypographyPaletteSp.Body1Regular,
        leadingIcon = { FieldIcon(icon = Icons.Default.Timer) },
        keyboardOptions = KeyboardOptions.time(imeAction = ImeAction.Done),
        error = error != null,
        supportingText = error?.resolve(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WattsField(
    value: String,
    error: UiText?,
    onValueChange: (String) -> Unit,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(Res.string.calculator_watts_label),
        placeholder = stringResource(Res.string.calculator_watts_placeholder),
        keyboardOptions = KeyboardOptions.decimal(imeAction = ImeAction.Done),
        error = error != null,
        supportingText = error?.resolve(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DistanceField(
    value: String,
    error: UiText?,
    onValueChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = stringResource(Res.string.calculator_distance_label),
            placeholder = stringResource(Res.string.calculator_distance_placeholder),
            keyboardOptions = KeyboardOptions.number(imeAction = ImeAction.Done),
            error = error != null,
            supportingText = error?.resolve(),
            modifier = Modifier.fillMaxWidth(),
        )
        ChipRow(contentPadding = PaddingValues()) {
            DISTANCE_PRESETS_METERS.forEach { distance ->
                Chip(
                    text = stringResource(Res.string.calculator_distance_preset, distance),
                    selected = value == distance.toString(),
                    onClick = { onValueChange(distance.toString()) },
                )
            }
        }
    }
}

@Composable
private fun CalculatorResultCard(result: CalculatorResult?) {
    val isVisible = result != null
    val progress by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = RESULT_ANIMATION_DURATION),
        label = "calculatorResultAppearance",
    )
    if (progress <= 0f || result == null) return
    DataCard(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * RESULT_ANIMATION_OFFSET.toPx()
            },
        verticalSpacing = Spacing.S,
    ) {
        Text(
            text = stringResource(Res.string.calculator_result_label),
            style = TypographyPalette.Body2Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.XS),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = result.primary,
                style = TypographyPalette.H1,
                color = MaterialTheme.colorScheme.primary,
            )
            result.primaryUnit?.let { unit ->
                Text(
                    text = unit.resolve(),
                    style = TypographyPalette.Body1Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        result.rows.forEach { row ->
            MetricRow(
                label = row.label.resolve(),
                value = row.value,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FieldIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(FIELD_ICON_SIZE),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}