package io.github.frigatecompanion.ui.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera

/**
 * Faixa horizontal com os instantâneos das outras câmeras no mesmo instante da reprodução.
 * São imagens paradas da gravação, iguais às usadas para prévia na linha do tempo: nada de
 * abrir vários players de vídeo ao mesmo tempo.
 */
@Composable
fun OtherCamerasStrip(
    cameras: List<Camera>,
    time: Double,
    onCameraClick: (Camera) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(cameras, key = { it.name }) { camera ->
            OtherCameraSnapshot(camera, time, onClick = { onCameraClick(camera) })
        }
    }
}

@Composable
private fun OtherCameraSnapshot(camera: Camera, time: Double, onClick: () -> Unit) {
    val context = LocalContext.current
    val api = remember { context.container.api }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var image by remember(camera.name) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(camera.name) { mutableStateOf(false) }
    val url = remember(camera.name, time) {
        api.recordingSnapshotUrl(camera.name, time) + "?height=270"
    }

    // Só baixa com a tela à vista; a última imagem fica enquanto a próxima carrega.
    LaunchedEffect(url, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val next = api.fetchBitmap(url)
            if (next != null) {
                image = next
                failed = false
            } else {
                failed = true
            }
        }
    }

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .height(96.dp)
            .aspectRatio(camera.aspectRatio.coerceIn(0.9f, 2f), matchHeightConstraintsFirst = true),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            image?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (image == null) {
                if (failed) {
                    Icon(
                        Icons.Filled.VideocamOff,
                        contentDescription = null,
                        tint = Color.Gray,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.align(Alignment.Center).size(24.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
            ) {
                Text(
                    camera.displayName,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
