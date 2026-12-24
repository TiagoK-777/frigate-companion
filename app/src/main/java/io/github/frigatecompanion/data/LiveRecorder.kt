package io.github.frigatecompanion.data

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.MediaExtractorCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** Gravação manual em andamento. */
data class LiveRecording(
    val camera: String,
    /** Relógio do aparelho desde o boot, só para contar a duração. */
    val startedAtElapsed: Long,
)

/** Resultado de uma gravação, para a tela avisar. */
sealed interface RecordingResult {
    /** Vídeo salvo em Filmes; [complete] = false se a transmissão caiu antes de o usuário parar. */
    data class Saved(val uri: Uri, val complete: Boolean) : RecordingResult

    /** Câmera sem stream no go2rtc: ficou só o evento no Frigate (instantes em segundos Unix). */
    data class OnlyInFrigate(val camera: String, val start: Double, val end: Double) : RecordingResult

    data class Failed(val message: String?) : RecordingResult
}

/**
 * Botão de gravar do ao vivo. O principal é a cópia no celular: numa invasão, o servidor pode ser
 * levado ou quebrado logo depois. Por isso ela começa sem esperar resposta do Frigate, vai direto
 * para o disco, é salva em Filmes sem perguntar nada e também quando a transmissão cai. Se o app
 * morrer no meio, [recover] salva o que ficou na próxima abertura.
 *
 * Junto, abre um evento manual no Frigate (o "sob demanda" da interface web), que é só um extra: as
 * falhas dele não atrapalham a cópia. Ele fica aberto até alguém encerrar, então o id fica anotado
 * até o Frigate confirmar o fim.
 */
