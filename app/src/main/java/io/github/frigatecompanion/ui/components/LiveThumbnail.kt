package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.frigatecompanion.container
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Miniatura "quase ao vivo" a partir de `latest.jpg`, atualizada periodicamente.
 * Bem mais leve que abrir vários streams de vídeo na grade.
 * Mantém a última imagem na tela enquanto baixa a próxima, sem piscar.
 */
@Composable
fun LiveThumbnail(
    camera: String,
    modifier: Modifier = Modifier,
    intervalMs: Long = 4_000,
    height: Int = 360,
    showAge: Boolean = false,
    contentScale: ContentScale = ContentScale.Crop,
    zoom: ZoomState? = null,
) {
    val context = LocalContext.current
    val api = remember { context.container.api }
    var bitmap by remember(camera) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(camera) { mutableStateOf(false) }
    var lastUpdate by remember(camera) { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    if (showAge) {
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }

    LaunchedEffect(camera, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val next = api.fetchBitmap(api.latestImageUrl(camera, height))
                if (next != null) {
                    bitmap = next
                    failed = false
                    lastUpdate = System.currentTimeMillis()
                } else {
                    failed = true
                }
                delay(intervalMs)
            }
        }
    }

    Box(modifier.clipToBounds().background(Color.Black)) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize().zoomed(zoom),
            )
        }
        if (showAge && lastUpdate > 0) {
            val seconds = ((now - lastUpdate) / 1000).coerceAtLeast(0)
            Text(
                text = if (failed) stringResource(R.string.thumb_offline_ago, seconds) else stringResource(R.string.thumb_ago, seconds),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (bitmap == null) {
            if (failed) {
                Icon(
                    Icons.Filled.VideocamOff,
                    contentDescription = stringResource(R.string.no_image),
                    tint = Color.Gray,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}
