package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import io.github.frigatecompanion.data.FrigateApi
import io.github.frigatecompanion.data.MseDataSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.frigatecompanion.container
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

sealed interface VideoSource {
    /** Ao vivo via restream RTSP do go2rtc. */
    data class Rtsp(val url: String) : VideoSource

    /** Ao vivo pelo WebSocket MSE do go2rtc, através do servidor do Frigate. */
    data class Mse(val url: String) : VideoSource

    /** Clipe MP4 ou HLS servido pela API do Frigate (usa a autenticação do app). */
    data class Http(val url: String) : VideoSource

    /** Vídeo salvo no celular. */
    data class Local(val uri: Uri) : VideoSource
}

/**
 * Dá acesso ao player para controles que ficam fora do vídeo
 * (avançar, voltar, velocidade, barra de progresso).
 */
@Stable
class PlayerHandle {
    var player by mutableStateOf<Player?>(null)
        internal set

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0))
    }

    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + deltaMs).coerceIn(0, duration))
    }

    fun setSpeed(speed: Float) {
        player?.setPlaybackSpeed(speed)
    }
}

/** Fonte do ao vivo conforme a conexão: RTSP direto ou pelo servidor (https/proxy). */
fun FrigateApi.liveVideoSource(stream: String): VideoSource? =
    if (liveOverServer) VideoSource.Mse(mseUrl(stream)) else rtspUrl(stream)?.let { VideoSource.Rtsp(it) }

