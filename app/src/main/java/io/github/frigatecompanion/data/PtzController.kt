package io.github.frigatecompanion.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Envia comandos PTZ pelo WebSocket `/ws` do Frigate, no tópico `{camera}/ptz`.
 *
 * A conexão só é aberta no primeiro comando e deve ser fechada com [close]
 * ao sair da tela, porque o Frigate também envia por ela eventos e estatísticas.
 */
class PtzController(private val api: FrigateApi, private val camera: String) {

    @Volatile
    private var socket: WebSocket? = null

    private val listener = object : WebSocketListener() {
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (socket === webSocket) socket = null
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (socket === webSocket) socket = null
        }
    }

    private fun ensureSocket(): WebSocket =
        socket ?: synchronized(this) {
            socket ?: api.client
                .newWebSocket(Request.Builder().url(api.webSocketUrl()).build(), listener)
                .also { socket = it }
        }

    private fun send(command: String) {
        val message = buildJsonObject {
            put("topic", "$camera/ptz")
            put("payload", command)
            put("retain", false)
        }.toString()
        // O OkHttp enfileira a mensagem até a conexão abrir.
        if (!ensureSocket().send(message)) {
            socket = null
            ensureSocket().send(message)
        }
    }

    fun move(direction: Direction) = send("MOVE_${direction.name}")
    fun zoomIn() = send("ZOOM_IN")
    fun zoomOut() = send("ZOOM_OUT")
    fun stop() = send("STOP")
    fun goToPreset(preset: String) = send("preset_$preset")

    fun close() {
        socket?.close(1000, null)
        socket = null
    }

    enum class Direction { UP, DOWN, LEFT, RIGHT }
}
