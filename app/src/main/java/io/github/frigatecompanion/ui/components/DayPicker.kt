package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale


fun formatMonth(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())).replaceFirstChar { it.uppercase() }

/**
 * Faixa horizontal com os dias do mês do dia selecionado.
 * Dias futuros ficam apagados; dias com gravação ganham um ponto; o selecionado é sublinhado.
 */
@Composable
fun DayStrip(
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    val month = YearMonth.from(selected)
    val days = remember(month) { (1..month.lengthOfMonth()).map { month.atDay(it) } }
    val state = rememberLazyListState()

    // Mantém o dia selecionado visível, com alguns dias anteriores à esquerda.
    LaunchedEffect(selected) {
        state.animateScrollToItem((selected.dayOfMonth - 5).coerceAtLeast(0))
    }

    Column(modifier) {
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 8.dp)) {
            items(days, key = { it.toEpochDay() }) { day ->
                val future = day.isAfter(today)
                val isSelected = day == selected
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(
                            selected = isSelected,
                            enabled = !future,
                            role = Role.Tab,
                            onClick = { onSelect(day) },
                        )
                        .padding(top = 10.dp, bottom = 6.dp),
                ) {
                    Text(
                        "${day.dayOfMonth}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            future -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    // Só o indicador do dia escolhido; dias com gravação aparecem no calendário.
                    Box(
                        Modifier
                            .size(width = 22.dp, height = 3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider()
    }
}

/** Calendário de um mês com os dias que têm gravação marcados por um ponto. */
@Composable
fun MonthCalendar(
    selected: LocalDate,
    markedDays: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    var month by remember(selected) { mutableStateOf(YearMonth.from(selected)) }
    // Domingo a sábado, com as iniciais do idioma do app.
    val weekdays = remember {
        (0L..6L).map { java.time.DayOfWeek.SUNDAY.plus(it).getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()) }
    }

    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month = month.minusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.previous_month))
            }
            Text(
                formatMonth(month),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { month = month.plusMonths(1) },
                enabled = month < YearMonth.from(today),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.next_month))
            }
        }
        Row(Modifier.padding(vertical = 8.dp)) {
            weekdays.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        HorizontalDivider()

        // Domingo como primeiro dia da semana.
        val offset = month.atDay(1).dayOfWeek.value % 7
        val length = month.lengthOfMonth()
        val rows = (offset + length + 6) / 7
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0 until rows) {
                Row {
                    for (col in 0 until 7) {
                        val dayNumber = row * 7 + col - offset + 1
                        if (dayNumber in 1..length) {
                            val day = month.atDay(dayNumber)
                            CalendarDay(
                                day = day,
                                selected = day == selected,
                                marked = day in markedDays,
                                enabled = !day.isAfter(today),
                                onClick = { onSelect(day) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.day_with_recording),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CalendarDay(
    day: LocalDate,
    selected: Boolean,
    marked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primary else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${day.dayOfMonth}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    selected -> colors.onPrimary
                    !enabled -> colors.onSurface.copy(alpha = 0.3f)
                    else -> colors.onSurface
                },
            )
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            !marked -> Color.Transparent
                            selected -> colors.onPrimary
                            else -> colors.primary
                        },
                    ),
            )
        }
    }
}
