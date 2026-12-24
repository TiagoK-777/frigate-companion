package io.github.frigatecompanion.ui.player

import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import android.text.format.DateUtils
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.media3.common.Player
import io.github.frigatecompanion.ui.components.rememberPlayerHandle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Update
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import io.github.frigatecompanion.ui.components.saveImage
import io.github.frigatecompanion.ui.components.showPhotoResult
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.DownloadState
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.ServerFeatures
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.DownloadClipSheet
import io.github.frigatecompanion.ui.components.DownloadProgress
import io.github.frigatecompanion.ui.components.DownloadResultEffect
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.VideoSource
import io.github.frigatecompanion.ui.components.rememberZoomState
import io.github.frigatecompanion.ui.components.zoomGestures
import io.github.frigatecompanion.ui.components.formatDateTime
import io.github.frigatecompanion.ui.components.formatDuration
import io.github.frigatecompanion.ui.components.formatScore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventPlayerScreen(
    eventId: String,
    onBack: () -> Unit,
    onFindSimilar: (String) -> Unit,
    onOpenFile: (Long) -> Unit,
) {
    val api = LocalContext.current.container.api
    var result by remember(eventId) { mutableStateOf<Result<FrigateEvent>?>(null) }
    LaunchedEffect(eventId) {
        result = try {
            Result.success(api.getEvent(eventId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val event = result?.getOrNull()
    // "Buscar parecidos" só aparece se a busca semântica estiver ligada no Frigate.
    var features by remember { mutableStateOf(ServerFeatures()) }
    LaunchedEffect(Unit) {
        features = try {
            api.getServerFeatures()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ServerFeatures()
        }
    }

    val snackbar = remember { SnackbarHostState() }
    DownloadResultEffect(snackbar)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                // O objeto já é o destaque do resumo; aqui fica a câmera, sem repetir.
                title = { Text(event?.let { prettyCameraName(it.camera) } ?: stringResource(R.string.event)) },
                actions = {
                    if (event != null) {
                        EventActions(
                            event = event,
                            plusEnabled = features.plus,
                            snackbar = snackbar,
                            onEventChange = { result = Result.success(it) },
                            onDeleted = onBack,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                // Só o topo: o conteúdo rola por trás da barra do sistema e o espaço dela
                // fica no fim (navigationBarsPadding dentro da rolagem).
                .padding(top = padding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            when {
                result == null -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), Alignment.Center) {
                    CircularProgressIndicator()
                }
                event == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        result?.exceptionOrNull()?.friendlyMessage() ?: stringResource(R.string.event_open_failed),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> EventDetails(
                    event = event,
                    snackbar = snackbar,
                    onOpenFile = onOpenFile,
                    onFindSimilar = if (features.semanticSearch) ({ onFindSimilar(event.id) }) else null,
                )
            }
        }
    }
}

@Composable
private fun EventDetails(
    event: FrigateEvent,
    snackbar: SnackbarHostState,
    onOpenFile: (Long) -> Unit,
    onFindSimilar: (() -> Unit)?,
) {
    val context = LocalContext.current
    val container = context.container
    val api = container.api
    val scope = rememberCoroutineScope()
    // Proporção real da câmera (evita faixas pretas em câmeras 4:3).
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val aspect = cameras.firstOrNull { it.name == event.camera }?.aspectRatio ?: (16f / 9f)

    var paused by rememberSaveable(event.id) { mutableStateOf(false) }

    // Mídia principal: o clipe, ou a imagem quando não houver gravação.
    if (event.hasClip) {
        // HLS da gravação, e não o clip.mp4: o Frigate gera o MP4 na hora, sem índice, e nele
        // qualquer salto (barra, ±10 s) volta para o começo. O clip.mp4 fica só para o download.
        val url = remember(event.id) {
            val end = event.endTime ?: (System.currentTimeMillis() / 1000.0)
            api.vodUrl(event.camera, floor(event.startTime).toLong(), ceil(end).toLong())
        }
        EventVideo(url = url, aspect = aspect, paused = paused, onPausedChange = { paused = it })
    } else if (event.hasSnapshot) {
        AsyncImage(
            model = api.eventSnapshotUrl(event.id),
            contentDescription = stringResource(R.string.event_image),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // Resumo: o que foi detectado, onde e quando.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Labels.color(event.label).copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Labels.icon(event.label), contentDescription = null, tint = Labels.color(event.label))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                event.subLabel ?: event.licensePlate ?: Labels.name(event.label),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "${formatDateTime(event.startTime)} · ${formatDuration(event.startTime, event.endTime)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // Ações do evento
    val downloads = container.downloads
    val downloadState by downloads.state.collectAsStateWithLifecycle()
    var showDownload by remember { mutableStateOf(false) }
    var savingImage by remember { mutableStateOf(false) }
    if (event.hasClip || event.hasSnapshot || onFindSimilar != null) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(IntrinsicSize.Min),
        ) {
            if (event.hasClip) {
                ActionButton(
                    icon = Icons.Filled.Download,
                    text = stringResource(R.string.download_clip),
                    enabled = downloadState !is DownloadState.Running,
                    onClick = {
                        paused = true
                        showDownload = true
                    },
                )
            }
            if (event.hasSnapshot) {
                ActionButton(
                    icon = Icons.Outlined.Image,
                    text = stringResource(R.string.download_image),
                    enabled = !savingImage,
                    onClick = {
                        savingImage = true
                        scope.launch {
                            val uri = saveImage(
                                context, api,
                                url = api.eventSnapshotUrl(event.id),
                                fileName = "${event.camera}_${event.label}_${event.startTime.toLong()}.jpg",
                                mimeType = "image/jpeg",
                            )
                            savingImage = false
                            showPhotoResult(snackbar, context, uri, onOpenFile)
                        }
                    },
                )
            }
            if (onFindSimilar != null) {
                ActionButton(
                    icon = Icons.Filled.ImageSearch,
                    text = stringResource(R.string.find_similar),
                    onClick = onFindSimilar,
                )
            }
        }
    }
    DownloadProgress(Modifier.padding(top = 8.dp))
    if (showDownload) {
        DownloadClipSheet(
            onDismiss = { showDownload = false },
            onChoose = { reencode ->
                showDownload = false
                downloads.start(
                    url = api.eventClipUrl(event.id),
                    fileName = "${event.camera}_${event.label}_${event.startTime.toLong()}.mp4",
                    reencode = reencode,
                )
            },
        )
    }

    if (event.hasClip && event.hasSnapshot) {
        SectionHeader(stringResource(R.string.event_image))
        AsyncImage(
            model = api.eventSnapshotUrl(event.id),
            contentDescription = stringResource(R.string.event_image),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium),
        )
    }
    Spacer(Modifier.height(8.dp))
    ExpandableDetails(event)
    Spacer(Modifier.height(16.dp))
}

/** Clipe do evento com os controles embaixo: nada cobre a imagem e os botões ficam sempre à mão. */
@Composable
private fun EventVideo(url: String, aspect: Float, paused: Boolean, onPausedChange: (Boolean) -> Unit) {
    val zoom = rememberZoomState()
    val handle = rememberPlayerHandle()
    var muted by rememberSaveable { mutableStateOf(false) }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var positionMs by remember(url) { mutableLongStateOf(0L) }
    var durationMs by remember(url) { mutableLongStateOf(0L) }
    LaunchedEffect(handle.player, speed) { handle.setSpeed(speed) }

    VideoPlayer(
        source = VideoSource.Http(url),
        handle = handle,
        paused = paused,
        muted = muted,
        zoom = zoom,
        onProgress = { position, duration ->
            positionMs = position
            durationMs = duration
        },
        onEnded = { onPausedChange(true) },
        modifier = Modifier.fillMaxWidth().aspectRatio(aspect).zoomGestures(zoom).background(Color.Black),
    )
    ClipControls(
        positionMs = positionMs,
        durationMs = durationMs,
        onSeekTo = {
            handle.seekTo(it)
            positionMs = it
        },
        onSkip = handle::seekBy,
        paused = paused,
        onTogglePause = {
            // No fim do clipe, "play" recomeça em vez de não fazer nada.
            if (paused && handle.player?.playbackState == Player.STATE_ENDED) handle.seekTo(0)
            onPausedChange(!paused)
        },
        muted = muted,
        onToggleMute = { muted = !muted },
        speed = speed,
        onCycleSpeed = { speed = if (speed >= 4f) 1f else speed * 2 },
    )
}

@Composable
private fun ClipControls(
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    onSkip: (Long) -> Unit,
    paused: Boolean,
    onTogglePause: () -> Unit,
    muted: Boolean,
    onToggleMute: () -> Unit,
    speed: Float,
    onCycleSpeed: () -> Unit,
) {
    // Valor enquanto o usuário arrasta a barra (null = acompanha o vídeo).
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val shownMs = if (dragging != null) (fraction * durationMs).toLong() else positionMs

    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                DateUtils.formatElapsedTime(shownMs / 1000),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Slider(
                value = fraction,
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { onSeekTo((it * durationMs).toLong()) }
                    dragging = null
                },
                enabled = durationMs > 0,
                modifier = Modifier.weight(1f),
            )
            Text(
                DateUtils.formatElapsedTime(durationMs / 1000),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = onToggleMute) {
                Icon(
                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(if (muted) R.string.unmute else R.string.mute),
                )
            }
            IconButton(onClick = { onSkip(-10_000) }) {
                Icon(Icons.Filled.Replay10, contentDescription = stringResource(R.string.rewind_10))
            }
            FilledIconButton(onClick = onTogglePause) {
                Icon(
                    if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = stringResource(if (paused) R.string.resume else R.string.pause),
                )
            }
            IconButton(onClick = { onSkip(10_000) }) {
                Icon(Icons.Filled.Forward10, contentDescription = stringResource(R.string.forward_10))
            }
            TextButton(onClick = onCycleSpeed) { Text("${speed.toInt()}x") }
        }
    }
}

