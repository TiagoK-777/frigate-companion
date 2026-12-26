package io.github.frigatecompanion.ui.cameras

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera
import io.github.frigatecompanion.data.ReviewSegment
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.formatAge
import io.github.frigatecompanion.ui.components.reviewSubject

/**
 * Faixa com os alertas recentes ainda não revistos, em miniaturas animadas. São GIFs pequenos
 * que o Frigate gera da prévia (nada de player), e só os visíveis são baixados e animados.
 */
@Composable
fun RecentAlerts(
    alerts: List<ReviewSegment>,
    cameras: List<Camera>,
    now: Long,
    contentPadding: PaddingValues,
    onOpen: (ReviewSegment) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    // Alerta novo entra pela frente: quem está no começo da faixa continua vendo o mais recente.
    val newest = alerts.firstOrNull()?.id
    val shownNewest = remember { mutableStateOf(newest) }
    SideEffect {
        if (shownNewest.value != newest) {
            shownNewest.value = newest
            if (state.firstVisibleItemIndex == 0) state.requestScrollToItem(0)
        }
    }
    LazyRow(
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(alerts, key = { it.id }) { alert ->
            AlertTile(
                alert = alert,
                aspectRatio = cameras.firstOrNull { it.name == alert.camera }?.aspectRatio ?: (16f / 9f),
                age = formatAge(now / 1000.0 - alert.startTime),
                onClick = { onOpen(alert) },
            )
        }
    }
}

@Composable
private fun AlertTile(alert: ReviewSegment, aspectRatio: Float, age: String, onClick: () -> Unit) {
    val api = LocalContext.current.container.api
    // Quem desligou as animações no Android vê só a miniatura parada.
    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    val description = "${reviewSubject(alert)}, ${prettyCameraName(alert.camera)}, $age"
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .height(TILE_HEIGHT)
            // Câmeras panorâmicas ou em pé não podem tomar a faixa toda nem sumir.
            .aspectRatio(aspectRatio.coerceIn(0.75f, 2f), matchHeightConstraintsFirst = true)
            .semantics { contentDescription = description },
    ) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            alert.thumbPath?.let {
                AsyncImage(
                    model = api.reviewThumbnailUrl(it),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Por cima da miniatura: enquanto baixa, ou se o servidor não tiver a prévia, ela fica.
            if (animate && alert.endTime != null) {
                AsyncImage(
                    model = api.reviewPreviewUrl(alert),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                    .padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 6.dp),
            ) {
                alert.labels.take(2).forEach { label ->
                    Icon(Labels.icon(label), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Text(age, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

private val TILE_HEIGHT: Dp = 96.dp
