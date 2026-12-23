package io.github.frigatecompanion.data

import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.DefaultMuxer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Estado do download em andamento (ou o resultado, até a tela mostrar). */
sealed interface DownloadState {
    /** [bytes] e [totalBytes]: quanto já veio do Frigate (o total nem sempre é informado). */
    data class Running(
        val phase: Phase,
        val progress: Float?,
        val bytes: Long? = null,
        val totalBytes: Long? = null,
    ) : DownloadState
    data class Done(val uri: Uri, val reencoded: Boolean, val reencodeFailed: Boolean) : DownloadState
    data class Failed(val message: String) : DownloadState

    enum class Phase { WAITING, DOWNLOADING, REENCODING, SAVING }
}

/**
 * Baixa clipes do Frigate para Filmes/Frigate Companion.
 *
 * O clipe do Frigate é uma cópia direta (`-c copy`) do que a câmera mandou: quadros corrompidos,
 * saltos de tempo e GOPs quebrados vão junto, e players mais exigentes (ex.: WhatsApp) travam.
 * No modo "compatível" o vídeo é decodificado e codificado de novo em H.264 pelo codec de hardware
 * (Media3 Transformer), o que gera um arquivo limpo com marcas de tempo contínuas.
 *
 * Roda no escopo do app: sair da tela não cancela o download.
 */
