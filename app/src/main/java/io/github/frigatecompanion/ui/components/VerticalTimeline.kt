package io.github.frigatecompanion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.annotation.StringRes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.frigatecompanion.R
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.RecordingRange
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.floor
import kotlin.math.roundToInt

/** Altura do trecho visível: de 10 min a 24 h (pinça na linha do tempo). */
private const val MIN_SPAN = 10 * 60.0
private const val MAX_SPAN = 24 * 3_600.0
private const val DEFAULT_SPAN = 3_600.0

/** Limites do trecho a baixar: o Frigate monta o clipe na hora, e trechos longos demoram. */
const val MIN_CLIP = 5.0
const val MAX_CLIP = 30 * 60.0

/** Intervalos possíveis entre as marcas de horário, em segundos. */
private val TICK_STEPS = listOf(60, 300, 600, 900, 1_800, 3_600, 7_200, 10_800, 21_600)

private val LINE_Y = 36.dp // linha fixa do instante em reprodução
private val TRACK_X = 64.dp
private val CARD_HEIGHT = 64.dp
private val CARD_GAP = 6.dp
private val labelFormat = DateTimeFormatter.ofPattern("HH:mm")

/** Eventos próximos demais para caberem separados viram um card só, com o total. */
private data class Cluster(val lead: FrigateEvent, val count: Int)

/**
 * Linha do tempo vertical do dia: o mais recente fica em cima e uma linha fixa no topo marca o
 * instante em reprodução. Arrastar rola o tempo por baixo da linha; ao parar, o vídeo vai para
 * aquele horário. As miniaturas dos eventos ficam presas no horário em que aconteceram.
 * Pinça muda a escala (10 min a 24 h na altura da tela). Com [selection], mostra a faixa do
 * trecho a baixar, com alças de início e fim que se arrastam pela linha do tempo.
 *
 * @param playhead instante em reprodução, em segundos Unix (null = nenhum)
 * @param onSeek recebe o instante escolhido ao soltar ou tocar
 * @param onScrub instante sob o dedo enquanto o usuário rola ou arrasta a agulha (null ao soltar),
 *   para mostrar a prévia; vem antes do [onSeek] ao soltar
 */
