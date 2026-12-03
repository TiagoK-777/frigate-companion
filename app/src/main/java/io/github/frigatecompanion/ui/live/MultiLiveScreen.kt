package io.github.frigatecompanion.ui.live

import androidx.annotation.StringRes
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera
import io.github.frigatecompanion.data.Go2rtcStreams
import io.github.frigatecompanion.data.GridLayout
import io.github.frigatecompanion.data.bestGridColumns
import io.github.frigatecompanion.ui.components.FullscreenEffect
import io.github.frigatecompanion.ui.components.LiveThumbnail
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.VideoSource
import io.github.frigatecompanion.ui.components.liveVideoSource
import kotlinx.coroutines.launch

/**
 * Várias câmeras ao vivo ao mesmo tempo, sempre pelo stream sub (mais leve).
 * Com mais câmeras que o layout comporta, as páginas são deslizadas para o lado;
 * só a página visível mantém players abertos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiLiveScreen(
    /** Câmera de onde o usuário veio: a grade abre na página que a contém. */
    initialCamera: String?,
    onBack: () -> Unit,
    onOpenLive: (String) -> Unit,
) {
    val container = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val allCameras by container.cameras.state.collectAsStateWithLifecycle()
    val layout by container.settings.gridLayout.collectAsStateWithLifecycle(initialValue = null)
    val fill by container.settings.gridFill.collectAsStateWithLifecycle(initialValue = false)
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { if (allCameras.isEmpty()) container.cameras.refresh() }
    // Streams do go2rtc: ajudam a achar o sub quando ele não está em live.streams.
    // Espera a resposta antes de abrir os players, para não abrir o principal por engano.
    var go2rtcStreams by remember { mutableStateOf<Go2rtcStreams?>(null) }
    LaunchedEffect(Unit) { go2rtcStreams = container.api.getGo2rtcStreams() }
    FullscreenEffect(enabled = fullscreen, onExit = { fullscreen = false })

    val cameras = remember(allCameras) { allCameras.filter { it.enabled }.sortedBy { it.order } }

    Scaffold(
        topBar = {
            if (!fullscreen) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    title = {
                        Column {
                            Text(stringResource(R.string.live_grid))
                            Text(
                                stringResource(R.string.sub_stream_layout, layout?.let { stringResource(it.label) }.orEmpty()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Filled.GridView, contentDescription = stringResource(R.string.grid_type))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                GridLayout.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(option.label)) },
                                        trailingIcon = {
                                            if (option == layout) Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.item_selected))
                                        },
                                        onClick = {
                                            menuOpen = false
                                            scope.launch { container.settings.setGridLayout(option) }
                                        },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.grid_fill)) },
                                    trailingIcon = {
                                        if (fill) Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.item_selected))
                                    },
                                    onClick = {
                                        menuOpen = false
                                        scope.launch { container.settings.setGridFill(!fill) }
                                    },
                                )
                            }
                        }
                        IconButton(onClick = { fullscreen = true }) {
                            Icon(Icons.Filled.Fullscreen, contentDescription = stringResource(R.string.fullscreen))
                        }
                    },
                )
            }
        },
    ) { padding ->
        val current = layout
        Box(
            Modifier
                .fillMaxSize()
                .then(if (fullscreen) Modifier else Modifier.padding(padding))
                .background(Color.Black),
        ) {
            val go2rtc = go2rtcStreams
            if (cameras.isEmpty() || current == null || go2rtc == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                CameraPages(
                    cameras = cameras,
                    layout = current,
                    fill = fill,
                    initialCamera = initialCamera,
                    go2rtcStreams = go2rtc,
                    onOpenLive = onOpenLive,
                )
            }
            if (fullscreen) {
                // Sempre visível: tocar na grade abre a câmera, então não há toque livre para
                // mostrar/esconder controles.
                IconButton(
                    onClick = { fullscreen = false },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.45f),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(8.dp),
                ) {
                    Icon(Icons.Filled.FullscreenExit, contentDescription = stringResource(R.string.exit_fullscreen))
                }
            }
        }
    }
}