class ClipDownloader(
    private val context: Context,
    private val api: FrigateApi,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<DownloadState?>(null)
    val state: StateFlow<DownloadState?> = _state.asStateFlow()

    private var job: Job? = null

    val busy: Boolean get() = _state.value is DownloadState.Running

    /** [waitMs]: espera antes de baixar, para o Frigate terminar de gravar um trecho que acabou agora. */
    fun start(url: String, fileName: String, reencode: Boolean, waitMs: Long = 0) =
        run(fileName, reencode, waitMs) { download(url, it) }

    /** Salva um vídeo que já está no celular (gravado do ao vivo). O arquivo passa a ser do downloader. */
    fun startFromFile(file: File, fileName: String, reencode: Boolean) =
        run(fileName, reencode, waitMs = 0) { target ->
            withContext(Dispatchers.IO) {
                target.delete()
                if (!file.renameTo(target)) throw java.io.IOException(str(R.string.error_write_video))
            }
        }

    private fun run(fileName: String, reencode: Boolean, waitMs: Long, fetch: suspend (File) -> Unit) {
        if (busy) return
        _state.value = DownloadState.Running(
            if (waitMs > 0) DownloadState.Phase.WAITING else DownloadState.Phase.DOWNLOADING,
            null,
        )
        job = scope.launch {
            val dir = File(context.cacheDir, "clips").apply { mkdirs() }
            val original = File(dir, "original.mp4")
            val converted = File(dir, "convertido.mp4")
            try {
                if (waitMs > 0) {
                    delay(waitMs)
                    _state.value = DownloadState.Running(DownloadState.Phase.DOWNLOADING, null)
                }
                fetch(original)
                var reencodeFailed = false
                val result = if (reencode) {
                    _state.value = DownloadState.Running(DownloadState.Phase.REENCODING, 0f)
                    try {
                        reencode(original, converted)
                        converted
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Se o decodificador não aguentar o arquivo, ao menos salva o original.
                        reencodeFailed = true
                        original
                    }
                } else {
                    original
                }
                _state.value = DownloadState.Running(DownloadState.Phase.SAVING, null)
                val uri = saveToMovies(result, fileName)
                _state.value = DownloadState.Done(uri, reencoded = result == converted, reencodeFailed = reencodeFailed)
            } catch (e: CancellationException) {
                _state.value = null
                throw e
            } catch (e: Exception) {
                _state.value = DownloadState.Failed(e.friendlyMessage())
            } finally {
                original.delete()
                converted.delete()
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = null
    }

    /** A tela já mostrou o resultado. */
    fun consume() {
        if (!busy) _state.value = null
    }

    private suspend fun download(url: String, target: File) = withContext(Dispatchers.IO) {
        // O Frigate monta o clipe na hora; pode demorar a começar e nem sempre informa o tamanho.
        val call = api.client.newBuilder()
            .readTimeout(2, java.util.concurrent.TimeUnit.MINUTES)
            .build()
            .newCall(Request.Builder().url(url).build())
        coroutineContext[Job]?.invokeOnCompletion { call.cancel() }
        call.execute().use { r ->
            if (!r.isSuccessful) throw FrigateException(r.code, "HTTP ${r.code}")
            val body = r.body ?: throw FrigateException(r.code, str(R.string.error_empty_response))
            val total = body.contentLength().takeIf { it > 0 }
            var read = 0L
            var lastReport = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        read += n
                        if (read - lastReport > 256 * 1024) {
                            lastReport = read
                            _state.value = DownloadState.Running(
                                DownloadState.Phase.DOWNLOADING,
                                total?.let { read.toFloat() / it },
                                bytes = read,
                                totalBytes = total,
                            )
                        }
                    }
                }
            }
            if (read == 0L) throw FrigateException(r.code, str(R.string.error_no_video_for_range))
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun reencode(input: File, output: File) {
        val (width, height) = videoSize(input)
        val shortSide = minOf(width, height).takeIf { it > 0 } ?: 1080
        // Acima de 1080p reduz: o arquivo fica menor e os apps de mensagem recodificam de qualquer jeito.
        val effects = if (shortSide > MAX_SHORT_SIDE && height > 0) {
            Effects(emptyList(), listOf(Presentation.createForHeight(height * MAX_SHORT_SIDE / shortSide)))
        } else {
            Effects.EMPTY
        }
        val outShort = minOf(shortSide, MAX_SHORT_SIDE)
        val outLong = if (width > 0 && height > 0) maxOf(width, height) * outShort / shortSide else outShort * 16 / 9
        // ~3 bits por pixel por segundo (câmeras costumam gravar a 10–20 qps). Definir o bitrate
        // também é o que obriga o Transformer a recodificar (sem isso ele só remuxa o H.264 original).
        val bitrate = (outShort.toLong() * outLong * 3).coerceIn(1_000_000L, 8_000_000L).toInt()

        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input)))
            .setEffects(effects)
            .build()

        // O Transformer calcula o progresso pela duração do cabeçalho, que nos clipes do Frigate
        // (MP4 fragmentado) vem zerada: ficaria parado em 0%. Aqui conta o tempo já gravado na saída.
        val durationUs = withContext(Dispatchers.IO) { videoDurationUs(input) }
        val writtenUs = AtomicLong()

        withContext(Dispatchers.Main) {
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setMuxerFactory(ProgressMuxerFactory(DefaultMuxer.Factory(), writtenUs))
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(context)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder()
                                .setBitrate(bitrate)
                                .setiFrameIntervalSeconds(1f) // permite pular para qualquer ponto
                                .build(),
                        )
                        .setEnableFallback(true)
                        .build(),
                )
                .build()

            val progressJob = launch {
                while (true) {
                    _state.value = DownloadState.Running(
                        DownloadState.Phase.REENCODING,
                        encodeProgress(writtenUs.get(), durationUs),
                    )
                    delay(250)
                }
            }
            try {
                suspendCancellableCoroutine { cont ->
                    transformer.addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    cont.invokeOnCancellation { transformer.cancel() }
                    transformer.start(item, output.absolutePath)
                }
            } finally {
                progressJob.cancel()
            }
        }
    }

    private fun videoSize(file: File): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            w to h
        } catch (e: Exception) {
            0 to 0
        } finally {
            retriever.release()
        }
    }

    /**
     * Duração real do vídeo, lida pelas marcas de tempo dos quadros (só os cabeçalhos dos
     * fragmentos teriam essa informação, e o Android não a expõe). 0 = não deu para saber.
     */
    private suspend fun videoDurationUs(file: File): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return 0
            extractor.selectTrack(track)
            val first = extractor.sampleTime
            var last = first
            while (extractor.sampleTime >= 0) {
                currentCoroutineContext().ensureActive()
                last = maxOf(last, extractor.sampleTime)
                extractor.advance()
            }
            last - first
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            0
        } finally {
            extractor.release()
        }
    }

    /** Copia para Filmes/Frigate Companion pelo MediaStore (sem permissão extra no Android 10+). */
    private suspend fun saveToMovies(file: File, fileName: String): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Frigate Companion")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException(str(R.string.error_create_movie_file))
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException(str(R.string.error_write_video))
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private companion object {
        const val MAX_SHORT_SIDE = 1080
    }
}

/** Fração recodificada, ou null (barra sem porcentagem) se a duração for desconhecida. */
internal fun encodeProgress(writtenUs: Long, durationUs: Long): Float? =
    if (durationUs <= 0) null else (writtenUs.toFloat() / durationUs).coerceIn(0f, 0.99f)

/** Repassa tudo ao muxer padrão, anotando em [writtenUs] até que ponto do vídeo já foi gravado. */
@OptIn(UnstableApi::class)
private class ProgressMuxerFactory(
    private val factory: Muxer.Factory,
    private val writtenUs: AtomicLong,
) : Muxer.Factory by factory {
    override fun create(path: String): Muxer {
        val muxer = factory.create(path)
        return object : Muxer by muxer {
            override fun writeSampleData(
                trackToken: Muxer.TrackToken,
                byteBuffer: ByteBuffer,
                bufferInfo: MediaCodec.BufferInfo,
            ) {
                // Lido antes de repassar: o muxer pode reaproveitar o bufferInfo.
                val time = bufferInfo.presentationTimeUs
                muxer.writeSampleData(trackToken, byteBuffer, bufferInfo)
                writtenUs.accumulateAndGet(time, ::maxOf)
            }
        }
    }
}
