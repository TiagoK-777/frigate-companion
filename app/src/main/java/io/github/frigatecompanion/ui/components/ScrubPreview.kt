package io.github.frigatecompanion.ui.components

import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.toBitmap
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.PreviewClip
import io.github.frigatecompanion.data.PreviewFrame
import io.github.frigatecompanion.data.clipAt
import io.github.frigatecompanion.data.frameAt

/**
 * Prévia enquanto o usuário arrasta a linha do tempo, por cima do vídeo: mostra o quadro da
 * prévia do Frigate no instante [time] (null = escondida), sem abrir a gravação de verdade.
 * Horas fechadas usam o MP4 de 320x180 num player próprio e leve, que só é criado no primeiro
 * arrasto e é liberado em ON_STOP; a hora atual usa os quadros soltos em webp.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ScrubPreview(
    time: Double?,
    clips: List<PreviewClip>,
    frames: List<PreviewFrame>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val api = context.container.api
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var loadedSrc by remember { mutableStateOf<String?>(null) }
    // Já há um quadro da prévia na tela (evita mostrar um retângulo preto enquanto carrega).
    var hasVideoFrame by remember { mutableStateOf(false) }
    var frameImage by remember { mutableStateOf<ImageBitmap?>(null) }

    fun release() {
        player?.release()
        player = null
        loadedSrc = null
        hasVideoFrame = false
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) release() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            release()
        }
    }

    val clip = time?.let { clipAt(clips, it) }
    val frame = if (time != null && clip == null) frameAt(frames, time) else null

    // Vídeo da prévia: troca de arquivo só ao mudar de hora; dentro dela, só move a posição.
    // Uma busca por vez: espera o quadro aparecer antes de ir para o ponto mais recente sob o
    // dedo. Buscas seguidas cancelariam o carregamento e nada apareceria num arrasto rápido.
    val target by rememberUpdatedState(clip?.let { it to time!! })
    LaunchedEffect(Unit) {
        snapshotFlow { target }
            .filterNotNull()
            .distinctUntilChanged()
            .conflate()
            .collect { (c, t) ->
                val p = player ?: buildPreviewPlayer(context, api.client).also { created ->
                    created.addListener(object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            hasVideoFrame = true
                        }
                    })
                    player = created
                }
                if (loadedSrc != c.src) {
                    hasVideoFrame = false
                    p.setMediaItem(MediaItem.fromUri(api.previewClipUrl(c)))
                    p.prepare()
                    loadedSrc = c.src
                }
                p.seekTo(((t - c.start) * 1000).toLong().coerceAtLeast(0))
                withTimeoutOrNull(2_000) {
                    delay(16)
                    while (p.playbackState == Player.STATE_BUFFERING) delay(16)
                }
            }
    }

    // Quadro solto: termina de carregar um antes de pedir o próximo (o mais recente sob o dedo);
    // cancelar a cada quadro novo faria nada aparecer enquanto o dedo se mexe. Guarda o último
    // que carregou para a imagem não piscar entre um e outro.
    val currentFrame by rememberUpdatedState(frame)
    LaunchedEffect(Unit) {
        snapshotFlow { currentFrame }
            .filterNotNull()
            .distinctUntilChanged()
            .conflate()
            .collect { f ->
                val request = ImageRequest.Builder(context)
                    .data(api.previewFrameUrl(f))
                    .bitmapConfig(Bitmap.Config.RGB_565)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request) as? SuccessResult
                result?.image?.toBitmap()?.let { frameImage = it.asImageBitmap() }
            }
    }
    LaunchedEffect(time == null) { if (time == null) frameImage = null }

    if (time == null) return
    val showVideo = clip != null && hasVideoFrame
    val image = frameImage
    val showImage = !showVideo && frame != null && image != null
    Box(modifier.background(if (showVideo || showImage) Color.Black else Color.Transparent)) {
        if (clip != null) {
            // Fica na árvore mesmo antes do primeiro quadro (transparente): sem a superfície
            // o player não desenha nada e o primeiro quadro nunca chegaria.
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setKeepContentOnPlayerReset(true)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { it.player = player },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize().alpha(if (showVideo) 1f else 0f),
            )
        }
        if (showImage && image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        // Sem prévia para este instante, o vídeo de baixo continua visível e só o horário aparece.
        TimeChip(time, Modifier.fillMaxSize())
    }
}

/** Horário sob o dedo, no canto do vídeo. */
@Composable
private fun TimeChip(time: Double, modifier: Modifier) {
    Box(modifier) {
        Surface(
            color = Color.Black.copy(alpha = 0.6f),
            contentColor = Color.White,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        ) {
            Text(
                formatTime(time),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Player só de vídeo, mudo e parado: serve para mostrar um quadro por vez. A prévia tem ~1 quadro
 * por segundo de 320x180, então 10 minutos de buffer custam poucas centenas de KB.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun buildPreviewPlayer(context: android.content.Context, client: okhttp3.OkHttpClient): ExoPlayer =
    ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(client)))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(60_000, 600_000, 0, 0).build())
        .build()
        .apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            volume = 0f
            playWhenReady = false
        }