@Composable
fun VerticalTimeline(
    dayStart: Double,
    dayEnd: Double,
    events: List<FrigateEvent>,
    recordings: List<RecordingRange>,
    playhead: Double?,
    thumbnailUrl: (FrigateEvent) -> String,
    onSeek: (Double) -> Unit,
    onEventClick: (FrigateEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** Trecho marcado para baixar (início, fim), com alças arrastáveis; null = sem seleção. */
    selection: Pair<Double, Double>? = null,
    onSelectionChange: (start: Double, end: Double) -> Unit = { _, _ -> },
    onScrub: (Double?) -> Unit = {},
) {
    val density = LocalDensity.current
    var span by rememberSaveable { mutableDoubleStateOf(DEFAULT_SPAN) }
    // Instante sob a linha enquanto o usuário rola (null = acompanha a reprodução).
    var dragCursor by remember { mutableStateOf<Double?>(null) }
    // Deslocamento da agulha enquanto o usuário a arrasta, em pixels a partir da linha fixa.
    var needleOffset by remember { mutableFloatStateOf(0f) }
    var needleDragging by remember { mutableStateOf(false) }
    val currentPlayhead by rememberUpdatedState(playhead)
    val seek by rememberUpdatedState(onSeek)
    val currentSelection by rememberUpdatedState(selection)
    val selecting = selection != null
    LaunchedEffect(selecting) {
        val sel = selection
        if (sel != null) span = ((sel.second - sel.first) * 5).coerceIn(MIN_SPAN, MAX_SPAN)
    }
    val selectionChange by rememberUpdatedState(onSelectionChange)

    fun latest() = minOf(dayEnd, Instant.now().epochSecond.toDouble())
    fun cursor() = (dragCursor ?: currentPlayhead ?: latest()).coerceIn(dayStart, maxOf(dayStart, latest()))

    BoxWithConstraints(modifier.clipToBounds()) {
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val pps = heightPx / span.toFloat() // pixels por segundo
        val lineY = with(density) { LINE_Y.toPx() }
        val trackX = with(density) { TRACK_X.toPx() }
        val cardHeight = with(density) { CARD_HEIGHT.toPx() }
        val currentPps by rememberUpdatedState(pps)
        val cardWidth = maxWidth - TRACK_X - 36.dp

        /** Posição vertical de um instante: o cursor fica na linha; o mais antigo, embaixo. */
        fun yOf(t: Double) = lineY + ((cursor() - t) * pps).toFloat()

        val scrollState = rememberScrollableState { delta ->
            val base = dragCursor ?: cursor()
            // Arrastar para baixo traz o que é mais recente para a linha.
            val next = (base + delta / currentPps).coerceIn(dayStart, maxOf(dayStart, latest()))
            dragCursor = next
            ((next - base) * currentPps).toFloat()
        }
        LaunchedEffect(scrollState.isScrollInProgress) {
            if (!scrollState.isScrollInProgress) {
                dragCursor?.let(seek)
                dragCursor = null
            }
        }
        // Instante sob o dedo para a prévia: rolando, é o da linha; arrastando a agulha, o dela.
        val scrub by rememberUpdatedState(onScrub)
        LaunchedEffect(Unit) {
            snapshotFlow {
                when {
                    needleDragging -> cursor() - needleOffset / currentPps
                    dragCursor != null -> dragCursor
                    else -> null
                }
            }.collect { scrub(it) }
        }

        // Segmentos de gravação colados (o Frigate grava em pedaços de ~10 s) viram uma barra só.
        val recordingBars = remember(recordings, pps) {
            val maxGap = 2 / pps
            val merged = mutableListOf<RecordingRange>()
            recordings.sortedBy { it.start }.forEach { r ->
                val last = merged.lastOrNull()
                if (last != null && r.start - last.end <= maxGap) {
                    merged[merged.lastIndex] = last.copy(end = maxOf(last.end, r.end))
                } else {
                    merged += r
                }
            }
            merged
        }
        val clusters = remember(events, pps) {
            val minGap = (cardHeight + with(density) { CARD_GAP.toPx() }) / pps
            val result = mutableListOf<Cluster>()
            events.sortedByDescending { it.startTime }.forEach { e ->
                val last = result.lastOrNull()
                if (last != null && last.lead.startTime - e.startTime < minGap) {
                    result[result.lastIndex] = last.copy(count = last.count + 1)
                } else {
                    result += Cluster(e, 1)
                }
            }
            result
        }
        // Só compõe os cards perto da área visível; a janela anda de meia em meia tela.
        val window by remember(span) { derivedStateOf { floor(cursor() / (span / 2)) } }
        val visible = remember(clusters, window, span) {
            val from = (window - 3) * span / 2
            val to = (window + 2) * span / 2
            clusters.filter { it.lead.startTime in from..to }
        }

        val trackColor = MaterialTheme.colorScheme.outlineVariant
        val recordingColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
        val fade = MaterialTheme.colorScheme.surface
        val selectionColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        val textMeasurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelSmall.copy(color = tickColor)

        // Os gestos ficam no contêiner (e não só no fundo): com muitos eventos os cards cobrem
        // quase tudo, e arrastar em cima de um card também precisa rolar.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    // Pinça: muda a escala sem rolar (tem prioridade sobre o arrasto).
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) {
                                val zoom = event.calculateZoom()
                                if (zoom != 1f) span = (span / zoom).coerceIn(MIN_SPAN, MAX_SPAN)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .scrollable(scrollState, Orientation.Vertical)
                .pointerInput(dayStart, dayEnd) {
                    detectTapGestures { offset ->
                        seek((cursor() + (lineY - offset.y) / currentPps).coerceIn(dayStart, latest()))
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val top = yOf(latest())
                val bottom = yOf(dayStart)
                val railWidth = 2.dp.toPx()
                val barWidth = 8.dp.toPx()
                // Trilho: o dia todo até agora (o vazio entre gravações fica só com o trilho fino).
                drawRect(trackColor, Offset(trackX - railWidth / 2, top), Size(railWidth, bottom - top))
                recordingBars.forEach { r ->
                    val y1 = yOf(minOf(r.end, latest()))
                    val y2 = yOf(maxOf(r.start, dayStart))
                    if (y2 >= 0 && y1 <= size.height) {
                        drawRoundRect(
                            recordingColor,
                            Offset(trackX - barWidth / 2, y1),
                            Size(barWidth, (y2 - y1).coerceAtLeast(1f)),
                            CornerRadius(barWidth / 2),
                        )
                    }
                }
                events.forEach { e ->
                    val y1 = yOf(e.endTime ?: (e.startTime + 30))
                    val y2 = yOf(e.startTime)
                    if (y2 >= 0 && y1 <= size.height) {
                        drawRoundRect(
                            Labels.color(e.label),
                            Offset(trackX - barWidth / 2, y1),
                            Size(barWidth, (y2 - y1).coerceAtLeast(barWidth)),
                            CornerRadius(barWidth / 2),
                        )
                    }
                }

                // Marcas de horário: o menor intervalo com pelo menos 56dp entre elas.
                val step = TICK_STEPS.firstOrNull { it * pps >= 56.dp.toPx() } ?: TICK_STEPS.last()
                val visibleTop = cursor() + lineY / pps
                val visibleBottom = cursor() - (size.height - lineY) / pps
                val zone = ZoneId.systemDefault()
                // Marcas alinhadas ao horário local, não ao UTC.
                val base = maxOf(visibleBottom, dayStart)
                val offsetSeconds = zone.rules.getOffset(Instant.ofEpochSecond(base.toLong())).totalSeconds
                var t = floor((base + offsetSeconds) / step) * step - offsetSeconds
                while (t <= minOf(visibleTop, latest())) {
                    if (t >= dayStart) {
                        val y = yOf(t)
                        drawLine(tickColor.copy(alpha = 0.6f), Offset(trackX - 10.dp.toPx(), y), Offset(trackX - 4.dp.toPx(), y), 1.dp.toPx())
                        val label = textMeasurer.measure(
                            Instant.ofEpochSecond(t.toLong()).atZone(zone).format(labelFormat),
                            labelStyle,
                        )
                        drawText(label, topLeft = Offset(12.dp.toPx(), y - label.size.height / 2f))
                    }
                    t += step
                }

                // A faixa acima da linha some aos poucos sob o vídeo.
                drawRect(
                    Brush.verticalGradient(0f to fade, 1f to fade.copy(alpha = 0f), startY = 0f, endY = lineY),
                    size = Size(size.width, lineY),
                )
            }

            visible.forEach { cluster ->
                EventTimelineCard(
                    cluster = cluster,
                    thumbnailUrl = thumbnailUrl(cluster.lead),
                    onClick = {
                        // Vários eventos juntos: além de ir ao mais recente, aproxima a escala.
                        if (cluster.count > 1) span = (span / 4).coerceAtLeast(MIN_SPAN)
                        onEventClick(cluster.lead)
                    },
                    modifier = Modifier
                        .offset { IntOffset((trackX + 20.dp.toPx()).roundToInt(), (yOf(cluster.lead.startTime) - cardHeight / 2).roundToInt()) }
                        .width(cardWidth),
                )
            }
            // Conector de cada card até o trilho.
            Canvas(Modifier.fillMaxSize()) {
                selection?.let { (start, end) ->
                    val y1 = yOf(end)
                    drawRect(selectionColor, Offset(0f, y1), Size(size.width, yOf(start) - y1))
                }
                visible.forEach { cluster ->
                    val y = yOf(cluster.lead.startTime)
                    drawLine(Labels.color(cluster.lead.label), Offset(trackX + 4.dp.toPx(), y), Offset(trackX + 20.dp.toPx(), y), 2.dp.toPx())
                }
            }

            CursorLine(
                time = { cursor() - needleOffset / currentPps },
                offset = { needleOffset },
                highlighted = dragCursor != null || needleDragging,
                onDrag = { delta ->
                    needleDragging = true
                    // Para cima até o mais recente; para baixo até o fim da área ou o início do dia.
                    val up = -minOf(((latest() - cursor()) * currentPps).toFloat(), lineY / 2)
                    val down = minOf(((cursor() - dayStart) * currentPps).toFloat(), heightPx - lineY - 1)
                    needleOffset = (needleOffset + delta).coerceIn(up, maxOf(up, down))
                },
                onDragStopped = {
                    seek(cursor() - needleOffset / currentPps)
                    needleOffset = 0f
                    needleDragging = false
                },
            )
            selection?.let { (start, end) ->
                // Duração no meio da faixa.
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, ((yOf(start) + yOf(end)) / 2 - 12.dp.toPx()).roundToInt()) },
                ) {
                    Text(
                        formatDuration(start, end),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                SelectionHandle(
                    label = R.string.clip_range_end,
                    time = end,
                    y = { yOf(end) },
                    onDrag = { delta ->
                        val (s0, e0) = currentSelection ?: return@SelectionHandle
                        // Para baixo = mais antigo.
                        val next = (e0 - delta / currentPps).coerceIn(s0 + MIN_CLIP, minOf(s0 + MAX_CLIP, latest()))
                        selectionChange(s0, next)
                    },
                )
                SelectionHandle(
                    label = R.string.clip_range_start,
                    time = start,
                    y = { yOf(start) },
                    onDrag = { delta ->
                        val (s0, e0) = currentSelection ?: return@SelectionHandle
                        val next = (s0 - delta / currentPps).coerceIn(maxOf(e0 - MAX_CLIP, dayStart), e0 - MIN_CLIP)
                        selectionChange(next, e0)
                    },
                )
            }
        }
    }
}