/** Ação do evento: ícone em cima e texto embaixo, todas com a mesma largura. */
@Composable
private fun RowScope.ActionButton(icon: ImageVector, text: String, onClick: () -> Unit, enabled: Boolean = true) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        modifier = Modifier.weight(1f).fillMaxHeight(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null)
            Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Detalhes recolhidos por padrão. Fechada, a linha mostra só confiança e zonas;
 * aberta, lista todos os dados do evento.
 */
@Composable
private fun ExpandableDetails(event: FrigateEvent) {
    var expanded by rememberSaveable(event.id) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "details")
    val zones = event.zones.joinToString(", ") { prettyCameraName(it) }
    val confidence = formatScore(event.score)?.let { "${stringResource(R.string.confidence)} $it" }
    val summary = listOfNotNull(confidence, zones.ifEmpty { null }).joinToString(" · ")
    ListItem(
        headlineContent = { Text(stringResource(R.string.details)) },
        supportingContent = if (summary.isNotEmpty() && !expanded) {
            { Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        trailingContent = {
            Icon(Icons.Filled.ExpandMore, contentDescription = null, Modifier.rotate(rotation))
        },
        modifier = Modifier.clickable(
            onClickLabel = stringResource(if (expanded) R.string.hide_details else R.string.show_details),
            role = Role.Button,
        ) { expanded = !expanded },
    )
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column {
            event.description?.let { DetailItem(Icons.Outlined.Description, stringResource(R.string.description), it) }
            DetailItem(Labels.icon(event.label), stringResource(R.string.object_label), Labels.name(event.label))
            event.subLabel?.let { DetailItem(Icons.Outlined.Face, stringResource(R.string.identified_as), it) }
            event.licensePlate?.let { DetailItem(Icons.Outlined.Badge, stringResource(R.string.label_license_plate), it) }
            formatScore(event.score)?.let { DetailItem(Icons.Outlined.Verified, stringResource(R.string.confidence), it) }
            if (zones.isNotEmpty()) DetailItem(Icons.Outlined.Place, stringResource(R.string.notif_zones), zones)
            DetailItem(Icons.Outlined.Videocam, stringResource(R.string.camera), prettyCameraName(event.camera))
            DetailItem(Icons.Outlined.Schedule, stringResource(R.string.start), formatDateTime(event.startTime))
            event.endTime?.let { DetailItem(Icons.Outlined.Update, stringResource(R.string.end), formatDateTime(it)) }
            DetailItem(
                Icons.Outlined.Timer,
                stringResource(R.string.duration),
                formatDuration(event.startTime, event.endTime),
            )
        }
    }
}

/** Subtítulo de seção no estilo das listas do Material 3. */
@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** Linha de detalhe: ícone, valor em destaque e o nome do campo embaixo. */
@Composable
private fun DetailItem(icon: ImageVector, label: String, value: String) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(value) },
        supportingContent = { Text(label) },
    )
}
