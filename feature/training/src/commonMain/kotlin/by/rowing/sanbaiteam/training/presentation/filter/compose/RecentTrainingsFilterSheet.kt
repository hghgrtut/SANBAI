package by.rowing.sanbaiteam.training.presentation.filter.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import by.rowing.sanbaiteam.athlete.data.model.AthleteItemModel
import by.rowing.sanbaiteam.core.annotation.AllowDetektPublic
import by.rowing.sanbaiteam.core.util.RowingTimeFormat
import by.rowing.sanbaiteam.training.data.dashboard.RecentTrainingsFilter
import by.rowing.sanbaiteam.training.data.dashboard.toRecentTrainingsFilter
import by.rowing.sanbaiteam.training.data.dashboard.toTrainingFilter
import by.rowing.sanbaiteam.training.data.entity.TrainingPieceType
import by.rowing.sanbaiteam.training.presentation.filter.TrainingFilter
import by.rowing.sanbaiteam.training.presentation.filter.TrainingFilterParameter
import by.rowing.sanbaiteam.training.presentation.filter.TrainingFilterTimeParser
import by.rowing.sanbaiteam.training.resources.Res
import by.rowing.sanbaiteam.training.resources.training_filter_clear_parameter
import by.rowing.sanbaiteam.training.resources.training_filter_distance_invalid
import by.rowing.sanbaiteam.training.resources.training_filter_distance_placeholder_from
import by.rowing.sanbaiteam.training.resources.training_filter_distance_placeholder_to
import by.rowing.sanbaiteam.training.resources.training_filter_no_athletes
import by.rowing.sanbaiteam.training.resources.training_filter_piece_distance
import by.rowing.sanbaiteam.training.resources.training_filter_piece_time
import by.rowing.sanbaiteam.training.resources.training_filter_range_order_invalid
import by.rowing.sanbaiteam.training.resources.training_filter_time_invalid
import by.rowing.sanbaiteam.training.resources.training_filter_time_placeholder_from
import by.rowing.sanbaiteam.training.resources.training_filter_time_placeholder_to
import by.rowing.sanbaiteam.training.resources.training_filters_apply
import by.rowing.sanbaiteam.training.resources.training_filters_reset_all
import by.rowing.sanbaiteam.training.resources.training_recent_filter_subtitle
import by.rowing.sanbaiteam.training.resources.training_recent_filter_title
import by.rowing.sanbaiteam.uikit.component.BottomSheet
import by.rowing.sanbaiteam.uikit.component.Chip
import by.rowing.sanbaiteam.uikit.component.ChipRow
import by.rowing.sanbaiteam.uikit.component.MultiSelectList
import by.rowing.sanbaiteam.uikit.component.RangeFields
import by.rowing.sanbaiteam.uikit.component.button.Button
import by.rowing.sanbaiteam.uikit.component.button.ButtonSize
import by.rowing.sanbaiteam.uikit.theme.Spacing
import org.jetbrains.compose.resources.stringResource

private val RECENT_FILTER_PARAMETERS = listOf(
    TrainingFilterParameter.ATHLETES,
    TrainingFilterParameter.TRAINING_TYPE,
    TrainingFilterParameter.PIECE_TIME,
    TrainingFilterParameter.PIECE_DISTANCE,
)

private val LIST_MAX_HEIGHT = 240.dp

/**
 * Кнопка фильтра блока «Последние тренировки» в заголовке секции главного экрана.
 *
 * @param activeCount число активных параметров: показывается бейджем.
 */
@AllowDetektPublic
@Composable
fun RecentTrainingsFilterAction(
    activeCount: Int,
    onClick: () -> Unit,
) {
    TrainingFilterActionButton(
        activeCount = activeCount,
        showFilters = false,
        onToggle = onClick,
    )
}

/**
 * Упрощённая шторка фильтра последних тренировок.
 *
 * Черновик фильтра живёт внутри шторки: «Применить» сохраняет его, «Сбросить всё» сразу очищает
 * сохранённый фильтр, закрытие без применения отбрасывает изменения.
 */