/**
 * Linha do instante em reprodução. A etiqueta do horário pode ser arrastada: a linha acompanha
 * o dedo pela linha do tempo e, ao soltar, o vídeo vai para o horário sob ela.
 */
@Composable
private fun CursorLine(
    time: () -> Double,
    offset: () -> Float,
    highlighted: Boolean,
    onDrag: (Float) -> Unit,
    onDragStopped: () -> Unit,
) {
    val color = if (highlighted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val dragState = rememberDraggableState(onDrag)
    Box(
        Modifier
            .offset { IntOffset(0, offset().roundToInt()) }
            .fillMaxWidth()
            .height(LINE_Y * 2),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(2.dp)
                .background(color),
        )
        // Área de toque de 48dp em volta da etiqueta, para pegar a agulha com facilidade.
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .height(48.dp)
                .draggable(dragState, Orientation.Vertical, onDragStopped = { onDragStopped() })
                .padding(start = 8.dp, end = 16.dp),
        ) {
            Surface(
                color = color,
                contentColor = if (highlighted) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.small,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp)) {
                    Icon(Icons.Filled.UnfoldMore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(formatTime(time()), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Borda arrastável do trecho a baixar: linha de ponta a ponta com o horário à esquerda. */
@Composable
private fun SelectionHandle(
    @StringRes label: Int,
    time: Double,
    y: () -> Float,
    onDrag: (Float) -> Unit,
) {
    val dragState = rememberDraggableState(onDrag)
    val color = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .offset { IntOffset(0, (y() - 24.dp.toPx()).roundToInt()) }
            .fillMaxWidth()
            .height(48.dp)
            .draggable(dragState, Orientation.Vertical),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(2.dp)
                .background(color),
        )
        Surface(
            color = color,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp)) {
                Icon(Icons.Filled.UnfoldMore, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(stringResource(label, formatTime(time)), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun EventTimelineCard(
    cluster: Cluster,
    thumbnailUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val event = cluster.lead
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, Labels.color(event.label).copy(alpha = 0.6f)),
        modifier = modifier.height(CARD_HEIGHT),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxHeight()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // A miniatura do Frigate é quadrada, centrada no objeto: em 16:9 cortava cabeça e pés.
                modifier = Modifier.fillMaxHeight().aspectRatio(1f),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Labels.icon(event.label),
                        contentDescription = null,
                        tint = Labels.color(event.label),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        event.subLabel ?: event.licensePlate ?: Labels.name(event.label),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                Text(
                    "${formatTime(event.startTime)} · ${formatDuration(event.startTime, event.endTime)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (cluster.count > 1) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.padding(end = 12.dp),
                ) {
                    Text(
                        pluralStringResource(R.plurals.timeline_more_events, cluster.count - 1, cluster.count - 1),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