@Composable
private fun CameraPages(
    cameras: List<Camera>,
    layout: GridLayout,
    fill: Boolean,
    initialCamera: String?,
    go2rtcStreams: Go2rtcStreams,
    onOpenLive: (String) -> Unit,
) {
    val perPage = layout.perPage ?: cameras.size
    val pages = remember(cameras, perPage) { cameras.chunked(perPage.coerceAtLeast(1)) }
    // Recria o pager ao trocar de layout, abrindo na página da câmera de origem.
    val startPage = remember(pages, initialCamera) {
        pages.indexOfFirst { page -> page.any { it.name == initialCamera } }.coerceAtLeast(0)
    }
    val pagerState = key(layout) {
        rememberPagerState(initialPage = startPage) { pages.size }
    }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            key = { page -> "${layout.name}-$page" },
            // Preenchendo a tela, os indicadores ficam por cima do vídeo em vez de numa faixa própria.
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (pages.size > 1 && !fill) 24.dp else 0.dp),
        ) { page ->
            CameraGridPage(cameras = pages[page], fill = fill, go2rtcStreams = go2rtcStreams, onOpenLive = onOpenLive)
        }
        if (pages.size > 1) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                repeat(pages.size) { index ->
                    val selected = index == pagerState.currentPage
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.35f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraGridPage(
    cameras: List<Camera>,
    fill: Boolean,
    go2rtcStreams: Go2rtcStreams,
    onOpenLive: (String) -> Unit,
) {
    val aspect = 16f / 9f
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val w = maxWidth.value
        val h = maxHeight.value
        val cols = bestGridColumns(cameras.size, w, h, aspect)
        val rows = (cameras.size + cols - 1) / cols
        val cellWidth = minOf(w / cols, h / rows * aspect).dp
        val cellHeight = if (fill) maxHeight / rows else cellWidth / aspect
        Column {
            cameras.chunked(cols).forEach { rowCameras ->
                // Preenchendo a tela, uma última linha incompleta também ocupa toda a largura.
                val tileWidth = if (fill) (w / rowCameras.size).dp else cellWidth
                Row(Modifier.align(Alignment.CenterHorizontally)) {
                    rowCameras.forEach { camera ->
                        val sub = remember(camera, go2rtcStreams) {
                            camera.gridStream(go2rtcStreams.names.orEmpty())
                        }
                        CameraTile(
                            camera = camera,
                            stream = sub?.takeIf(go2rtcStreams::has),
                            fill = fill,
                            // Nenhum stream da câmera no go2rtc: não há vídeo ao vivo, só imagem.
                            fallbackLabel = stringResource(if (camera.streams.values.none(go2rtcStreams::has)) R.string.no_go2rtc else R.string.no_sub_stream),
                            onClick = { onOpenLive(camera.name) },
                            modifier = Modifier.size(tileWidth, cellHeight).padding(1.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraTile(
    camera: Camera,
    stream: String?,
    fill: Boolean,
    fallbackLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val api = LocalContext.current.container.api
    val source = remember(stream) { stream?.let { api.liveVideoSource(it) } }
    // Sem controles, o PlayerView não consome toques: o clique chega aqui, e o
    // "Tentar novamente" do VideoPlayer continua funcionando por estar por cima.
    Box(
        modifier
            .background(Color.Black)
            .clickable(onClickLabel = stringResource(R.string.open_live), onClick = onClick),
    ) {
        if (source != null) {
            VideoPlayer(source = source, muted = true, audio = false, stretch = fill, modifier = Modifier.fillMaxSize())
        } else {
            // Sem stream sub (ou sem go2rtc): imagem atualizada a cada segundo em vez do vídeo.
            LiveThumbnail(
                camera = camera.name,
                intervalMs = 1_000,
                contentScale = if (fill) ContentScale.FillBounds else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Text(
                fallbackLabel,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.45f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(
            camera.displayName,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .background(Color.Black.copy(alpha = 0.45f), MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