class LiveRecorder(
    private val context: Context,
    private val api: FrigateApi,
    private val downloads: ClipDownloader,
    private val scope: CoroutineScope,
) {
    private class Session(val recording: LiveRecording, val capture: StreamCapture?, val event: Deferred<String>?)

    private val prefs = context.getSharedPreferences("live_recorder", Context.MODE_PRIVATE)

    // Fora do cache: o sistema pode limpar o cache sem avisar.
    private val dir = File(context.noBackupFilesDir, "recordings")
    private val mutex = Mutex()
    private var session: Session? = null
    private val _state = MutableStateFlow<LiveRecording?>(null)
    val state: StateFlow<LiveRecording?> = _state.asStateFlow()

    private val _saving = MutableStateFlow(0)

    /** Gravações já encerradas que ainda estão sendo passadas para Filmes. */
    val saving: StateFlow<Int> = _saving.asStateFlow()

    private val _result = MutableStateFlow<RecordingResult?>(null)

    /** Resultado da última gravação, até a tela mostrar (também depois de sair e voltar ao app). */
    val result: StateFlow<RecordingResult?> = _result.asStateFlow()

    private val _requested = MutableStateFlow<String?>(null)

    /** Câmera que deve começar a gravar assim que o ao vivo dela abrir (pedido da notificação). */
    val requested: StateFlow<String?> = _requested.asStateFlow()

    fun request(camera: String) {
        _requested.value = camera
    }

    /** Atende o pedido uma vez só; false se não era desta câmera. */
    fun takeRequest(camera: String): Boolean = _requested.compareAndSet(camera, null)

    fun consume(result: RecordingResult) {
        _result.compareAndSet(result, null)
    }

    /**
     * [stream] = stream do go2rtc a copiar (null se a câmera não tem). [withEvent] = a câmera grava
     * no Frigate. Só lança exceção quando não há cópia no celular e o Frigate recusa o evento.
     */
    suspend fun start(camera: String, stream: String?, withEvent: Boolean) = scope.async {
        mutex.withLock {
            if (session != null) return@withLock
            _result.value = null
            val capture = stream?.let {
                val file = File(dir, "${camera}_${System.currentTimeMillis() / 1000}.mp4")
                StreamCapture(MseStream(api, it), file, scope)
            }
            val event = if (withEvent) scope.async { openEvent(camera) } else null
            if (capture == null) event?.await()
            val recording = LiveRecording(camera, SystemClock.elapsedRealtime())
            val started = Session(recording, capture, event)
            session = started
            _state.value = recording
            // A transmissão caiu: salva já o que veio, sem esperar o usuário parar.
            if (capture != null) {
                scope.launch {
                    capture.await()
                    finish(started)
                }
            }
        }
    }.await()

    /** Encerra e salva; o desfecho sai em [result]. */
    suspend fun stop() {
        scope.async { session?.let { finish(it) } }.await()
    }

    /** Encerra a gravação de [camera] sem esperar (saída da tela ou do app). */
    fun stopInBackground(camera: String) {
        // O mutex faz o fim esperar um início ainda em andamento. Só a desta câmera: ao trocar de
        // câmera pela notificação, a gravação nova pode começar antes de este pedido rodar.
        scope.launch { mutex.withLock { session }?.takeIf { it.recording.camera == camera }?.let { finish(it) } }
    }

    private suspend fun finish(target: Session) = mutex.withLock {
        if (session !== target) return@withLock
        val seconds = (SystemClock.elapsedRealtime() - target.recording.startedAtElapsed) / 1000.0
        val copy = target.capture?.stop()
        session = null
        _state.value = null
        target.event?.let { closeEvent(it) }
        when {
            copy == null -> {
                val end = System.currentTimeMillis() / 1000.0
                _result.value = RecordingResult.OnlyInFrigate(target.recording.camera, end - seconds, end)
            }
            copy.file == null -> _result.value = RecordingResult.Failed(null)
            // Fora do mutex: num vídeo longo demora, e já dá para começar outra gravação.
            else -> scope.launch {
                _saving.update { it + 1 }
                _result.value = try {
                    RecordingResult.Saved(save(copy.file), copy.complete)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // O arquivo continua em [dir]; recover() tenta de novo na próxima abertura.
                    RecordingResult.Failed(e.friendlyMessage())
                } finally {
                    _saving.update { it - 1 }
                }
            }
        }
    }

    /** Passa a gravação para Filmes e só então apaga a de trabalho. */
    private suspend fun save(file: File): Uri = withContext(Dispatchers.IO) {
        val remuxed = File(dir, file.name + ".tmp")
        try {
            val good = try {
                remux(context, file, remuxed, REMUX_LIMIT_MS)
                // Se o leitor desistiu num ponto corrompido, o original tem mais vídeo.
                remuxed.length() > file.length() * 9 / 10
            } catch (e: Exception) {
                false // defeito ou demora: melhor o original em Filmes já
            }
            downloads.saveToMovies(if (good) remuxed else file, file.name).also { file.delete() }
        } finally {
            remuxed.delete()
        }
    }

    /** Na abertura do app: salva gravações e encerra eventos que ficaram de quando ele morreu. */
    fun recover() {
        // Lista já aqui, para não pegar uma gravação que comece logo em seguida.
        val files = dir.listFiles().orEmpty()
        val events = pendingEvents()
        if (files.isEmpty() && events.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            for (file in files) {
                if (file.extension != "mp4" || file.length() == 0L) {
                    file.delete()
                } else {
                    runCatching { save(file) }.onSuccess {
                        _result.compareAndSet(null, RecordingResult.Saved(it, complete = false))
                    }
                }
            }
        }
        events.forEach { id -> scope.launch { runCatching { endEvent(id) } } }
    }

    // ---------- Evento no Frigate ----------

    private suspend fun openEvent(camera: String): String {
        val id = api.startManualEvent(camera)
        updatePending { it + id }
        return id
    }

    private fun closeEvent(event: Deferred<String>) {
        scope.launch { runCatching { endEvent(event.await()) } }
    }

    private suspend fun endEvent(id: String) {
        var attempt = 1
        while (true) {
            try {
                api.endManualEvent(id)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is FrigateException && e.code == 404) break // já não existe: nada a encerrar
                if (attempt++ == ATTEMPTS) throw e
                delay(2_000)
            }
        }
        updatePending { it - id }
    }

    private fun pendingEvents(): Set<String> = prefs.getStringSet(KEY_PENDING, null).orEmpty().toSet()

    // commit(): o id precisa estar no disco antes de o processo poder morrer.
    @SuppressLint("ApplySharedPref")
    private fun updatePending(change: (Set<String>) -> Set<String>) = synchronized(prefs) {
        prefs.edit().putStringSet(KEY_PENDING, change(pendingEvents())).commit()
    }

    private companion object {
        const val KEY_PENDING = "pending_events"
        const val ATTEMPTS = 3
        const val REMUX_LIMIT_MS = 10_000L
    }
}

