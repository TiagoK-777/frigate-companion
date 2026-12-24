package io.github.frigatecompanion.ui.live

import androidx.compose.foundation.lazy.rememberLazyListState
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.mutableLongStateOf
import io.github.frigatecompanion.data.LiveRecording
import io.github.frigatecompanion.data.RecordingResult
import io.github.frigatecompanion.ui.components.shareVideo
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.ui.components.DownloadClipSheet
import io.github.frigatecompanion.ui.components.DownloadProgress
import io.github.frigatecompanion.ui.components.DownloadResultEffect
import kotlin.math.ceil
import kotlin.math.floor
import androidx.annotation.StringRes
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.key
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.Go2rtcStreams
import io.github.frigatecompanion.ui.components.LiveThumbnail
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.ControlBar
import io.github.frigatecompanion.ui.components.EventRow
import io.github.frigatecompanion.ui.components.FullscreenEffect
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.findActivity
import io.github.frigatecompanion.ui.components.VideoSource
import io.github.frigatecompanion.ui.components.rememberZoomState
import io.github.frigatecompanion.ui.components.zoomGestures
import io.github.frigatecompanion.ui.components.enterPictureInPicture
import io.github.frigatecompanion.ui.components.isInPictureInPicture
import io.github.frigatecompanion.ui.components.liveVideoSource
import io.github.frigatecompanion.ui.components.saveSnapshot
import io.github.frigatecompanion.ui.components.showPhotoResult
import io.github.frigatecompanion.ui.components.supportsPictureInPicture
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.DisposableEffect
import io.github.frigatecompanion.data.PtzController
import io.github.frigatecompanion.data.PtzInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveScreen(
    cameraName: String,
    onBack: () -> Unit,
    onOpenPlayback: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onOpenGrid: () -> Unit,
    onOpenFile: (Long) -> Unit,
) {
    val context = LocalContext.current
    val container = context.container
    val api = container.api
    val scope = rememberCoroutineScope()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val camera = cameras.firstOrNull { it.name == cameraName }

    LaunchedEffect(cameraName) { if (camera == null) container.cameras.refresh() }

    val streams = camera?.streams?.toList() ?: listOf(stringResource(R.string.stream_main) to cameraName)
    var streamIndex by rememberSaveable { mutableIntStateOf(0) }
    val stream = streams[streamIndex.coerceIn(0, streams.lastIndex)]
    var muted by rememberSaveable { mutableStateOf(true) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val zoom = rememberZoomState()
    var controlsVisible by remember { mutableStateOf(true) }
    var showPtz by rememberSaveable { mutableStateOf(true) }

    // Na janela flutuante só o vídeo aparece, como em tela cheia, mas sem controles.
    val inPip = isInPictureInPicture()
    val videoOnly = fullscreen || inPip
    val onPictureInPicture: (() -> Unit)? = if (remember { context.supportsPictureInPicture() }) {
        {
            if (!context.enterPictureInPicture(camera?.aspectRatio ?: (16f / 9f))) {
                Toast.makeText(context, context.getString(R.string.picture_in_picture_unavailable), Toast.LENGTH_SHORT).show()
            }
        }
    } else {
        null
    }

    FullscreenEffect(enabled = fullscreen, onExit = { fullscreen = false })

    // Em tela cheia, os controles somem depois de alguns segundos.
    LaunchedEffect(fullscreen, controlsVisible) {
        if (fullscreen && controlsVisible) {
            delay(4_000)
            controlsVisible = false
        }
    }

    var events by remember(cameraName) { mutableStateOf<List<FrigateEvent>>(emptyList()) }
    var eventsVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(cameraName, eventsVersion) {
        events = try {
            api.getEvents(camera = cameraName, limit = 20)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    // Sem o stream no go2rtc não há vídeo ao vivo: mostra latest.jpg atualizado a cada segundo.
    var go2rtc by remember { mutableStateOf<Go2rtcStreams?>(null) }
    LaunchedEffect(Unit) { go2rtc = api.getGo2rtcStreams() }
    val imageOnly = go2rtc?.has(stream.second) == false
    val source = remember(stream.second) { api.liveVideoSource(stream.second) }

    // Áudio bidirecional: só quando o go2rtc tem backchannel para o stream (o alto-falante da câmera).
    val talkSupported = !imageOnly && go2rtc?.supportsTalk(stream.second) == true
    var talkSession by remember { mutableStateOf<TalkSession?>(null) }
    var talkStatus by remember { mutableStateOf<TalkStatus?>(null) }
    val stopTalk = {
        talkSession?.stop()
        talkSession = null
        talkStatus = null
    }
    val startTalk = {
        talkSession = TalkSession(context, api.client, api.webRtcUrl(stream.second)) { status ->
            if (status is TalkStatus.Failed) {
                talkSession = null
                talkStatus = null
                Toast.makeText(context, context.getString(status.message), Toast.LENGTH_LONG).show()
            } else {
                talkStatus = status
            }
        }.also { it.start() }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startTalk()
        } else {
            Toast.makeText(context, context.getString(R.string.talk_error_permission), Toast.LENGTH_LONG).show()
        }
    }
    val onToggleTalk = {
        when {
            talkSession != null -> stopTalk()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> startTalk()
            else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // Trocar de stream, sair da tela ou do app desliga o microfone.
    DisposableEffect(stream.second) { onDispose { stopTalk() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stopTalk() }

    // PTZ: só consulta o Frigate se a câmera tiver ONVIF configurado.
    var ptzInfo by remember(cameraName) { mutableStateOf<PtzInfo?>(null) }
    LaunchedEffect(cameraName, camera?.onvifConfigured) {
        if (camera?.onvifConfigured == true) ptzInfo = api.getPtzInfo(cameraName)
    }
    val ptz = remember(cameraName) { PtzController(api, cameraName) }
    DisposableEffect(ptz) { onDispose { ptz.close() } }

    val snackbar = remember { SnackbarHostState() }
    val onSnapshot: () -> Unit = {
        scope.launch {
            val uri = saveSnapshot(context, api, cameraName)
            // Sair do ao vivo encerraria a gravação: durante ela não oferece o "Ver".
            showPhotoResult(snackbar, context, uri, onOpenFile.takeIf { container.liveRecorder.state.value == null })
        }
    }
    // Gravação manual: um evento no Frigate enquanto o botão estiver ligado.
    val recorder = container.liveRecorder
    val recording by recorder.state.collectAsStateWithLifecycle()
    val savingRecordings by recorder.saving.collectAsStateWithLifecycle()
    var recorderBusy by remember { mutableStateOf(false) }
    var toDownload by remember { mutableStateOf<RecordingResult.OnlyInFrigate?>(null) }
    DownloadResultEffect(snackbar)
    val onToggleRecording: () -> Unit = {
        recorderBusy = true
        scope.launch {
            val error = try {
                if (recorder.state.value == null) {
                    recorder.start(
                        camera = cameraName,
                        stream = stream.second.takeUnless { imageOnly },
                        withEvent = camera?.recordEnabled == true,
                    )
                } else {
                    recorder.stop()
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.friendlyMessage()
            } finally {
                recorderBusy = false
            }
            if (error != null) snackbar.showSnackbar(context.getString(R.string.recording_failed, error))
        }
    }
    // Botão "Gravar" da notificação: começa já, sem esperar o vídeo aparecer nem o desbloqueio do app.
    LaunchedEffect(cameraName) {
        recorder.requested.collect { requested ->
            if (requested != cameraName || !recorder.takeRequest(cameraName)) return@collect
            val active = recorder.state.value
            if (active?.camera == cameraName) return@collect
            recorderBusy = true
            val error = try {
                if (active != null) recorder.stop()
                val target = container.cameras.state.value.firstOrNull { it.name == cameraName }
                    ?: container.cameras.refresh().getOrNull()?.firstOrNull { it.name == cameraName }
                val main = target?.streams?.values?.firstOrNull() ?: cameraName
                val available = (go2rtc ?: api.getGo2rtcStreams()).has(main)
                recorder.start(cameraName, main.takeIf { available }, withEvent = target?.recordEnabled == true)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.friendlyMessage()
            } finally {
                recorderBusy = false
            }
            // Fora do collect: o aviso fica na tela por segundos e não pode segurar outro pedido.
            if (error != null) scope.launch { snackbar.showSnackbar(context.getString(R.string.recording_failed, error)) }
        }
    }
    // A tela apagando sozinha encerraria a gravação.
    val view = LocalView.current
    DisposableEffect(view, recording != null) {
        view.keepScreenOn = recording != null
        onDispose { view.keepScreenOn = false }
    }
    // Com stream dá para gravar no celular mesmo com a gravação desligada no Frigate.
    val canRecord = recording != null || (go2rtc != null && (!imageOnly || camera?.recordEnabled == true))
    // Sair da tela ou do app encerra: a gravação não pode continuar sem ninguém ver.
    DisposableEffect(cameraName) { onDispose { recorder.stopInBackground(cameraName) } }
    // Ciclo de vida da activity, e não o da tela: atrás do bloqueio do app a tela nem chega a iniciar,
    // e a gravação da notificação ficaria sem ninguém para encerrar.
    val activityOwner = remember(context) { context.findActivity() as? LifecycleOwner } ?: LocalLifecycleOwner.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP, activityOwner) { recorder.stopInBackground(cameraName) }
    val recordingResult by recorder.result.collectAsStateWithLifecycle()
    LaunchedEffect(recordingResult) {
        val result = recordingResult ?: return@LaunchedEffect
        eventsVersion++
        val message = when (result) {
            is RecordingResult.Saved -> if (result.complete) R.string.recording_saved else R.string.recording_partial
            is RecordingResult.OnlyInFrigate ->
                if (camera?.keepsStillRecording == false) R.string.recording_only_frigate_motion else R.string.recording_only_frigate
            is RecordingResult.Failed -> null
        }
        val answer = snackbar.showSnackbar(
            message?.let { context.getString(it) } ?: context.getString(
                R.string.recording_failed,
                (result as? RecordingResult.Failed)?.message ?: context.getString(R.string.recording_no_video),
            ),
            actionLabel = when (result) {
                is RecordingResult.Saved -> context.getString(R.string.share)
                is RecordingResult.OnlyInFrigate -> context.getString(R.string.save_to_phone)
                is RecordingResult.Failed -> null
            },
            duration = SnackbarDuration.Long,
        )
        recorder.consume(result)
        if (answer == SnackbarResult.ActionPerformed) {
            when (result) {
                is RecordingResult.Saved -> shareVideo(context, result.uri)
                is RecordingResult.OnlyInFrigate -> toDownload = result
                is RecordingResult.Failed -> Unit
            }
        }
    }
    toDownload?.let { clip ->
        DownloadClipSheet(
            title = stringResource(R.string.save_to_phone),
            onDismiss = { toDownload = null },
            onChoose = { reencode ->
                toDownload = null
                val start = floor(clip.start).toLong()
                container.downloads.start(
                    url = api.recordingClipUrl(clip.camera, start, ceil(clip.end).toLong()),
                    fileName = "${clip.camera}_$start.mp4",
                    reencode = reencode,
                    waitMs = RECORDING_FLUSH_MS,
                )
            },
        )
    }

    val onSwitchStream: (() -> Unit)? =
        if (streams.size > 1) ({ streamIndex = (streamIndex + 1) % streams.size }) else null

    Scaffold(
        snackbarHost = { if (!inPip) SnackbarHost(snackbar) },
        topBar = {
            if (!videoOnly) {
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
                                stringResource(R.string.live_stream, stream.first),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        if (onPictureInPicture != null) {
                            IconButton(onClick = onPictureInPicture) {
                                Icon(
                                    Icons.Filled.PictureInPictureAlt,
                                    contentDescription = stringResource(R.string.picture_in_picture),
                                )
                            }
                        }
                        IconButton(onClick = onOpenGrid) {
                            Icon(Icons.Filled.GridView, contentDescription = stringResource(R.string.grid_all_cameras))
                        }
                    },
                )
            }
        },
    ) { padding ->
        // Só o topo do padding: embaixo a lista rola por trás da barra do sistema (edge-to-edge)
        // e reserva o espaço dela no contentPadding. Usar o padding inteiro + navigationBarsPadding
        // somava o inset duas vezes e deixava uma faixa vazia acima dos botões do sistema.
        Column(Modifier.fillMaxSize().padding(top = if (videoOnly) 0.dp else padding.calculateTopPadding())) {
            // O player fica sempre na mesma posição da árvore para não ser recriado
            // ao entrar/sair da tela cheia (só o tamanho muda).
            Box(
                modifier = if (videoOnly) {
                    Modifier.fillMaxSize().background(Color.Black)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(camera?.aspectRatio ?: (16f / 9f))
                },
            ) {
                if (go2rtc == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else if (imageOnly) {
                    LiveThumbnail(
                        camera = cameraName,
                        intervalMs = 1_000,
                        height = 720,
                        showAge = true,
                        zoom = zoom,
                        modifier = Modifier.fillMaxSize().zoomGestures(zoom),
                    )
                    Text(
                        stringResource(R.string.no_go2rtc_snapshots),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .background(Color.Black.copy(alpha = 0.45f), MaterialTheme.shapes.extraSmall)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                } else if (source != null) {
                    VideoPlayer(
                        source = source,
                        muted = muted,
                        paused = paused,
                        zoom = zoom,
                        modifier = Modifier.fillMaxSize().zoomGestures(zoom),
                    )
                } else {
                    Text(
                        stringResource(R.string.invalid_frigate_address),
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                talkSession?.let { session ->
                    // O WebView do microfone precisa estar numa janela; fica invisível atrás do vídeo.
                    key(session) {
                        AndroidView(factory = { session.webView }, modifier = Modifier.size(1.dp).alpha(0f))
                    }
                }
                if (!inPip) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                    ) {
                        recording?.let { RecordingChip(it) }
                        if (savingRecordings > 0) SavingChip()
                        if (talkStatus == TalkStatus.Talking) TalkingChip()
                    }
                }
                if (fullscreen && !inPip) {
                    // Camada transparente que mostra/esconde os controles ao tocar.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .zoomGestures(zoom)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { controlsVisible = !controlsVisible },
                    )
                    // PTZ fica sempre visível em tela cheia (não some com os outros controles).
                    ptzInfo?.let { info ->
                        PtzPanel(
                            info = info,
                            controller = ptz,
                            compact = true,
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp),
                        )
                    }
                    if (controlsVisible) {
                        ControlBar(
                            paused = paused,
                            onTogglePause = { paused = !paused },
                            muted = muted,
                            onToggleMute = { muted = !muted },
                            onSnapshot = onSnapshot,
                            streamLabel = stream.first,
                            onSwitchStream = onSwitchStream,
                            fullscreen = true,
                            onToggleFullscreen = { fullscreen = false },
                            onPictureInPicture = onPictureInPicture,
                            contentColor = Color.White,
                            recording = recording != null,
                            onToggleRecording = onToggleRecording.takeIf { canRecord },
                            recordingEnabled = !recorderBusy,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .background(Color.Black.copy(alpha = 0.5f)),
                        )
                    }
                }
            }

            if (!videoOnly) {
                ControlBar(
                    paused = paused,
                    onTogglePause = { paused = !paused },
                    muted = muted,
                    onToggleMute = { muted = !muted },
                    onSnapshot = onSnapshot,
                    streamLabel = stream.first,
                    onSwitchStream = onSwitchStream,
                    fullscreen = false,
                    recording = recording != null,
                    onToggleRecording = onToggleRecording.takeIf { canRecord },
                    recordingEnabled = !recorderBusy,
                    onToggleFullscreen = {
                        fullscreen = true
                        controlsVisible = true
                    },
                )
                DownloadProgress(Modifier.padding(bottom = 8.dp))
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilledTonalButton(onClick = onOpenPlayback, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.History, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.playback))
                    }
                    if (talkSupported) {
                        TalkButton(status = talkStatus, active = talkSession != null, onClick = onToggleTalk, modifier = Modifier.weight(1f))
                    }
                }
                val info = ptzInfo
                if (info != null) {
                    // Câmera PTZ: alterna entre os controles e a lista de eventos.
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        SegmentedButton(
                            selected = showPtz,
                            onClick = { showPtz = true },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        ) { Text("PTZ") }
                        SegmentedButton(
                            selected = !showPtz,
                            onClick = { showPtz = false },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        ) { Text(stringResource(R.string.recent_events)) }
                    }
                } else {
                    Text(
                        stringResource(R.string.recent_events),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (info != null && showPtz) {
                    Box(
                        Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
                        contentAlignment = Alignment.Center,
                    ) {
                        PtzPanel(info = info, controller = ptz)
                    }
                } else {
                    val listState = rememberLazyListState()
                    // Com chaves, a lista fica presa ao item que estava no topo e o evento novo
                    // entraria acima dele, fora da vista.
                    LaunchedEffect(events.firstOrNull()?.id) { listState.scrollToItem(0) }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        contentPadding = WindowInsets.navigationBars.asPaddingValues(),
                    ) {
                        items(events, key = { it.id }) { event ->
                            EventRow(
                                event = event,
                                thumbnailUrl = api.eventThumbnailUrl(event.id),
                                onClick = { onOpenEvent(event.id) },
                                showCamera = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Liga/desliga o microfone. Preenchido (cor principal) enquanto a câmera está ouvindo. */
@Composable
private fun TalkButton(status: TalkStatus?, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val content: @Composable () -> Unit = {
        when {
            status == TalkStatus.Connecting -> CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
                modifier = Modifier.size(18.dp),
            )
            active -> Icon(Icons.Filled.Mic, contentDescription = null)
            else -> Icon(Icons.Filled.MicNone, contentDescription = null)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(
                when {
                    status == TalkStatus.Connecting -> R.string.talk_connecting
                    active -> R.string.talk_stop
                    else -> R.string.talk
                },
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (active) {
        Button(onClick = onClick, modifier = modifier) { content() }
    } else {
        FilledTonalButton(onClick = onClick, modifier = modifier) { content() }
    }
}

/** Aviso sobre o vídeo de que o microfone está ligado (vale também em tela cheia). */
@Composable
private fun TalkingChip(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(
            Icons.Filled.Mic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.talk_active),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** O Frigate grava em segmentos de ~10 s e leva mais alguns para movê-los: antes disso o fim faltaria. */
private const val RECORDING_FLUSH_MS = 20_000L

/** A gravação já parou e está indo para Filmes. */
@Composable
private fun SavingChip(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.onPrimary,
            strokeWidth = 2.dp,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.recording_saving),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** Tempo da gravação em andamento, sobre o vídeo (vale também em tela cheia). */
@Composable
private fun RecordingChip(recording: LiveRecording, modifier: Modifier = Modifier) {
    var seconds by remember(recording) { mutableLongStateOf(0L) }
    LaunchedEffect(recording) {
        while (true) {
            seconds = (SystemClock.elapsedRealtime() - recording.startedAtElapsed) / 1000
            delay(250)
        }
    }
    val description = stringResource(R.string.recording_active)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(MaterialTheme.colorScheme.error, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(
            Icons.Filled.FiberManualRecord,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onError,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            DateUtils.formatElapsedTime(seconds),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onError,
        )
    }
}
