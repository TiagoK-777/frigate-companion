package io.github.frigatecompanion.ui.player

import androidx.compose.ui.res.pluralStringResource
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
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
import androidx.compose.material3.Badge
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
import coil.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.DownloadState
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.RecordingRange
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.DayStrip
import io.github.frigatecompanion.ui.components.DayTimeline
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private const val WINDOW_SECONDS = 3_600L // cada trecho reproduzido tem até 1h
private const val PRE_ROLL_SECONDS = 5L
private val DOWNLOAD_DURATIONS = listOf(30L, 60L, 120L, 300L, 600L)
private const val MIN_NEXT_SECONDS = 15L // só emenda o próximo trecho se já houver gravação suficiente // começa um pouco antes do evento
private val SPEEDS = listOf(1f, 2f, 4f, 8f)

/**
 * Reprodução da gravação contínua de uma câmera:
 * controles fora do vídeo, seleção de dia (faixa + calendário com dias gravados),
 * filtro por objeto (botão no cabeçalho), cards dos eventos e linha do tempo de 24h com agulha arrastável.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackScreen(cameraName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.container
    val api = container.api
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val camera = cameras.firstOrNull { it.name == cameraName }

    // ----- Dia selecionado -----
    var selectedDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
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
    var selectedEventId by rememberSaveable { mutableStateOf<String?>(null) }
    val availableLabels = (camera?.trackedObjects.orEmpty() + events.map { it.label }).distinct()
    val visibleEvents = if (labelFilter.isEmpty()) events else events.filter { it.label in labelFilter }

    // ----- Player -----
    val handle = rememberPlayerHandle()
    var playStart by rememberSaveable { mutableStateOf<Long?>(null) } // início do trecho, em segundos Unix
    // Fim do trecho, fixado ao escolher o horário. Se fosse recalculado com "agora" a cada
    // recomposição, a URL mudaria todo segundo e o player recomeçaria em loop.
    var playEnd by rememberSaveable { mutableStateOf<Long?>(null) }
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
                selectedEventId = latest?.id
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

    // Os cards acompanham a agulha: o instante sob o dedo ao arrastar, senão o da reprodução.
    var scrubTime by remember { mutableStateOf<Double?>(null) }
    val focusIndex = (scrubTime ?: playhead)?.let { nearestEventIndex(visibleEvents, it) } ?: -1
    val cardsState = rememberLazyListState()
    LaunchedEffect(focusIndex, visibleEvents) {
        if (focusIndex >= 0) cardsState.animateScrollToItem((focusIndex - 1).coerceAtLeast(0))
    }

    val onSnapshot: () -> Unit = {
        val time = playhead
        if (time != null) {
            scope.launch {
                val ok = saveImage(
                    context, api,
                    url = api.recordingSnapshotUrl(cameraName, time),
                    fileName = "${cameraName}_${time.toLong()}.png",
                    mimeType = "image/png",
                )
                Toast.makeText(
                    context,
                    context.getString(if (ok) R.string.photo_saved else R.string.photo_save_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    // ----- Download de um trecho da gravação -----
    val snackbar = remember { SnackbarHostState() }
    DownloadResultEffect(snackbar)
    val downloadState by container.downloads.state.collectAsStateWithLifecycle()
    var showDownload by remember { mutableStateOf(false) }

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
            onTogglePause = {
                // Parado no fim do trecho: "play" volta ao início em vez de não fazer nada.
                if (paused && durationMs > 0 && positionMs >= durationMs - 1_000) {
                    handle.seekTo(0)
                    positionMs = 0
                }
                paused = !paused
            },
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
                                stringResource(R.string.playback),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showDownload = true },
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
                .then(
                    if (fullscreen) Modifier else Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding(),
                ),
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
                Controls(contentColor = MaterialTheme.colorScheme.onSurface)
                DownloadProgress(Modifier.padding(bottom = 8.dp))

                // Cabeçalho: dia escolhido + mês (abre o calendário). "Reprodução" já está na barra do topo.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                ) {
                    Text(
                        dayTitle(day),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    // Filtro por objeto num botão só (em vez de uma fileira de chips).
                    if (availableLabels.size > 1) {
                        IconButton(onClick = { showFilter = true }) {
                            BadgedBox(badge = { if (labelFilter.isNotEmpty()) Badge { Text("${labelFilter.size}") } }) {
                                Icon(
                                    Icons.Filled.FilterList,
                                    contentDescription = if (labelFilter.isEmpty()) stringResource(R.string.filter_objects_action) else pluralStringResource(R.plurals.filter_objects_active, labelFilter.size, labelFilter.size),
                                )
                            }
                        }
                    }
                    TextButton(onClick = { showCalendar = true }) {
                        Text(formatMonth(YearMonth.from(day)), style = MaterialTheme.typography.titleMedium)
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.open_calendar))
                    }
                }

                DayStrip(
                    selected = day,
                    onSelect = { selectedDay = it.toEpochDay() },
                )

                // Cards dos eventos do dia
                when {
                    loading -> Box(Modifier.fillMaxWidth().height(130.dp), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    error != null -> Text(
                        error.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                    visibleEvents.isEmpty() -> Text(
                        stringResource(if (events.isEmpty()) R.string.no_events_day else R.string.no_events_filter),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                    else -> LazyRow(
                        state = cardsState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(visibleEvents, key = { _, e -> e.id }) { index, event ->
                            EventCard(
                                event = event,
                                thumbnailUrl = api.eventThumbnailUrl(event.id),
                                selected = index == focusIndex,
                                onClick = {
                                    selectedEventId = event.id
                                    playFrom(event.startTime.toLong() - PRE_ROLL_SECONDS)
                                },
                            )
                        }
                    }
                }

                DayTimeline(
                    dayStart = dayStart,
                    events = visibleEvents,
                    recordings = recordings,
                    playhead = playhead,
                    onSeek = { t ->
                        selectedEventId = null
                        playFrom(t.toLong())
                    },
                    onScrub = { scrubTime = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                )
            }
        }
    }

    if (showDownload) {
        // Começa um pouco antes do ponto atual do vídeo; o usuário ajusta na folha.
        var rangeStart by remember { mutableLongStateOf((playhead ?: dayStart).toLong() - PRE_ROLL_SECONDS) }
        var rangeSeconds by remember { mutableLongStateOf(DOWNLOAD_DURATIONS[1]) }
        val rangeEnd = minOf(rangeStart + rangeSeconds, Instant.now().epochSecond)
        DownloadClipSheet(
            title = stringResource(R.string.download_range),
            onDismiss = { showDownload = false },
            header = {
                RangePicker(
                    start = rangeStart,
                    end = rangeEnd,
                    onStartChange = { rangeStart = minOf(it, Instant.now().epochSecond - 1) },
                    seconds = rangeSeconds,
                    onSecondsChange = { rangeSeconds = it },
                )
            },
            onChoose = { reencode ->
                showDownload = false
                if (rangeEnd > rangeStart) {
                    container.downloads.start(
                        url = api.recordingClipUrl(cameraName, rangeStart, rangeEnd),
                        fileName = "${cameraName}_${rangeStart}_${rangeEnd - rangeStart}s.mp4",
                        reencode = reencode,
                    )
                }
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

/** Escolha do trecho a baixar: início (ajustável de 10 em 10 s) e duração. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.RangePicker(
    start: Long,
    end: Long,
    onStartChange: (Long) -> Unit,
    seconds: Long,
    onSecondsChange: (Long) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        IconButton(onClick = { onStartChange(start - 10) }) {
            Icon(Icons.Filled.Replay10, contentDescription = stringResource(R.string.range_start_earlier))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${formatTime(start.toDouble())} – ${formatTime(end.toDouble())}", style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.duration_value, formatDuration(start.toDouble(), end.toDouble())),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { onStartChange(start + 10) }) {
            Icon(Icons.Filled.Forward10, contentDescription = stringResource(R.string.range_start_later))
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
    ) {
        DOWNLOAD_DURATIONS.forEach { d ->
            FilterChip(
                selected = d == seconds,
                onClick = { onSecondsChange(d) },
                label = { Text(if (d < 60) "${d}s" else "${d / 60} min") },
            )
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

@Composable
private fun EventCard(
    event: FrigateEvent,
    thumbnailUrl: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.width(150.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Icon(
                Labels.icon(event.label),
                contentDescription = Labels.name(event.label),
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Labels.color(event.label).copy(alpha = 0.85f))
                    .padding(3.dp)
                    .size(14.dp),
            )
            Text(
                formatDuration(event.startTime, event.endTime),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp),
            )
        }
        Text(
            formatTime(event.startTime),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(8.dp),
        )
    }
}

/**
 * Evento que contém o instante [t]; se nenhum contiver, o de início mais próximo.
 * Retorna -1 se a lista estiver vazia.
 */
private fun nearestEventIndex(events: List<FrigateEvent>, t: Double): Int {
    if (events.isEmpty()) return -1
    val containing = events.indexOfLast { t >= it.startTime - PRE_ROLL_SECONDS && t <= (it.endTime ?: (it.startTime + 30)) }
    if (containing >= 0) return containing
    return events.indices.minBy { kotlin.math.abs(events[it].startTime - t) }
}

/** "Hoje", "Ontem" ou o dia por extenso (ex.: "sáb., 28 de nov."). */
private fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> str(R.string.today)
        today.minusDays(1) -> str(R.string.yesterday)
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern(str(R.string.day_title_pattern), java.util.Locale.getDefault()))
    }
}