@AllowDetektPublic
@Composable
fun RecentTrainingsFilterSheet(
    filter: RecentTrainingsFilter,
    athleteCatalog: List<AthleteItemModel>,
    onDismiss: () -> Unit,
    onApply: (RecentTrainingsFilter) -> Unit,
    onReset: () -> Unit,
) {
    var draft by remember(filter) { mutableStateOf(filter.toTrainingFilter()) }
    var expandedParameter by remember(filter) { mutableStateOf<TrainingFilterParameter?>(null) }
    val athleteNames = remember(athleteCatalog) {
        athleteCatalog.associate { athlete -> athlete.id to athlete.name }
    }

    BottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.training_recent_filter_title),
        subtitle = stringResource(Res.string.training_recent_filter_subtitle),
        footer = {
            RecentFilterFooter(
                onReset = {
                    draft = TrainingFilter()
                    expandedParameter = null
                    onReset()
                },
                onApply = { onApply(draft.toRecentTrainingsFilter()) },
            )
        },
    ) {
        RecentFilterParameters(
            filter = draft,
            athleteNames = athleteNames,
            onParameterClick = { parameter ->
                expandedParameter = if (expandedParameter == parameter) null else parameter
            },
            onParameterClear = { parameter ->
                draft = draft.without(parameter)
                expandedParameter = null
            },
        )
        RecentFilterEditor(
            parameter = expandedParameter,
            filter = draft,
            athleteCatalog = athleteCatalog,
            onFilterChange = { updated -> draft = updated },
        )
    }
}

@Composable
private fun RecentFilterParameters(
    filter: TrainingFilter,
    athleteNames: Map<Long, String>,
    onParameterClick: (TrainingFilterParameter) -> Unit,
    onParameterClear: (TrainingFilterParameter) -> Unit,
) {
    ChipRow(contentPadding = PaddingValues(0.dp)) {
        for (parameter in RECENT_FILTER_PARAMETERS) {
            val active = filter.isActive(parameter)
            Chip(
                text = parameter.chipLabel(
                    filter = filter,
                    athleteNames = athleteNames,
                ),
                selected = active,
                onClick = { onParameterClick(parameter) },
                onClearClick = if (active) {
                    { onParameterClear(parameter) }
                } else {
                    null
                },
                clearContentDescription = stringResource(Res.string.training_filter_clear_parameter),
            )
        }
    }
}

@Composable
private fun RecentFilterEditor(
    parameter: TrainingFilterParameter?,
    filter: TrainingFilter,
    athleteCatalog: List<AthleteItemModel>,
    onFilterChange: (TrainingFilter) -> Unit,
) {
    when (parameter) {
        TrainingFilterParameter.ATHLETES -> RecentAthletesEditor(
            filter = filter,
            athleteCatalog = athleteCatalog,
            onAthleteIdsChange = { athleteIds -> onFilterChange(filter.copy(athleteIds = athleteIds)) },
        )

        TrainingFilterParameter.TRAINING_TYPE -> RecentTrainingTypesEditor(
            selectedTypes = filter.trainingTypes,
            onTypesChange = { types -> onFilterChange(filter.copy(trainingTypes = types)) },
        )

        TrainingFilterParameter.PIECE_TIME -> RecentPieceTimeEditor(
            range = filter.pieceTimeRange,
            onRangeChange = { range -> onFilterChange(filter.copy(pieceTimeRange = range)) },
        )

        TrainingFilterParameter.PIECE_DISTANCE -> RecentPieceDistanceEditor(
            range = filter.pieceDistanceRange,
            onRangeChange = { range -> onFilterChange(filter.copy(pieceDistanceRange = range)) },
        )

        TrainingFilterParameter.LACTATE,
        TrainingFilterParameter.DATE,
        null -> Unit
    }
}

@Composable
private fun RecentFilterFooter(
    onReset: () -> Unit,
    onApply: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onReset,
            modifier = Modifier.weight(weight = 1f),
        ) { Text(text = stringResource(Res.string.training_filters_reset_all)) }
        Button(
            modifier = Modifier.weight(weight = 1f),
            text = stringResource(Res.string.training_filters_apply),
            debounceClick = onApply,
            size = ButtonSize.SMALL,
        )
    }
}

@Composable
private fun RecentAthletesEditor(
    filter: TrainingFilter,
    athleteCatalog: List<AthleteItemModel>,
    onAthleteIdsChange: (Set<Long>) -> Unit,
) {
    MultiSelectList(
        items = athleteCatalog,
        selectedItems = athleteCatalog.filter { athlete -> athlete.id in filter.athleteIds }.toSet(),
        onItemToggle = { athlete -> onAthleteIdsChange(filter.athleteIds.toggle(athlete.id)) },
        itemLabel = { athlete -> athlete.name },
        itemKey = { athlete -> athlete.id },
        maxHeight = LIST_MAX_HEIGHT,
        emptyText = stringResource(Res.string.training_filter_no_athletes),
    )
}

