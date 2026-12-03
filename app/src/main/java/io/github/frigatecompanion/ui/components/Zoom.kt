package io.github.frigatecompanion.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

private const val MAX_ZOOM = 8f

/** Zoom e posição do vídeo. A posição é relativa ao tamanho, para valer também em tela cheia. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    private var fraction by mutableStateOf(Offset.Zero)
    internal var size by mutableStateOf(IntSize.Zero)

    val isZoomed: Boolean get() = scale > 1f

    /** Deslocamento em pixels a partir do centro. */
    val offset: Offset get() = Offset(fraction.x * size.width, fraction.y * size.height)

    /** Amplia em torno de [centroid], mantendo sob os dedos o mesmo ponto da imagem. */
    internal fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        if (size.width == 0 || size.height == 0) return
        val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val fromCenter = centroid - Offset(size.width / 2f, size.height / 2f)
        val moved = fromCenter - (fromCenter - offset) * (newScale / scale) + pan
        // A imagem nunca se afasta da borda.
        val limit = (newScale - 1f) / 2f
        fraction = Offset(
            (moved.x / size.width).coerceIn(-limit, limit),
            (moved.y / size.height).coerceIn(-limit, limit),
        )
        scale = newScale
    }
}

@Composable
fun rememberZoomState(): ZoomState = remember { ZoomState() }

/**
 * Pinça para ampliar e, com a imagem ampliada, um dedo para mover. Sem zoom, um dedo só
 * continua rolando a tela ou tocando nos controles.
 */
fun Modifier.zoomGestures(zoom: ZoomState): Modifier = this
    .onSizeChanged { zoom.size = it }
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var active = false
            var dragged = Offset.Zero
            do {
                val event = awaitPointerEvent()
                // Outro componente já usa o arrasto (ex.: barra de progresso do player).
                if (!active && event.type == PointerEventType.Move && event.changes.any { it.isConsumed }) break
                if (event.changes.count { it.pressed } > 1) {
                    active = true
                } else if (!active && zoom.isZoomed) {
                    dragged += event.calculatePan()
                    active = dragged.getDistance() > viewConfiguration.touchSlop
                }
                if (active) {
                    val centroid = event.calculateCentroid(useCurrent = false)
                    if (centroid.isSpecified) {
                        zoom.transform(centroid, event.calculatePan(), event.calculateZoom())
                    }
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }

/** Desenha o conteúdo com o zoom de [zoom] (imagens; o vídeo aplica direto na superfície). */
fun Modifier.zoomed(zoom: ZoomState?): Modifier =
    if (zoom == null) {
        this
    } else {
        graphicsLayer {
            scaleX = zoom.scale
            scaleY = zoom.scale
            translationX = zoom.offset.x
            translationY = zoom.offset.y
        }
    }