/** Origem dos bytes da gravação. [read] devolve um fragmento por vez, -1 no fim. */
internal interface CaptureSource {
    fun open()
    fun read(buffer: ByteArray): Int
    fun close()
}

@OptIn(UnstableApi::class)
private class MseStream(private val api: FrigateApi, private val stream: String) : CaptureSource {
    private val source = MseDataSource(api.client)
    override fun open() {
        source.open(DataSpec(Uri.parse(api.mseUrl(stream))))
    }
    override fun read(buffer: ByteArray) = source.read(buffer, 0, buffer.size)
    override fun close() = source.close()
}

/** Copia o MP4 fragmentado do go2rtc para [file] até [stop] ou a transmissão cair, sem decodificar. */
internal class StreamCapture(source: CaptureSource, private val file: File, scope: CoroutineScope) {
    /** [file] = null se não veio nada. */
    class Result(val file: File?, val complete: Boolean)

    @Volatile
    private var stopped = false

    private val job = scope.async(Dispatchers.IO) {
        var complete = true
        try {
            file.parentFile?.mkdirs()
            source.open()
            file.outputStream().use { output ->
                // Maior que qualquer mensagem do go2rtc: cada leitura traz um fragmento inteiro.
                val buffer = ByteArray(1024 * 1024)
                var sinceCheck = 0
                while (!stopped) {
                    val n = source.read(buffer)
                    if (stopped) break
                    if (n < 0) throw IOException("fim da transmissão")
                    output.write(buffer, 0, n)
                    sinceCheck += n
                    if (sinceCheck > SPACE_CHECK_BYTES) {
                        sinceCheck = 0
                        if (file.usableSpace < MIN_FREE_BYTES) throw IOException("sem espaço")
                    }
                }
            }
        } catch (e: IOException) {
            complete = false // o que já veio continua valendo
        } finally {
            source.close()
        }
        result(complete)
    }

    private fun result(complete: Boolean) = Result(file.takeIf { it.length() > 0 }, complete)

    suspend fun await(): Result = job.await()

    /** Se a câmera travou, não espera a leitura pendente desistir: o que veio já está no disco. */
    suspend fun stop(): Result {
        stopped = true
        return withTimeoutOrNull(STOP_TIMEOUT_MS) { job.await() } ?: result(complete = false)
    }

    private companion object {
        const val SPACE_CHECK_BYTES = 8 * 1024 * 1024
        const val MIN_FREE_BYTES = 300L * 1024 * 1024
        const val STOP_TIMEOUT_MS = 2_000L
    }
}

/**
 * Reescreve o MP4 fragmentado como um MP4 comum, sem recodificar: com a duração no cabeçalho, a
 * galeria mostra o tempo certo e dá para avançar. Passando de [limitMs], desiste com IOException.
 *
 * O leitor é o do Media3: o MediaExtractor do Android relê o arquivo a cada quadro do MP4
 * fragmentado, e o tempo crescia com o quadrado da duração (17 s para 30 s de vídeo).
 */
@OptIn(UnstableApi::class)
private fun remux(context: Context, input: File, output: File, limitMs: Long) {
    val deadline = SystemClock.elapsedRealtime() + limitMs
    val extractor = MediaExtractorCompat(context)
    val muxer = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    try {
        extractor.setDataSource(Uri.fromFile(input), 0)
        val tracks = HashMap<Int, Int>()
        var maxSample = 2 * 1024 * 1024
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxSample = maxOf(maxSample, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }
            tracks[i] = muxer.addTrack(format)
            extractor.selectTrack(i)
        }
        muxer.start()
        val buffer = ByteBuffer.allocate(maxSample)
        val info = MediaCodec.BufferInfo()
        while (true) {
            if (SystemClock.elapsedRealtime() > deadline) throw IOException("conversão demorada")
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
            info.set(0, size, extractor.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            muxer.writeSampleData(tracks.getValue(extractor.sampleTrackIndex), buffer, info)
            extractor.advance()
        }
        muxer.stop()
    } finally {
        muxer.release()
        extractor.release()
    }
}