@Composable
private fun RecentTrainingTypesEditor(
    selectedTypes: Set<TrainingPieceType>,
    onTypesChange: (Set<TrainingPieceType>) -> Unit,
) {
    val labels = trainingTypeLabels()

    MultiSelectList(
        items = TrainingPieceType.entries,
        selectedItems = selectedTypes,
        onItemToggle = { type -> onTypesChange(selectedTypes.toggle(type)) },
        itemLabel = { type -> labels.getValue(type) },
        itemKey = { type -> type.name },
        maxHeight = LIST_MAX_HEIGHT,
    )
}

@Composable
private fun RecentPieceTimeEditor(
    range: LongRange?,
    onRangeChange: (LongRange?) -> Unit,
) {
    var from by remember {
        mutableStateOf(range?.first?.let(RowingTimeFormat::formatDurationMmSs).orEmpty())
    }
    var to by remember {
        mutableStateOf(range?.last?.let(RowingTimeFormat::formatDurationMmSs).orEmpty())
    }

    val fromMillis = TrainingFilterTimeParser.parseMillis(from)
    val toMillis = TrainingFilterTimeParser.parseMillis(to)
    val bothFilled = from.isNotBlank() && to.isNotBlank()
    val error = when {
        !bothFilled -> null
        fromMillis == null || toMillis == null -> stringResource(Res.string.training_filter_time_invalid)
        fromMillis > toMillis -> stringResource(Res.string.training_filter_range_order_invalid)
        else -> null
    }

    RangeFields(
        fromValue = from,
        onFromValueChange = { value ->
            from = value
            onRangeChange(
                resolveTimeRange(
                    from = value,
                    to = to
                )
            )
        },
        toValue = to,
        onToValueChange = { value ->
            to = value
            onRangeChange(
                resolveTimeRange(
                    from = from,
                    to = value
                )
            )
        },
        label = stringResource(Res.string.training_filter_piece_time),
        fromPlaceholder = stringResource(Res.string.training_filter_time_placeholder_from),
        toPlaceholder = stringResource(Res.string.training_filter_time_placeholder_to),
        isError = error != null,
        supportingText = error,
    )
}

@Composable
private fun RecentPieceDistanceEditor(
    range: IntRange?,
    onRangeChange: (IntRange?) -> Unit,
) {
    var from by remember { mutableStateOf(range?.first?.toString().orEmpty()) }
    var to by remember { mutableStateOf(range?.last?.toString().orEmpty()) }

    val fromMeters = from.toIntOrNull()?.takeIf { meters -> meters >= 0 }
    val toMeters = to.toIntOrNull()?.takeIf { meters -> meters >= 0 }
    val bothFilled = from.isNotBlank() && to.isNotBlank()
    val error = when {
        !bothFilled -> null
        fromMeters == null || toMeters == null -> stringResource(Res.string.training_filter_distance_invalid)
        fromMeters > toMeters -> stringResource(Res.string.training_filter_range_order_invalid)
        else -> null
    }

    RangeFields(
        fromValue = from,
        onFromValueChange = { value ->
            from = value
            onRangeChange(
                resolveDistanceRange(
                    from = value,
                    to = to
                )
            )
        },
        toValue = to,
        onToValueChange = { value ->
            to = value
            onRangeChange(
                resolveDistanceRange(
                    from = from,
                    to = value
                )
            )
        },
        label = stringResource(Res.string.training_filter_piece_distance),
        fromPlaceholder = stringResource(Res.string.training_filter_distance_placeholder_from),
        toPlaceholder = stringResource(Res.string.training_filter_distance_placeholder_to),
        isError = error != null,
        supportingText = error,
    )
}

private fun resolveTimeRange(
    from: String,
    to: String,
): LongRange? {
    val fromMillis = TrainingFilterTimeParser.parseMillis(from) ?: return null
    val toMillis = TrainingFilterTimeParser.parseMillis(to) ?: return null
    return if (fromMillis <= toMillis) fromMillis..toMillis else null
}

private fun resolveDistanceRange(
    from: String,
    to: String,
): IntRange? {
    if (from.isBlank() || to.isBlank()) return null
    val fromMeters = from.toIntOrNull()?.takeIf { meters -> meters >= 0 } ?: return null
    val toMeters = to.toIntOrNull()?.takeIf { meters -> meters >= 0 } ?: return null
    return if (fromMeters <= toMeters) fromMeters..toMeters else null
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value