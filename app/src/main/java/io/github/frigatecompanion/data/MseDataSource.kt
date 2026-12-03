package io.github.frigatecompanion.data

import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Ao vivo pelo protocolo MSE do go2rtc: abre o WebSocket, pede os codecs que o aparelho
 * decodifica e recebe um MP4 fragmentado contínuo, entregue ao ExoPlayer como se fosse um
 * arquivo progressivo sem fim. Usa o cliente do app (JWT e certificado fixado).
 */
@UnstableApi
class MseDataSource(private val client: OkHttpClient) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(private val client: OkHttpClient) : DataSource.Factory {
        override fun createDataSource(): DataSource = MseDataSource(client)
    }

    private sealed interface Chunk {
        class Data(val bytes: ByteArray) : Chunk
        class Failure(val error: IOException) : Chunk
    }

    private val queue = LinkedBlockingQueue<Chunk>(MAX_QUEUED_CHUNKS)
    private var socket: WebSocket? = null
    private var uri: Uri? = null
    private var current: ByteArray? = null
    private var offset = 0

    @Volatile
    private var closed = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        closed = false
        socket = client.newWebSocket(Request.Builder().url(dataSpec.uri.toString()).build(), Listener())
        // Espera o primeiro pedaço para que falhas de conexão apareçam já no open().
        val first = take() ?: throw IOException(str(R.string.error_stream_ended))
        current = first
        offset = 0
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, bufferOffset: Int, length: Int): Int {
        if (length == 0) return 0
        var chunk = current
        while (chunk == null || offset >= chunk.size) {
            chunk = take() ?: return C.RESULT_END_OF_INPUT
            current = chunk
            offset = 0
        }
        val count = minOf(length, chunk.size - offset)
        System.arraycopy(chunk, offset, buffer, bufferOffset, count)
        offset += count
        bytesTransferred(count)
        return count
    }

    /** Próximo pedaço de vídeo; null quando o stream foi fechado por nós. */
    private fun take(): ByteArray? {
        while (true) {
            if (closed) return null
            val chunk = try {
                queue.poll(READ_TIMEOUT_S, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException(e)
            } ?: throw IOException(str(R.string.error_no_camera_data, READ_TIMEOUT_S))
            when (chunk) {
                is Chunk.Data -> return chunk.bytes
                is Chunk.Failure -> throw chunk.error
            }
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val wasOpen = socket != null
        closed = true
        socket?.cancel()
        socket = null
        queue.clear()
        current = null
        uri = null
        if (wasOpen) transferEnded()
    }

    private fun fail(error: IOException) {
        // Garante espaço para o erro mesmo com a fila cheia.
        queue.clear()
        queue.offer(Chunk.Failure(error))
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send("""{"type":"mse","value":"$CODECS"}""")
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (closed) return
            // Se o player não acompanhar, descarta em vez de crescer a memória sem limite.
            if (!queue.offer(Chunk.Data(bytes.toByteArray()))) {
                fail(IOException(str(R.string.error_device_too_slow)))
                webSocket.cancel()
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
            val type = (message["type"] as? JsonPrimitive)?.contentOrNull
            if (type == "error") {
                val value = (message["value"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                fail(IOException(if (value.contains("codecs")) str(R.string.error_codec_unsupported, value) else value))
                webSocket.close(1000, null)
            }
            // "mse" só confirma o tipo de mídia; o vídeo vem nas mensagens binárias.
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (closed) return
            val code = response?.code
            fail(
                when (code) {
                    401, 403 -> IOException(str(R.string.error_live_denied, code))
                    404 -> IOException(str(R.string.error_live_unavailable))
                    else -> t as? IOException ?: IOException(t)
                },
            )
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!closed) fail(IOException(str(R.string.error_server_closed_stream)))
        }
    }

    private companion object {
        /** Codecs pedidos ao go2rtc (H.264, H.265 e AAC; o ExoPlayer decodifica todos). */
        const val CODECS = "avc1.640029,avc1.64002A,avc1.640033,hvc1.1.6.L153.B0,mp4a.40.2,mp4a.40.5"
        const val MAX_QUEUED_CHUNKS = 512
        const val READ_TIMEOUT_S = 10L
    }
}
