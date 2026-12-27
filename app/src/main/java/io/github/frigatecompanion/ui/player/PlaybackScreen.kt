package io.github.frigatecompanion.ui.player

import androidx.compose.ui.res.pluralStringResource
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.DownloadState
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.RecordingRange
import io.github.frigatecompanion.data.PreviewClip
import io.github.frigatecompanion.data.PreviewFrame
import io.github.frigatecompanion.ui.components.ScrubPreview
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledTonalIconButton
import kotlinx.coroutines.withTimeoutOrNull
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.VerticalTimeline
import io.github.frigatecompanion.ui.components.DownloadClipSheet
import io.github.frigatecompanion.ui.components.DownloadProgress
import io.github.frigatecompanion.ui.components.DownloadResultEffect
import io.github.frigatecompanion.ui.components.FullscreenEffect
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.MonthCalendar
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.SelectOption
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.VideoSource
import io.github.frigatecompanion.ui.components.rememberZoomState
import io.github.frigatecompanion.ui.components.zoomGestures
import io.github.frigatecompanion.ui.components.formatDuration
import io.github.frigatecompanion.ui.components.formatMonth
import io.github.frigatecompanion.ui.components.formatTime
import io.github.frigatecompanion.ui.components.rememberPlayerHandle
import io.github.frigatecompanion.ui.components.saveImage
import io.github.frigatecompanion.ui.components.showPhotoResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.floor

private const val WINDOW_SECONDS = 3_600L // cada trecho reproduzido tem até 1h
private const val PRE_ROLL_SECONDS = 5L
private const val MIN_NEXT_SECONDS = 15L // só emenda o próximo trecho se já houver gravação suficiente // começa um pouco antes do evento
private val SPEEDS = listOf(1f, 2f, 4f, 8f)

