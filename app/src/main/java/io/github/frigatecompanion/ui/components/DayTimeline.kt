package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.RecordingRange

private const val DAY_SECONDS = 86_400.0

/**
 * Linha do tempo de 24h: trechos gravados preenchidos na cor primária (o vazio é falha ou
 * sem gravação), um marcador por evento (colorido pelo tipo de objeto) e uma agulha na
 * posição em reprodução.
 *
 * - Arrastar move a agulha; ao soltar, a reprodução vai para aquele horário.
 * - Tocar em um ponto vai direto para aquele horário.
 *
 * @param dayStart início do dia, em segundos Unix (meia-noite local)
 * @param playhead instante em reprodução, em segundos Unix (null = nenhum)
 * @param onSeek recebe o instante escolhido, em segundos Unix
 * @param onScrub recebe o instante sob o dedo enquanto arrasta (null ao soltar)
 */
@Composable
fun DayTimeline(
    dayStart: Double,
    events: List<FrigateEvent>,
    playhead: Double?,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
    recordings: List<RecordingRange> = emptyList(),
    onScrub: ((Double?) -> Unit)? = null,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val recordingColor = MaterialTheme.colorScheme.primary
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val needleColor = MaterialTheme.colorScheme.error
    val seek by rememberUpdatedState(onSeek)
    val scrubCallback by rememberUpdatedState(onScrub)

    // Horário sob o dedo enquanto arrasta (null = não está arrastando).
    var scrub by remember { mutableStateOf<Double?>(null) }
    fun updateScrub(value: Double?) {
        scrub = value
        scrubCallback?.invoke(value)
    }
    val needle = scrub ?: playhead

    Column(modifier) {
        Text(
            text = when {
                scrub != null -> stringResource(R.string.timeline_release_to, formatTime(scrub!!))
                playhead != null -> formatTime(playhead)
                else -> stringResource(R.string.timeline_hint)
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (scrub != null) FontWeight.Bold else FontWeight.Normal,
            color = if (scrub != null) needleColor else tickColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .pointerInput(dayStart) {
                    detectTapGestures { offset ->
                        seek(dayStart + (offset.x / size.width).coerceIn(0f, 1f) * DAY_SECONDS)
                    }
                }
                .pointerInput(dayStart) {
                    fun timeAt(x: Float) = dayStart + (x / size.width).coerceIn(0f, 1f) * DAY_SECONDS
                    detectHorizontalDragGestures(
                        onDragStart = { offset -> updateScrub(timeAt(offset.x)) },
                        onDragEnd = {
                            scrub?.let(seek)
                            updateScrub(null)
                        },
                        onDragCancel = { updateScrub(null) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            updateScrub(timeAt(change.position.x))
                        },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            val trackTop = h * 0.25f
            val trackHeight = h * 0.45f

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, trackTop),
                size = Size(w, trackHeight),
                cornerRadius = CornerRadius(6f, 6f),
            )

            // Trechos com gravação. Largura mínima de 1px para trechos curtos não sumirem.
            recordings.forEach { r ->
                val start = ((r.start - dayStart) / DAY_SECONDS).toFloat().coerceIn(0f, 1f)
                val end = ((r.end - dayStart) / DAY_SECONDS).toFloat().coerceIn(0f, 1f)
                if (end > start) {
                    drawRect(
                        color = recordingColor,
                        topLeft = Offset(start * w, trackTop),
                        size = Size(((end - start) * w).coerceAtLeast(1f), trackHeight),
                    )
                }
            }

            // Um marcador por evento, com largura mínima para continuar visível.
            events.forEach { e ->
                val start = ((e.startTime - dayStart) / DAY_SECONDS).toFloat().coerceIn(0f, 1f)
                val end = (((e.endTime ?: (e.startTime + 30)) - dayStart) / DAY_SECONDS)
                    .toFloat().coerceIn(0f, 1f)
                drawRect(
                    color = Labels.color(e.label),
                    topLeft = Offset(start * w, trackTop),
                    size = Size(((end - start) * w).coerceAtLeast(3f), trackHeight),
                )
            }

            // Marcas de hora (maiores a cada 6h).
            for (hour in 0..24) {
                val x = w * hour / 24f
                val major = hour % 6 == 0
                drawLine(
                    color = tickColor.copy(alpha = if (major) 0.9f else 0.4f),
                    start = Offset(x, trackTop + trackHeight),
                    end = Offset(x, trackTop + trackHeight + if (major) 12f else 6f),
                    strokeWidth = 2f,
                )
            }

            needle?.let {
                val fraction = ((it - dayStart) / DAY_SECONDS).toFloat()
                if (fraction in 0f..1f) {
                    val x = fraction * w
                    val stroke = if (scrub != null) 6f else 4f
                    drawLine(needleColor, Offset(x, 10f), Offset(x, trackTop + trackHeight + 4f), stroke)
                    // Cabeça maior enquanto arrasta, para ficar claro o que está sendo movido.
                    drawCircle(needleColor, radius = if (scrub != null) 14f else 10f, center = Offset(x, 10f))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            listOf("0:00", "6:00", "12:00", "18:00", "24:00").forEachIndexed { i, label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tickColor,
                    textAlign = when (i) {
                        0 -> TextAlign.Start
                        4 -> TextAlign.End
                        else -> TextAlign.Center
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
