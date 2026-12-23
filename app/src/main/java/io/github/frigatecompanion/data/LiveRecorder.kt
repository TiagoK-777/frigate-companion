package io.github.frigatecompanion.data

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Gravação manual em andamento. */
data class LiveRecording(
    val camera: String,
    val eventId: String,
    /** Relógio do aparelho desde o boot, só para contar a duração. */
    val startedAtElapsed: Long,
)

/**
 * Trecho gravado, em segundos Unix no relógio do servidor. [file] é a cópia feita no celular durante
 * a gravação (null se o stream não veio); [complete] = false se ela parou antes do fim.
 */
data class RecordedClip(
    val camera: String,
    val start: Double,
    val end: Double,
    val file: File?,
    val complete: Boolean,
)

/**
 * Botão de gravar do ao vivo: abre um evento manual no Frigate (o mesmo "sob demanda" da
 * interface web) e, ao mesmo tempo, copia o stream para um arquivo no celular. A cópia é necessária
 * porque, com a retenção em `mode: motion` (padrão), o Frigate descarta os trechos sem movimento
 * mesmo durante um evento manual.
 *
 * O evento fica aberto até alguém encerrar, então ele nunca pode ficar órfão: tudo roda no escopo
 * do app (sair da tela não corta a chamada) e o id fica gravado até o Frigate confirmar o fim; se
 * o processo morrer no meio, [endPending] encerra na próxima abertura.
 */
class LiveRecorder(context: Context, private val api: FrigateApi, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("live_recorder", Context.MODE_PRIVATE)
    private val dir = File(context.cacheDir, "recordings")
    private val mutex = Mutex()
    private var capture: StreamCapture? = null
    private val _state = MutableStateFlow<LiveRecording?>(null)
    val state: StateFlow<LiveRecording?> = _state.asStateFlow()

    private val _finished = MutableStateFlow<RecordedClip?>(null)

    /** Última gravação, até a tela oferecer para salvar (também depois de sair e voltar ao app). */
    val finished: StateFlow<RecordedClip?> = _finished.asStateFlow()

    /** [stream] = stream do go2rtc a copiar; null grava só no Frigate. Lança exceção se o Frigate recusar. */
    suspend fun start(camera: String, stream: String?) = scope.async {
        mutex.withLock {
            if (_state.value != null) return@withLock
            val id = api.startManualEvent(camera)
            prefs.edit().putString(KEY_PENDING, id).commit()
            _finished.value = null
            withContext(Dispatchers.IO) {
                dir.deleteRecursively() // sobras de gravações que ninguém quis salvar
                dir.mkdirs()
            }
            capture = stream?.let { StreamCapture(api, it, File(dir, "$id.mp4"), scope) }
            _state.value = LiveRecording(camera, id, SystemClock.elapsedRealtime())
        }
    }.await()

    /** Encerra e publica o trecho em [finished]. Lança exceção se não conseguir encerrar o evento. */
    suspend fun stop() = scope.async { stopLocked() }.await()

    /** Encerra sem esperar (saída da tela ou do app). */
    fun stopInBackground() {
        scope.launch { runCatching { stopLocked() } }
    }

    /** O arquivo foi entregue ao [ClipDownloader]: não oferece mais. */
    fun consume(clip: RecordedClip) {
        _finished.compareAndSet(clip, null)
    }

    /** O usuário não quis salvar. */
    fun discard(clip: RecordedClip) {
        consume(clip)
        scope.launch(Dispatchers.IO) { clip.file?.delete() }
    }

    // O mutex faz o fim esperar um início ainda em andamento.
    private suspend fun stopLocked() = mutex.withLock {
        val recording = _state.value ?: return@withLock
        val seconds = (SystemClock.elapsedRealtime() - recording.startedAtElapsed) / 1000.0
        try {
            coroutineScope {
                val copy = async { capture?.stop() }
                try {
                    end(recording.eventId)
                } finally {
                    val start = manualEventStart(recording.eventId) ?: (System.currentTimeMillis() / 1000.0 - seconds)
                    val result = withContext(NonCancellable) { copy.await() }
                    _finished.value =
                        RecordedClip(recording.camera, start, start + seconds, result?.file, result?.complete ?: true)
                }
            }
        } finally {
            capture = null
            _state.value = null
        }
    }

    /** Encerra o que ficou aberto quando o app morreu durante uma gravação. */
    fun endPending() {
        val id = prefs.getString(KEY_PENDING, null) ?: return
        scope.launch { mutex.withLock { if (_state.value == null) runCatching { end(id) } } }
    }

    private suspend fun end(id: String) {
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
        prefs.edit().remove(KEY_PENDING).apply()
    }

    private companion object {
        const val KEY_PENDING = "pending_event"
        const val ATTEMPTS = 3
    }
}

/** O id de um evento do Frigate começa pelo instante de criação no relógio do servidor. */
internal fun manualEventStart(eventId: String): Double? = eventId.substringBefore('-').toDoubleOrNull()?.takeIf { it > 0 }

/** Copia o MP4 fragmentado do go2rtc para [file] até [stop], sem decodificar nada. */
@OptIn(UnstableApi::class)
private class StreamCapture(api: FrigateApi, stream: String, private val file: File, scope: CoroutineScope) {
    class Result(val file: File?, val complete: Boolean)

    @Volatile
    private var stopped = false

    private val job = scope.async(Dispatchers.IO) {
        val source = MseDataSource(api.client)
        var written = 0L
        var complete = true
        try {
            source.open(DataSpec(Uri.parse(api.mseUrl(stream))))
            file.outputStream().use { output ->
                // Maior que qualquer mensagem do go2rtc: cada leitura traz um fragmento inteiro,
                // e parar entre leituras não corta o último no meio.
                val buffer = ByteArray(1024 * 1024)
                var sinceCheck = 0
                while (!stopped) {
                    val n = source.read(buffer, 0, buffer.size)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    written += n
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
        Result(file.takeIf { written > 0 }, complete)
    }

    /** Se a câmera travou, a leitura pendente ainda leva até 10 s para desistir. */
    suspend fun stop(): Result {
        stopped = true
        return job.await()
    }

    private companion object {
        const val SPACE_CHECK_BYTES = 8 * 1024 * 1024
        const val MIN_FREE_BYTES = 300L * 1024 * 1024
    }
}
