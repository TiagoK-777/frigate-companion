package io.github.frigatecompanion.ui.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.NotificationSchedule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek

/**
 * Agenda semanal das notificações: grade de 7 dias x 24 horas. Tocar ou arrastar marca as horas;
 * se o primeiro quadrado tocado já estava marcado, o gesto desmarca. Tocar no dia alterna o dia todo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(onBack: () -> Unit) {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<NotificationSchedule?>(null) }

    LaunchedEffect(Unit) {
        if (draft == null) draft = container.notificationSettings.settings.first().schedule
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Horários") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.Close, contentDescription = "Descartar")
                    }
                },
                actions = {
                    TextButton(
                        enabled = draft != null,
                        onClick = {
                            val schedule = draft ?: return@TextButton
                            scope.launch {
                                container.notificationSettings.update { it.copy(schedule = schedule) }
                                onBack()
                            }
                        },
                    ) { Text("Salvar") }
                },
            )
        },
    ) { padding ->
        val schedule = draft
        if (schedule == null) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            Text(
                describeSchedule(schedule),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            // Atalhos para os casos mais comuns.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Preset("Sempre", schedule, NotificationSchedule.ALWAYS) { draft = it }
                Preset("Noite (22h às 6h)", schedule, NotificationSchedule.everyDay(22, 6)) { draft = it }
                Preset("Fora do expediente", schedule, offHours()) { draft = it }
                Preset("Limpar", schedule, NotificationSchedule.NEVER) { draft = it }
            }

            WeekGrid(
                schedule = schedule,
                onChange = { draft = it },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 16.dp, bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun Preset(
    label: String,
    current: NotificationSchedule,
    value: NotificationSchedule,
    onSelect: (NotificationSchedule) -> Unit,
) {
    FilterChip(
        selected = current == value,
        onClick = { onSelect(value) },
        label = { Text(label) },
    )
}

/** Fora do horário comercial: dias úteis antes das 8h e depois das 18h, e o fim de semana inteiro. */
private fun offHours(): NotificationSchedule {
    val business = NotificationSchedule.weekdays(8, 18)
    return NotificationSchedule(business.hours.map { it.inv() and NotificationSchedule.ALL_DAY })
}

private val LABEL_WIDTH = 40.dp

@Composable
private fun WeekGrid(
    schedule: NotificationSchedule,
    onChange: (NotificationSchedule) -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = DayOfWeek.entries // segunda a domingo
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.surfaceContainerHighest
    val gap = with(LocalDensity.current) { 2.dp.toPx() }
    val radius = with(LocalDensity.current) { 4.dp.toPx() }

    // Lido dentro do gesto: precisa ser o valor mais recente, não o da composição em que o gesto começou.
    val current by rememberUpdatedState(schedule)
    val change by rememberUpdatedState(onChange)

    Column(modifier) {
        // Cabeçalho: cada dia alterna o dia inteiro.
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(LABEL_WIDTH))
            days.forEach { day ->
                val full = schedule.hours[day.value - 1] == NotificationSchedule.ALL_DAY
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .toggleable(value = full, role = Role.Checkbox) { on ->
                            var s = current
                            for (h in 0 until 24) s = s.with(day, h, on)
                            change(s)
                        },
                ) {
                    Text(
                        day.shortName,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (full) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            // Horas: rótulo a cada 3 h, alinhado ao topo da linha.
            Column(Modifier.width(LABEL_WIDTH).fillMaxHeight()) {
                for (h in 0 until 24) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                        if (h % 3 == 0) {
                            Text(
                                "%02dh".format(h),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }
                }
            }

            Canvas(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { contentDescription = "Grade de horários. ${describeSchedule(schedule)}" }
                    .pointerInput(Unit) {
                        fun cellAt(o: Offset, size: IntSize): Pair<DayOfWeek, Int>? {
                            if (o.x < 0 || o.y < 0 || o.x >= size.width || o.y >= size.height) return null
                            val col = (o.x / (size.width / 7f)).toInt().coerceIn(0, 6)
                            val row = (o.y / (size.height / 24f)).toInt().coerceIn(0, 23)
                            return days[col] to row
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val start = cellAt(down.position, size) ?: return@awaitEachGesture
                            // O primeiro quadrado decide: marcado -> o gesto desmarca; vazio -> marca.
                            val paint = !current.isActive(start.first, start.second)
                            change(current.with(start.first, start.second, paint))
                            down.consume()
                            drag(down.id) { move ->
                                cellAt(move.position, size)?.let { (day, hour) ->
                                    val next = current.with(day, hour, paint)
                                    if (next != current) change(next)
                                }
                                move.consume()
                            }
                        }
                    },
            ) {
                val cellW = size.width / 7f
                val cellH = size.height / 24f
                for ((col, day) in days.withIndex()) {
                    for (h in 0 until 24) {
                        drawRoundRect(
                            color = if (schedule.isActive(day, h)) active else inactive,
                            topLeft = Offset(col * cellW + gap / 2, h * cellH + gap / 2),
                            size = Size(cellW - gap, cellH - gap),
                            cornerRadius = CornerRadius(radius),
                        )
                    }
                }
            }
        }
    }
}