/** Buffer mínimo: prioriza latência baixa em vez de suavidade. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun lowLatencyLoadControl() = DefaultLoadControl.Builder()
    .setBufferDurationsMs(500, 2_000, 250, 500)
    .build()

@Composable
fun rememberPlayerHandle(): PlayerHandle = remember { PlayerHandle() }

@androidx.annotation.OptIn(UnstableApi::class)
private fun buildPlayer(
    context: Context,
    client: OkHttpClient,
    source: VideoSource,
    audio: Boolean,
    codecSelector: FallbackCodecSelector,
): ExoPlayer {
    val renderers = DefaultRenderersFactory(context).setMediaCodecSelector(codecSelector)
    val player = when (source) {
        is VideoSource.Rtsp -> {
            ExoPlayer.Builder(context, renderers).setLoadControl(lowLatencyLoadControl()).build().apply {
                setMediaSource(
                    RtspMediaSource.Factory()
                        .setForceUseRtpTcp(true) // TCP evita perda de pacotes no Wi-Fi
                        .setTimeoutMs(8_000)
                        .createMediaSource(MediaItem.fromUri(source.url)),
                )
            }
        }
        is VideoSource.Mse -> {
            ExoPlayer.Builder(context, renderers).setLoadControl(lowLatencyLoadControl()).build().apply {
                setMediaSource(
                    ProgressiveMediaSource.Factory(
                        MseDataSource.Factory(client),
                        ExtractorsFactory { arrayOf(FragmentedMp4Extractor()) },
                    )
                        // Sem novas tentativas internas: o erro aparece logo com "Tentar novamente".
                        .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0))
                        .createMediaSource(MediaItem.fromUri(source.url)),
                )
            }
        }
        is VideoSource.Http -> {
            ExoPlayer.Builder(context, renderers)
                .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(client)))
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build()
                .apply { setMediaItem(MediaItem.fromUri(source.url)) }
        }
        is VideoSource.Local -> {
            ExoPlayer.Builder(context, renderers)
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build()
                .apply { setMediaItem(MediaItem.fromUri(source.uri)) }
        }
    }
    if (!audio) {
        // Sem decodificador nem saída de áudio: economiza recursos quando há vários players.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
    }
    player.playWhenReady = true
    player.prepare()
    return player
}

private fun PlaybackException.friendly(): String = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    -> str(R.string.player_no_connection)
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> str(R.string.player_no_recording)
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> str(R.string.player_not_found)
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    -> str(R.string.player_unsupported_format)
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> cause?.message ?: str(R.string.player_connection_failed)
    else -> str(R.string.player_failed, errorCodeName)
}

/** Falhas do decodificador que costumam passar sozinhas, como o chip ainda ocupado com o vídeo anterior. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun PlaybackException.isDecoderBusy(): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
    -> true
    else -> false
}

/** As primeiras repetem no decodificador do chip (podia estar ocupado); a última usa o do Android, por software. */
private const val MAX_DECODER_RETRIES = 3
private const val DECODER_RETRY_DELAY_MS = 600L

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    source: VideoSource,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    paused: Boolean = false,
    useController: Boolean = false,
    handle: PlayerHandle? = null,
    /** false = nem carrega a faixa de áudio (grade com várias câmeras). */
    audio: Boolean = true,
    /** true = estica o vídeo para ocupar todo o espaço, ignorando a proporção. */
    stretch: Boolean = false,
    /** Zoom aplicado só à imagem, sem ampliar os controles. Os gestos vêm de [zoomGestures]. */
    zoom: ZoomState? = null,
    /** Chamado a cada ~250 ms com a posição e a duração (0 se desconhecida), em ms. */
    onProgress: ((positionMs: Long, durationMs: Long) -> Unit)? = null,
    /** Chamado quando o vídeo chega ao fim. */
    onEnded: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val client = remember { context.container.api.client }
    var error by remember(source) { mutableStateOf<String?>(null) }
    var errorDetails by remember(source) { mutableStateOf<String?>(null) }
    var retryKey by remember(source) { mutableIntStateOf(0) }
    val currentOnEnded by rememberUpdatedState(onEnded)
    val currentPaused by rememberUpdatedState(paused)

    val codecSelector = remember(source, retryKey) { FallbackCodecSelector() }
    val player = remember(source, retryKey) {
        buildPlayer(context.applicationContext, client, source, audio, codecSelector)
    }

    // Novas tentativas automáticas depois de uma falha do decodificador.
    var decoderRetries by remember(player) { mutableIntStateOf(0) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                if (e.isDecoderBusy() && decoderRetries < MAX_DECODER_RETRIES) {
                    decoderRetries++
                    if (decoderRetries == MAX_DECODER_RETRIES) codecSelector.softwareOnly = true
                } else {
                    error = e.friendly()
                    errorDetails = e.decoderDetails()
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) error = null
                if (state == Player.STATE_ENDED) currentOnEnded?.invoke()
            }
        }
        player.addListener(listener)
        handle?.player = player
        onDispose {
            if (handle != null && handle.player === player) handle.player = null
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, muted) {
        player.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(player, paused) {
        player.playWhenReady = !paused
    }

    if (onProgress != null) {
        val callback by rememberUpdatedState(onProgress)
        LaunchedEffect(player) {
            while (true) {
                val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                callback(player.currentPosition, duration)
                delay(250)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(player, decoderRetries) {
        if (decoderRetries == 0) return@LaunchedEffect
        delay(DECODER_RETRY_DELAY_MS)
        // Em segundo plano não tenta: a volta (ON_START) já prepara de novo.
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) player.prepare()
    }

    // Libera a rede e o decodificador quando o app vai para segundo plano ou a tela está saindo.
    val activityLifecycle = remember(context) { (context.findActivity() as? LifecycleOwner)?.lifecycle }
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP ->
                    if (source is VideoSource.Http || source is VideoSource.Local) player.pause() else player.stop()
                // Só a tela pausou e o app continua na frente: é a navegação para outra tela. Para já, sem
                // esperar o fim da animação: a próxima tela abre o vídeo dela, e nem todo celular decodifica
                // dois em alta resolução ao mesmo tempo (HW_OVERLOAD). No picture-in-picture o app pausa junto.
                Lifecycle.Event.ON_PAUSE ->
                    if (activityLifecycle?.currentState == Lifecycle.State.RESUMED) player.stop()
                // ON_RESUME: a navegação foi desfeita (gesto de voltar cancelado).
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    player.prepare() // não faz nada se já estiver preparado
                    if (!currentPaused) player.play()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier.clipToBounds().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.useController = useController
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = {
                it.player = player
                it.resizeMode = if (stretch) {
                    AspectRatioFrameLayout.RESIZE_MODE_FILL
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                if (zoom != null) {
                    it.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)?.apply {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    }
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        error?.let { message ->
            Column(
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(message, color = Color.White, textAlign = TextAlign.Center)
                errorDetails?.let {
                    Text(
                        it,
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
                TextButton(onClick = { retryKey++ }) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}
