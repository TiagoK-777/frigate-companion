package io.github.frigatecompanion.ui.cameras

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.WindowInsets
import io.github.frigatecompanion.ui.components.CollapsingHeaderScaffold
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.ui.components.LiveThumbnail
import io.github.frigatecompanion.ui.components.MessageState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CamerasScreen(
    onOpenLive: (String) -> Unit,
    onOpenPlayback: (String) -> Unit,
    onReorder: () -> Unit,
) {
    val container = LocalContext.current.container
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val columns by container.settings.gridColumns.collectAsStateWithLifecycle(initialValue = 1)
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            refreshing = true
            error = container.cameras.refresh().exceptionOrNull()?.friendlyMessage()
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { if (cameras.isEmpty()) refresh() }

    CollapsingHeaderScaffold(
        header = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = { Text(stringResource(R.string.tab_cameras)) },
                actions = {
                    if (cameras.size > 1) {
                        IconButton(onClick = onReorder) {
                            Icon(Icons.Filled.SwapVert, contentDescription = stringResource(R.string.reorder_cameras))
                        }
                    }
                    IconButton(onClick = {
                        scope.launch { container.settings.setGridColumns(if (columns == 1) 2 else 1) }
                    }) {
                        Icon(
                            if (columns == 1) Icons.Filled.GridView else Icons.Filled.ViewAgenda,
                            contentDescription = stringResource(R.string.toggle_layout),
                        )
                    }
                },
            )
        },
    ) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = ::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                error != null && cameras.isEmpty() -> MessageState(
                    icon = Icons.Filled.CloudOff,
                    message = error.orEmpty(),
                    actionLabel = stringResource(R.string.retry),
                    onAction = ::refresh,
                )
                cameras.isEmpty() && !refreshing -> MessageState(
                    icon = Icons.Filled.VideocamOff,
                    message = stringResource(R.string.no_cameras),
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(cameras, key = { it.name }) { camera ->
                        CameraCard(
                            camera = camera,
                            compact = columns > 1,
                            onClick = { onOpenLive(camera.name) },
                            onPlayback = { onOpenPlayback(camera.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraCard(
    camera: Camera,
    compact: Boolean,
    onClick: () -> Unit,
    onPlayback: () -> Unit,
) {
    Card(onClick = onClick, shape = RoundedCornerShape(20.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(camera.aspectRatio)) {
            LiveThumbnail(
                camera = camera.name,
                showAge = true,
                // Grade compacta: miniatura menor = menos dados e menos memória.
                height = if (compact) 240 else 480,
                modifier = Modifier.fillMaxSize(),
            )
            // Degradê no topo para o nome ficar legível sobre qualquer imagem.
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(camera.aspectRatio * 3)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))),
            )
            Text(
                camera.displayName,
                color = Color.White,
                style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
            )
            if (!camera.enabled) {
                Text(
                    stringResource(R.string.camera_disabled),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.TopEnd).padding(14.dp),
                )
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                // Tamanho padrão do IconButton: 40dp visíveis e área de toque de 48dp.
                IconButton(
                    onClick = onPlayback,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.5f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Filled.History, contentDescription = stringResource(R.string.playback))
                }
            }
        }
    }
}
