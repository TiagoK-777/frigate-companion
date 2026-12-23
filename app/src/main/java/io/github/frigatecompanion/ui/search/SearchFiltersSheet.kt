package io.github.frigatecompanion.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.DateRange
import io.github.frigatecompanion.data.SearchFilters
import io.github.frigatecompanion.data.SearchPeriod
import io.github.frigatecompanion.data.SearchSort
import io.github.frigatecompanion.data.TimeRange
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.MonthCalendar
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.SelectOption
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

private enum class SubList { ZONES, SUB_LABELS, PLATES, ATTRIBUTES }

/**
 * "Mais filtros": tudo que a tela Explorar do Frigate oferece além de câmeras e objetos.
 * As mudanças só valem ao tocar em "Aplicar".
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchFiltersSheet(
    state: SearchUiState,
    zones: List<String>,
    onDismiss: () -> Unit,
    onApply: (SearchFilters) -> Unit,
) {
    var draft by remember { mutableStateOf(state.filters) }
    var subList by remember { mutableStateOf<SubList?>(null) }
    var pickDates by remember { mutableStateOf(false) }

    // Mantém na lista o que já está marcado, mesmo que o servidor não devolva mais.
    fun options(known: List<String>, selected: Set<String>, icon: ImageVector, name: (String) -> String = { it }) =
        (known + selected).distinct().map { SelectOption(it, name(it), icon) }
    val zoneOptions = options(zones, draft.zones, Icons.Filled.Place, ::prettyCameraName)
    val subLabelOptions = options(state.knownSubLabels, draft.subLabels, Icons.Filled.Label)
    val plateOptions = options(state.knownPlates, draft.plates, Icons.Filled.Badge)
    val attributeOptions = options(state.knownAttributes, draft.attributes, Icons.Filled.Style)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                stringResource(R.string.more_filters),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                SectionTitle(stringResource(R.string.period))
                ChipFlow {
                    SearchPeriod.entries.reversed().forEach { period ->
                        ChoiceChip(
                            text = stringResource(period.label),
                            selected = draft.dates == null && draft.period == period,
                            onClick = { draft = draft.copy(period = period, dates = null) },
                        )
                    }
                    ChoiceChip(
                        text = draft.dates?.let { formatDates(it) } ?: stringResource(R.string.period_custom),
                        selected = draft.dates != null,
                        onClick = { pickDates = true },
                    )
                }

                SectionTitle(stringResource(R.string.time_of_day))
                TimeRangeRow(draft.time) { draft = draft.copy(time = it) }

                SectionTitle(stringResource(R.string.sort_by))
                ChipFlow {
                    state.sortOptions().forEach { sort ->
                        ChoiceChip(
                            text = state.sortLabel(sort),
                            selected = state.effectiveSort(draft.sort) == sort,
                            onClick = { draft = draft.copy(sort = sort) },
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(top = 16.dp))

                if (zoneOptions.isNotEmpty()) {
                    ListRow(stringResource(R.string.notif_zones), Icons.Filled.Place, zoneOptions, draft.zones) { subList = SubList.ZONES }
                }
                if (subLabelOptions.isNotEmpty()) {
                    ListRow(stringResource(R.string.filter_identified_plural), Icons.Filled.Label, subLabelOptions, draft.subLabels) { subList = SubList.SUB_LABELS }
                }
                if (plateOptions.isNotEmpty()) {
                    ListRow(stringResource(R.string.filter_plates), Icons.Filled.Badge, plateOptions, draft.plates) { subList = SubList.PLATES }
                }
                if (attributeOptions.isNotEmpty()) {
                    ListRow(stringResource(R.string.filter_attributes), Icons.Filled.Style, attributeOptions, draft.attributes) { subList = SubList.ATTRIBUTES }
                }
                HorizontalDivider()

                RangeSection(
                    title = stringResource(R.string.score),
                    value = draft.score,
                    bounds = SearchFilters.SCORE_RANGE,
                    text = formatScoreRange(draft.score),
                ) { draft = draft.copy(score = it) }
                RangeSection(
                    title = stringResource(R.string.estimated_speed),
                    value = draft.speed,
                    bounds = SearchFilters.SPEED_RANGE,
                    text = formatSpeedRange(draft.speed, state.features.imperialUnits),
                ) { draft = draft.copy(speed = it) }

                YesNoRow(stringResource(R.string.has_snapshot), draft.hasSnapshot) { draft = draft.copy(hasSnapshot = it) }
                YesNoRow(stringResource(R.string.has_clip), draft.hasClip) { draft = draft.copy(hasClip = it) }
                if (state.features.plus || draft.submitted != null) {
                    YesNoRow(stringResource(R.string.submitted_to_plus), draft.submitted) { draft = draft.copy(submitted = it) }
                }
            }
            HorizontalDivider()
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(onClick = { draft = draft.withoutMore() }, enabled = draft.hasMore) {
                    Text(stringResource(R.string.clear))
                }
                Button(onClick = { onApply(draft) }) { Text(stringResource(R.string.apply)) }
            }
        }
    }

    when (subList) {
        SubList.ZONES -> SubListSheet(stringResource(R.string.notif_zones), zoneOptions, draft.zones, { subList = null }) { draft = draft.copy(zones = it) }
        SubList.SUB_LABELS -> SubListSheet(stringResource(R.string.filter_identified_plural), subLabelOptions, draft.subLabels, { subList = null }) { draft = draft.copy(subLabels = it) }
        SubList.PLATES -> SubListSheet(stringResource(R.string.filter_plates), plateOptions, draft.plates, { subList = null }) { draft = draft.copy(plates = it) }
        SubList.ATTRIBUTES -> SubListSheet(stringResource(R.string.filter_attributes), attributeOptions, draft.attributes, { subList = null }) { draft = draft.copy(attributes = it) }
        null -> Unit
    }
    if (pickDates) {
        DatesDialog(
            cameras = draft.cameras,
            initial = draft.dates,
            onDismiss = { pickDates = false },
            onConfirm = {
                draft = draft.copy(dates = it, period = SearchPeriod.ALL)
                pickDates = false
            },
        )
    }
}

@Composable
private fun SubListSheet(
    title: String,
    options: List<SelectOption>,
    selected: Set<String>,
    onClose: () -> Unit,
    onChange: (Set<String>) -> Unit,
) {
    MultiSelectSheet(
        title = title,
        options = options,
        selected = selected,
        onDismiss = onClose,
        onApply = {
            onChange(it)
            onClose()
        },
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { content() }
}

@Composable
private fun ChoiceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        modifier = modifier,
    )
}

/** Linha que abre uma lista de seleção; embaixo do nome aparece o que está escolhido. */
@Composable
private fun ListRow(
    title: String,
    icon: ImageVector,
    options: List<SelectOption>,
    selected: Set<String>,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = {
            Text(
                selectedNames(options, selected) ?: stringResource(R.string.all_zones),
                color = if (selected.isEmpty()) Color.Unspecified else MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun RangeSection(title: String, value: IntRange, bounds: IntRange, text: String, onChange: (IntRange) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                if (value == bounds) stringResource(R.string.any_value) else text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (value == bounds) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            )
        }
        RangeSlider(
            value = value.first.toFloat()..value.last.toFloat(),
            onValueChange = { onChange(it.start.roundToInt()..it.endInclusive.roundToInt()) },
            valueRange = bounds.first.toFloat()..bounds.last.toFloat(),
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

/** Sim / Não; tocar de novo no escolhido volta para "tanto faz". */
@Composable
private fun YesNoRow(title: String, value: Boolean?, onChange: (Boolean?) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        listOf(true to R.string.yes, false to R.string.no).forEach { (option, label) ->
            val text = stringResource(label)
            ChoiceChip(
                text = text,
                selected = value == option,
                modifier = Modifier.semantics { contentDescription = "$title: $text" },
            ) { onChange(if (value == option) null else option) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeRangeRow(value: TimeRange?, onChange: (TimeRange?) -> Unit) {
    val start = value?.start ?: LocalTime.MIDNIGHT
    val end = value?.end ?: SearchFilters.LAST_MINUTE
    var editing by remember { mutableStateOf<Boolean?>(null) } // true = início, false = fim

    fun change(newStart: LocalTime, newEnd: LocalTime) {
        val whole = newStart == newEnd || (newStart == LocalTime.MIDNIGHT && newEnd == SearchFilters.LAST_MINUTE)
        onChange(if (whole) null else TimeRange(newStart, newEnd))
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        OutlinedButton(onClick = { editing = true }) {
            Text(stringResource(R.string.label_value, stringResource(R.string.start), start.format(TIME_FORMAT)))
        }
        OutlinedButton(onClick = { editing = false }) {
            Text(stringResource(R.string.label_value, stringResource(R.string.end), end.format(TIME_FORMAT)))
        }
    }
    editing?.let { isStart ->
        TimeDialog(
            title = stringResource(if (isStart) R.string.start else R.string.end),
            initial = if (isStart) start else end,
            onDismiss = { editing = null },
            onConfirm = {
                if (isStart) change(it, end) else change(start, it)
                editing = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    val picker = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Alignment.Center) { TimePicker(picker) }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(picker.hour, picker.minute)) }) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Um dia só (um toque) ou um intervalo (dois toques), no mesmo calendário da Reprodução,
 * com os dias que têm gravação nas câmeras filtradas marcados.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesDialog(cameras: Set<String>, initial: DateRange?, onDismiss: () -> Unit, onConfirm: (DateRange) -> Unit) {
    val api = LocalContext.current.container.api
    var start by remember { mutableStateOf(initial?.start) }
    var end by remember { mutableStateOf(initial?.end) }
    var recordingDays by remember { mutableStateOf(emptySet<LocalDate>()) }
    LaunchedEffect(cameras) {
        recordingDays = try {
            api.getRecordingDays(cameras)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet() // sem as marcas, o calendário continua servindo
        }
    }
    val range = start?.let { DateRange(it, end ?: it) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { range?.let(onConfirm) }, enabled = range != null) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(
                range?.let { formatDates(it) } ?: stringResource(R.string.pick_dates),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            )
            MonthCalendar(
                selected = start,
                rangeEnd = end,
                markedDays = recordingDays,
                onSelect = { day ->
                    val first = start
                    // Com o início marcado, o segundo toque fecha o intervalo; o terceiro recomeça.
                    if (first != null && end == null && day >= first) {
                        end = day
                    } else {
                        start = day
                        end = null
                    }
                },
            )
        }
    }
}

// ---------- Textos dos filtros (folha e resumo na tela) ----------

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

internal fun selectedNames(options: List<SelectOption>, selected: Set<String>): String? =
    selected.takeIf { it.isNotEmpty() }
        ?.map { value -> options.firstOrNull { it.value == value }?.label ?: value }
        ?.sorted()
        ?.joinToString(", ")

internal fun formatDates(range: DateRange): String {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
    return if (range.start == range.end) range.start.format(format) else "${range.start.format(format)} – ${range.end.format(format)}"
}

internal fun formatTimes(range: TimeRange) = "${range.start.format(TIME_FORMAT)} – ${range.end.format(TIME_FORMAT)}"

internal fun formatScoreRange(range: IntRange) = "${range.first}% – ${range.last}%"

internal fun formatSpeedRange(range: IntRange, imperial: Boolean) =
    "${range.first} – ${range.last} ${if (imperial) "mph" else "km/h"}"

/** Sem busca por texto não há relevância: a ordem padrão já é "mais recentes". */
internal fun SearchUiState.sortOptions(): List<SearchSort> =
    if (hasSearch) SearchSort.entries else SearchSort.entries - SearchSort.NEWEST

internal fun SearchUiState.effectiveSort(sort: SearchSort): SearchSort =
    if (!hasSearch && sort == SearchSort.NEWEST) SearchSort.DEFAULT else sort

@Composable
internal fun SearchUiState.sortLabel(sort: SearchSort): String =
    stringResource(if (sort == SearchSort.DEFAULT && !hasSearch) R.string.sort_newest else sort.label)