/**
 * Reprodução da gravação contínua de uma câmera:
 * controles fora do vídeo, seleção de dia (faixa + calendário com dias gravados),
 * filtro por objeto (botão no cabeçalho), cards dos eventos e linha do tempo de 24h com agulha arrastável.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackScreen(
    cameraName: String,
    onBack: () -> Unit,
    onOpenFile: (Long) -> Unit,
    initialTime: Long? = null,
    onOpenCameraPlayback: (camera: String, time: Long) -> Unit = { _, _ -> },
    showOtherCameras: Boolean = false,
    onShowOtherCamerasChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val container = context.container
    val api = container.api
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val camera = cameras.firstOrNull { it.name == cameraName }
    val otherCameras = remember(cameras, cameraName) { cameras.filter { it.enabled && it.name != cameraName } }

    // Horário pedido ao tocar em outra câmera (já ajustado se estiver colado no "agora").
    val startAtOpen = remember {
        initialTime?.let { minOf(it, Instant.now().epochSecond - 5) }
    }

    // ----- Dia selecionado -----
    var selectedDay by rememberSaveable {
        mutableLongStateOf(
            startAtOpen?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate().toEpochDay() }
                ?: LocalDate.now().toEpochDay(),
        )
    }
    val day = LocalDate.ofEpochDay(selectedDay)
    val dayStart = day.atStartOfDay(zone).toEpochSecond().toDouble()
    val dayEnd = day.plusDays(1).atStartOfDay(zone).toEpochSecond().toDouble()
    var showCalendar by remember { mutableStateOf(false) }
    var recordingDays by remember { mutableStateOf<Set<LocalDate>>(emptySet()) }

    // ----- Eventos e filtro -----
    var events by remember { mutableStateOf<List<FrigateEvent>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var labelFilter by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showFilter by remember { mutableStateOf(false) }
    val availableLabels = (camera?.trackedObjects.orEmpty() + events.map { it.label }).distinct()
    val visibleEvents = if (labelFilter.isEmpty()) events else events.filter { it.label in labelFilter }

    // ----- Player -----
    val handle = rememberPlayerHandle()
    var playStart by rememberSaveable { mutableStateOf<Long?>(startAtOpen) } // início do trecho, em segundos Unix
    // Fim do trecho, fixado ao escolher o horário. Se fosse recalculado com "agora" a cada
    // recomposição, a URL mudaria todo segundo e o player recomeçaria em loop.
    var playEnd by rememberSaveable {
        mutableStateOf(startAtOpen?.let { minOf(it + WINDOW_SECONDS, Instant.now().epochSecond) })
    }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var muted by rememberSaveable { mutableStateOf(false) }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val zoom = rememberZoomState()
    var controlsVisible by remember { mutableStateOf(true) }

    fun playFrom(start: Long) {
        playStart = start
        playEnd = minOf(start + WINDOW_SECONDS, Instant.now().epochSecond)
        positionMs = 0
        durationMs = 0
        paused = false
    }

    LaunchedEffect(cameraName) {
        if (camera == null) container.cameras.refresh()
        recordingDays = try {
            api.getRecordingDays(cameraName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }
    }

    LaunchedEffect(selectedDay) {
        loading = true
        error = null
        try {
            events = api.getEvents(camera = cameraName, after = dayStart, before = dayEnd, limit = 500)
                .sortedBy { it.startTime }
            // Ao trocar de dia, começa pelo evento mais recente daquele dia.
            val current = playStart
            if (current == null || current < dayStart || current >= dayEnd) {
                val latest = events.lastOrNull()
                if (latest != null) playFrom(latest.startTime.toLong() - PRE_ROLL_SECONDS) else playStart = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.friendlyMessage()
        }
        loading = false
    }

    // Trechos gravados do dia (preenchem a linha do tempo). Hoje, atualiza a cada minuto.
    var recordings by remember { mutableStateOf<List<RecordingRange>>(emptyList()) }
    LaunchedEffect(selectedDay) {
        recordings = emptyList()
        while (true) {
            try {
                recordings = api.getRecordings(cameraName, after = dayStart, before = dayEnd)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sem a lista, a linha do tempo só não mostra as falhas.
            }
            if (dayEnd < Instant.now().epochSecond) break
            delay(60_000)
        }
    }

    // ----- Prévia ao arrastar a linha do tempo -----
    var previews by remember { mutableStateOf<List<PreviewClip>>(emptyList()) }
    var previewFrames by remember { mutableStateOf<List<PreviewFrame>>(emptyList()) }
    var scrubTime by remember { mutableStateOf<Double?>(null) }
    // Depois de soltar, a prévia fica até o vídeo de verdade voltar a tocar no novo ponto.
    var heldPreview by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(selectedDay) {
        previewFrames = emptyList()
        previews = api.getPreviews(cameraName, dayStart, dayEnd)
    }
    val scrubbing = scrubTime != null
    LaunchedEffect(scrubbing) {
        if (!scrubbing) return@LaunchedEffect
        paused = true // o vídeo de baixo não precisa seguir baixando enquanto o dedo está na tela
        // Hoje a prévia cresce: atualiza as horas fechadas e os quadros soltos da hora atual.
        val now = Instant.now().epochSecond.toDouble()
        if (dayEnd > now) {
            previews = api.getPreviews(cameraName, dayStart, dayEnd)
            previewFrames = api.getPreviewFrames(cameraName, previews.lastOrNull()?.end ?: dayStart, now)
        }
    }
    LaunchedEffect(heldPreview) {
        if (heldPreview == null) return@LaunchedEffect
        delay(300)
        withTimeoutOrNull(4_000) {
            while (handle.player?.isPlaying != true) delay(100)
        }
        heldPreview = null
    }

    LaunchedEffect(handle.player, speed) { handle.setSpeed(speed) }

    FullscreenEffect(enabled = fullscreen, onExit = { fullscreen = false })
    LaunchedEffect(fullscreen, controlsVisible) {
        if (fullscreen && controlsVisible) {
            delay(4_000)
            controlsVisible = false
        }
    }

    val source = remember(playStart, playEnd) {
        val start = playStart
        val end = playEnd
        if (start != null && end != null && end - start > 2) {
            VideoSource.Http(api.vodUrl(cameraName, start, end))
        } else {
            null
        }
    }
    val playhead = playStart?.let { it + positionMs / 1000.0 }

    var showControls by rememberSaveable { mutableStateOf(false) }

    /** Vai a um instante: dentro do trecho carregado só avança o player; fora, abre outro trecho. */
    fun seekToTime(t: Double) {
        val start = playStart
        val end = playEnd
        if (start != null && end != null && source != null && t >= start && t < end - 1) {
            val ms = ((t - start) * 1000).toLong()
            handle.seekTo(ms)
            positionMs = ms
            paused = false
        } else {
            // Os últimos segundos ainda não foram gravados: começa um pouco antes.
            playFrom(minOf(t.toLong(), Instant.now().epochSecond - MIN_NEXT_SECONDS * 2))
        }
    }

    /** Pula para o evento anterior ou o próximo (dos visíveis com o filtro) a partir da agulha. */
    fun jumpToEvent(forward: Boolean) {
        val t = playhead ?: return
        val starts = visibleEvents.map { it.startTime - PRE_ROLL_SECONDS }
        val target = if (forward) nextEventStart(starts, t) else previousEventStart(starts, t)
        if (target != null) seekToTime(target)
    }

    fun togglePause() {
        // Parado no fim do trecho: "play" volta ao início em vez de não fazer nada.
        if (paused && durationMs > 0 && positionMs >= durationMs - 1_000) {
            handle.seekTo(0)
            positionMs = 0
        }
        paused = !paused
    }

    val snackbar = remember { SnackbarHostState() }
    val onSnapshot: () -> Unit = {
        val time = playhead
        if (time != null) {
            scope.launch {
                val uri = saveImage(
                    context, api,
                    url = api.recordingSnapshotUrl(cameraName, time),
                    fileName = "${cameraName}_${time.toLong()}.png",
                    mimeType = "image/png",
                )
                showPhotoResult(snackbar, context, uri, onOpenFile)
            }
        }
    }

    // ----- Download de um trecho da gravação -----
    DownloadResultEffect(snackbar)
    val downloadState by container.downloads.state.collectAsStateWithLifecycle()
    var showDownload by remember { mutableStateOf(false) }
    // Trecho marcado na linha do tempo para baixar (início, fim); null = fora do modo de seleção.
    var clipRange by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    // As prévias do primeiro e do último quadro só atualizam quando a alça para de mexer.
    var previewRange by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    LaunchedEffect(clipRange) {
        if (clipRange == null) previewRange = null else delay(400)
        previewRange = clipRange
    }

    @Composable
    fun Controls(contentColor: Color, modifier: Modifier = Modifier) {
        PlaybackControls(
            windowStart = playStart,
            positionMs = positionMs,
            durationMs = durationMs,
            onSeekTo = { ms ->
                handle.seekTo(ms)
                positionMs = ms
            },
            paused = paused,
            onTogglePause = ::togglePause,
            muted = muted,
            onToggleMute = { muted = !muted },
            speed = speed,
            onCycleSpeed = { speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size] },
            onSkip = { handle.seekBy(it) },
            onSnapshot = onSnapshot,
            fullscreen = fullscreen,
            onToggleFullscreen = {
                fullscreen = !fullscreen
                controlsVisible = true
            },
            contentColor = contentColor,
            modifier = modifier,
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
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
                            Text(camera?.displayName ?: prettyCameraName(cameraName))
                            Text(
                                "${stringResource(R.string.playback)} · ${dayTitle(day)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showCalendar = true }) {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = stringResource(R.string.open_calendar))
                        }
                        if (otherCameras.isNotEmpty()) {
                            IconToggleButton(
                                checked = showOtherCameras,
                                onCheckedChange = onShowOtherCamerasChange,
                            ) {
                                Icon(
                                    Icons.Filled.ViewCarousel,
                                    contentDescription = stringResource(
                                        if (showOtherCameras) R.string.hide_other_cameras else R.string.show_other_cameras,
                                    ),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                // Dois minutos terminando no ponto atual (logo abaixo da agulha); o usuário ajusta as bordas.
                                val now = Instant.now().epochSecond - 5.0
                                val end = minOf(playhead ?: now, now)
                                clipRange = maxOf(end - 120, dayStart) to end
                                showControls = false
                                paused = true
                            },
                            enabled = playhead != null && downloadState !is DownloadState.Running,
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.download_range))
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = if (fullscreen) 0.dp else padding.calculateTopPadding())
                // Rola por trás da barra do sistema; o espaço dela fica no fim do conteúdo.

        ) {
            // O player fica sempre na mesma posição da árvore para não ser recriado na tela cheia.
            Box(
                if (fullscreen) {
                    Modifier.fillMaxSize().background(Color.Black)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
                },
            ) {
                if (source != null) {
                    VideoPlayer(
                        source = source,
                        muted = muted,
                        paused = paused,
                        handle = handle,
                        onProgress = { p, d ->
                            positionMs = p
                            durationMs = d
                        },
                        onEnded = {
                            // Emenda o próximo trecho automaticamente, como uma gravação contínua.
                            // Perto do "agora" ainda não há gravação nova: para no fim em vez de reiniciar.
                            val next = playEnd ?: return@VideoPlayer
                            if (next < Instant.now().epochSecond - MIN_NEXT_SECONDS) playFrom(next) else paused = true
                        },
                        zoom = zoom,
                        modifier = Modifier.fillMaxSize().zoomGestures(zoom),
                    )
                } else {
                    Text(
                        stringResource(if (loading) R.string.loading else R.string.playback_hint),
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                }
                if (!fullscreen) {
                    ScrubPreview(
                        time = scrubTime ?: heldPreview,
                        clips = previews,
                        frames = previewFrames,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                val preview = previewRange
                if (preview != null && !fullscreen) {
                    ClipPreviews(cameraName = cameraName, range = preview, modifier = Modifier.fillMaxSize())
                }
                if (fullscreen) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .zoomGestures(zoom)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { controlsVisible = !controlsVisible },
                    )
                    if (controlsVisible) {
                        Controls(
                            contentColor = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .background(Color.Black.copy(alpha = 0.55f)),
                        )
                    }
                }
            }

            if (!fullscreen) {
                DownloadProgress()
                if (showOtherCameras && otherCameras.isNotEmpty()) {
                    // Acompanha o instante reproduzido (ou o que está sob o dedo na linha do tempo),
                    // em passos de 5 s para não pedir um instantâneo novo a cada quadro.
                    val snapshotTime = (scrubTime ?: heldPreview ?: playhead)?.let { floor(it / 5.0) * 5.0 }
                    if (snapshotTime != null) {
                        OtherCamerasStrip(
                            cameras = otherCameras,
                            time = snapshotTime,
                            onCameraClick = { other -> onOpenCameraPlayback(other.name, snapshotTime.toLong()) },
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    VerticalTimeline(
                        dayStart = dayStart,
                        dayEnd = dayEnd,
                        events = visibleEvents,
                        recordings = recordings,
                        playhead = playhead,
                        thumbnailUrl = { api.eventThumbnailUrl(it.id) },
                        onSeek = ::seekToTime,
                        onEventClick = { playFrom(it.startTime.toLong() - PRE_ROLL_SECONDS) },
                        selection = clipRange,
                        onSelectionChange = { start, end -> clipRange = start to end },
                        onScrub = { t ->
                            if (t == null) heldPreview = scrubTime
                            scrubTime = t
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    when {
                        loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        error != null -> Text(
                            error.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        )
                        visibleEvents.isEmpty() -> Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
                        ) {
                            Text(
                                stringResource(if (events.isEmpty()) R.string.no_events_day else R.string.no_events_filter),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    // Controles e filtro ficam em botões flutuantes, para a linha do tempo ocupar a tela.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                    ) {
                        val range = clipRange
                        if (range != null) {
                            ClipRangeBar(
                                range = range,
                                enabled = downloadState !is DownloadState.Running,
                                onCancel = { clipRange = null },
                                onDownload = { showDownload = true },
                            )
                        } else {
                            AnimatedVisibility(visible = showControls) {
                                Surface(
                                    shape = MaterialTheme.shapes.extraLarge,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    tonalElevation = 3.dp,
                                    shadowElevation = 6.dp,
                                ) {
                                    Controls(contentColor = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (availableLabels.size > 1) {
                                    SmallFloatingActionButton(onClick = { showFilter = true }) {
                                        BadgedBox(badge = { if (labelFilter.isNotEmpty()) Badge { Text("${labelFilter.size}") } }) {
                                            Icon(
                                                Icons.Filled.FilterList,
                                                contentDescription = if (labelFilter.isEmpty()) stringResource(R.string.filter_objects_action) else pluralStringResource(R.plurals.filter_objects_active, labelFilter.size, labelFilter.size),
                                            )
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.size(40.dp))
                                }
                                val starts = visibleEvents.map { it.startTime - PRE_ROLL_SECONDS }
                                FilledTonalIconButton(
                                    onClick = { jumpToEvent(forward = false) },
                                    enabled = playhead?.let { previousEventStart(starts, it) } != null,
                                ) {
                                    Icon(Icons.Filled.SkipPrevious, contentDescription = stringResource(R.string.jump_previous_event))
                                }
                                FloatingActionButton(onClick = ::togglePause) {
                                    Icon(
                                        if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                        contentDescription = stringResource(if (paused) R.string.resume else R.string.pause),
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = { jumpToEvent(forward = true) },
                                    enabled = playhead?.let { nextEventStart(starts, it) } != null,
                                ) {
                                    Icon(Icons.Filled.SkipNext, contentDescription = stringResource(R.string.jump_next_event))
                                }
                                SmallFloatingActionButton(onClick = { showControls = !showControls }) {
                                    Icon(
                                        if (showControls) Icons.Filled.Close else Icons.Filled.Tune,
                                        contentDescription = stringResource(R.string.playback_controls),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val range = clipRange
    if (showDownload && range != null) {
        DownloadClipSheet(
            title = stringResource(R.string.download_range),
            onDismiss = { showDownload = false },
            onChoose = { reencode ->
                showDownload = false
                clipRange = null
                val start = range.first.toLong()
                val end = range.second.toLong()
                container.downloads.start(
                    url = api.recordingClipUrl(cameraName, start, end),
                    fileName = "${cameraName}_${start}_${end - start}s.mp4",
                    reencode = reencode,
                )
            },
        )
    }

    if (showFilter) {
        MultiSelectSheet(
            title = stringResource(R.string.filter_objects),
            options = availableLabels.map { label ->
                SelectOption(
                    value = label,
                    label = "${Labels.name(label)} (${events.count { it.label == label }})",
                    icon = Labels.icon(label),
                    iconTint = Labels.color(label),
                )
            },
            selected = labelFilter,
            onDismiss = { showFilter = false },
            onApply = {
                labelFilter = it
                showFilter = false
            },
        )
    }

    if (showCalendar) {
        ModalBottomSheet(onDismissRequest = { showCalendar = false }) {
            MonthCalendar(
                selected = day,
                markedDays = recordingDays,
                onSelect = {
                    selectedDay = it.toEpochDay()
                    showCalendar = false
                },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }
}

/** Primeiro e último quadro do trecho a baixar, lado a lado no lugar do vídeo. */
@Composable
private fun ClipPreviews(cameraName: String, range: Pair<Double, Double>, modifier: Modifier = Modifier) {
    val api = LocalContext.current.container.api
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.background(Color.Black).padding(8.dp),
    ) {
        listOf(R.string.clip_range_start to range.first, R.string.clip_range_end to range.second).forEach { (label, time) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                AsyncImage(
                    model = api.recordingSnapshotUrl(cameraName, time) + "?height=270",
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small),
                )
                Text(
                    stringResource(label, formatTime(time)),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Barra do modo de seleção: dica, cancelar e baixar (abre a escolha do formato). */
@Composable
private fun ClipRangeBar(
    range: Pair<Double, Double>,
    enabled: Boolean,
    onCancel: () -> Unit,
    onDownload: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                stringResource(R.string.download_range_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                Button(
                    onClick = onDownload,
                    enabled = enabled,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.download_duration, formatDuration(range.first, range.second)))
                }
            }
        }
    }
}

/** Controles fora do vídeo: barra de progresso do trecho + botões. */
@Composable
private fun PlaybackControls(
    windowStart: Long?,
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    paused: Boolean,
    onTogglePause: () -> Unit,
    muted: Boolean,
    onToggleMute: () -> Unit,
    speed: Float,
    onCycleSpeed: () -> Unit,
    onSkip: (Long) -> Unit,
    onSnapshot: () -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    // Valor enquanto o usuário arrasta a barra (null = acompanha o vídeo).
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val shownMs = if (dragging != null) (fraction * durationMs).toLong() else positionMs
            Text(
                windowStart?.let { formatTime(it + shownMs / 1000.0) } ?: "--:--:--",
                color = contentColor,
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
                colors = SliderDefaults.colors(inactiveTrackColor = contentColor.copy(alpha = 0.25f)),
                modifier = Modifier.weight(1f),
            )
            Text(
                windowStart?.takeIf { durationMs > 0 }?.let { formatTime(it + durationMs / 1000.0) } ?: "--:--:--",
                color = contentColor.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = { onSkip(-10_000) }) {
                Icon(Icons.Filled.Replay10, contentDescription = stringResource(R.string.rewind_10), tint = contentColor)
            }
            IconButton(onClick = onTogglePause) {
                Icon(
                    if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = stringResource(if (paused) R.string.resume else R.string.pause),
                    tint = contentColor,
                )
            }
            IconButton(onClick = { onSkip(10_000) }) {
                Icon(Icons.Filled.Forward10, contentDescription = stringResource(R.string.forward_10), tint = contentColor)
            }
            IconButton(onClick = onToggleMute) {
                Icon(
                    if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(if (muted) R.string.unmute else R.string.mute),
                    tint = contentColor,
                )
            }
            IconButton(onClick = onSnapshot) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = stringResource(R.string.save_photo), tint = contentColor)
            }
            TextButton(onClick = onCycleSpeed) {
                Text("${speed.toInt()}x", color = contentColor, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onToggleFullscreen) {
                Icon(
                    if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = stringResource(R.string.fullscreen),
                    tint = contentColor,
                )
            }
        }
    }
}

/**
 * Início do próximo evento depois de [t] (já com o pré-roll). A folga de 1 s evita "pular" para
 * o evento onde a agulha acabou de parar.
 */
internal fun nextEventStart(starts: List<Double>, t: Double): Double? =
    starts.filter { it > t + 1 }.minOrNull()

/**
 * Início do evento anterior a [t]. Como no botão "anterior" de um player de música: com mais
 * de 3 s dentro de um evento, volta ao começo dele; logo no começo, vai para o de antes.
 */
internal fun previousEventStart(starts: List<Double>, t: Double): Double? =
    starts.filter { it < t - 3 }.maxOrNull()

/** "Hoje", "Ontem" ou o dia por extenso (ex.: "sáb., 28 de nov."). */
private fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> str(R.string.today)
        today.minusDays(1) -> str(R.string.yesterday)
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern(str(R.string.day_title_pattern), java.util.Locale.getDefault()))
    }
}
