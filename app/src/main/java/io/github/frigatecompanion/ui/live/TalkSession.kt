package io.github.frigatecompanion.ui.live

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.StringRes
import io.github.frigatecompanion.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Situação do áudio bidirecional (falar pela câmera). */
sealed interface TalkStatus {
    data object Connecting : TalkStatus
    data object Talking : TalkStatus
    data class Failed(@StringRes val message: Int) : TalkStatus
}

/** Mensagem do WebSocket do go2rtc, já classificada. */
internal sealed interface TalkSignal {
    data class Answer(val sdp: String) : TalkSignal
    data class Candidate(val value: String) : TalkSignal
    data class Error(val message: String) : TalkSignal
}

/** `{"type": "webrtc/answer", "value": "..."}` e afins; null para o que não interessa. */
internal fun parseTalkSignal(text: String): TalkSignal? {
    val obj = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
    val value = (obj["value"] as? JsonPrimitive)?.contentOrNull ?: ""
    return when ((obj["type"] as? JsonPrimitive)?.contentOrNull) {
        "webrtc/answer" -> TalkSignal.Answer(value)
        "webrtc/candidate" -> TalkSignal.Candidate(value)
        "error" -> TalkSignal.Error(value)
        else -> null
    }
}

/**
 * Fala pela câmera: manda o microfone ao backchannel do go2rtc por WebRTC, como a interface
 * web do Frigate (uma conexão separada, só com áudio "sendonly"; o vídeo continua no player).
 *
 * O WebRTC roda num WebView invisível (o Chromium do sistema, sem biblioteca extra no APK).
 * A sinalização vai pelo WebSocket `/live/webrtc/api/ws` usando o [client] do app, que já
 * leva o JWT e confia no certificado fixado. O WebView não acessa a rede por conta própria.
 */
@SuppressLint("SetJavaScriptEnabled")
class TalkSession(
    context: Context,
    private val client: OkHttpClient,
    private val url: String,
    private val onStatus: (TalkStatus) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var finished = false

    val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        // O app já tem a permissão do microfone (pedida antes de criar a sessão).
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                    request.deny()
                }
            }
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (!finished && socket == null) connect()
            }
        }
        addJavascriptInterface(Bridge(), "Android")
    }

    private val timeout = Runnable { fail(R.string.talk_error_connection) }

    fun start() {
        onStatus(TalkStatus.Connecting)
        main.postDelayed(timeout, TIMEOUT_MS)
        val html = webView.context.assets.open("talk.html").bufferedReader().use { it.readText() }
        // Origem https (só nominal, nada é baixado dela): o getUserMedia exige contexto seguro.
        webView.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
    }

    fun stop() {
        if (finished) return
        finished = true
        main.removeCallbacks(timeout)
        socket?.close(1000, null)
        socket = null
        webView.evaluateJavascript("stop()", null)
        // Dá tempo de o JS soltar o microfone antes de destruir o WebView.
        main.postDelayed({ webView.destroy() }, 300)
    }

    private fun connect() {
        socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                js("start([])")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val signal = parseTalkSignal(text)) {
                    is TalkSignal.Answer -> js("answer(${quote(signal.sdp)})")
                    is TalkSignal.Candidate -> js("candidate(${quote(signal.value)})")
                    // O go2rtc responde com erro quando não consegue ligar o áudio ao backchannel.
                    is TalkSignal.Error -> fail(R.string.talk_error_refused)
                    null -> Unit
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                fail(R.string.talk_error_connection)
            }
        })
    }

    private fun send(type: String, value: String) {
        socket?.send(buildJsonObject { put("type", type); put("value", value) }.toString())
    }

    private fun js(code: String) = main.post { if (!finished) webView.evaluateJavascript(code, null) }

    private fun fail(@StringRes message: Int) = main.post {
        if (finished) return@post
        stop()
        onStatus(TalkStatus.Failed(message))
    }

    /** Chamado pelo JavaScript (numa thread do WebView). */
    private inner class Bridge {
        @JavascriptInterface
        fun onOffer(sdp: String) = send("webrtc/offer", sdp)

        @JavascriptInterface
        fun onCandidate(candidate: String) = send("webrtc/candidate", candidate)

        @JavascriptInterface
        fun onState(state: String, detail: String) {
            when (state) {
                "connected" -> main.post {
                    if (finished) return@post
                    main.removeCallbacks(timeout)
                    onStatus(TalkStatus.Talking)
                }
                "mic_error" -> fail(R.string.talk_error_mic)
                // "disconnected" pode ser passageiro (o WebRTC tenta de novo); "failed" é definitivo.
                "failed" -> fail(R.string.talk_error_connection)
            }
        }
    }

    private companion object {
        const val BASE_URL = "https://appassets.androidplatform.net/"
        const val TIMEOUT_MS = 15_000L

        fun quote(s: String) = JsonPrimitive(s).toString()
    }
}
