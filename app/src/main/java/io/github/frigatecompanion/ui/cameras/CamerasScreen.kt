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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera
import io.github.frigatecompanion.data.ReviewSegment
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.ui.components.LiveThumbnail
import io.github.frigatecompanion.ui.components.MessageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CamerasScreen(
    onOpenLive: (String) -> Unit,
    onOpenPlayback: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    onReorder: () -> Unit,
) {
    val container = LocalContext.current.container
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val columns by container.settings.gridColumns.collectAsStateWithLifecycle(initialValue = 1)
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val alerts by container.reviews.recentAlerts.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val gridState = rememberLazyGridState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Alertas recentes: só com a tela visível.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                container.reviews.refreshRecentAlerts()
                now = System.currentTimeMillis()
                delay(ALERTS_INTERVAL_MS)
            }
        }
    }

    // A grade segura a posição pelo item visível: sem isto, a faixa que aparece no topo
    // ficaria escondida acima da primeira câmera.
    val hasAlerts = alerts.isNotEmpty()
    val hadAlerts = remember { mutableStateOf(hasAlerts) }
    SideEffect {
        if (hadAlerts.value != hasAlerts) {
            hadAlerts.value = hasAlerts
            if (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) {
                gridState.requestScrollToItem(0)
            }
        }
    }

    fun openAlert(item: ReviewSegment) {
        // No escopo do app: a tela sai de cena ao abrir o evento.
        container.scope.launch { container.reviews.openedRecentAlert(item) }
        val eventId = item.eventToOpen(container.deletedEvents.value)
        if (eventId != null) onOpenEvent(eventId) else onOpenPlayback(item.camera)
    }

    fun refresh() {
        scope.launch {
            refreshing = true
            launch { container.reviews.refreshRecentAlerts() }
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
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(GRID_PADDING),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (hasAlerts) {
                        item(key = "recent-alerts", span = { GridItemSpan(maxLineSpan) }) {
                            RecentAlerts(
                                alerts = alerts,
                                cameras = cameras,
                                now = now,
                                contentPadding = PaddingValues(horizontal = GRID_PADDING),
                                onOpen = ::openAlert,
                                modifier = Modifier.bleedHorizontally(GRID_PADDING),
                            )
                        }
                    }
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

/** Ocupa também a margem lateral da grade: a faixa rola de ponta a ponta da tela. */
private fun Modifier.bleedHorizontally(margin: Dp) = layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val width = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = width + extra, maxWidth = width + extra))
    layout(width, placeable.height) { placeable.place(-extra / 2, 0) }
}

private val GRID_PADDING = 16.dp
private const val ALERTS_INTERVAL_MS = 30_000L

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
