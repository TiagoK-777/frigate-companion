package io.github.frigatecompanion.notify

import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.frigatecompanion.Languages
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.ObjectUpdate
import io.github.frigatecompanion.data.ReviewTracker
import io.github.frigatecompanion.data.Presence
import io.github.frigatecompanion.data.PresenceStatus
import io.github.frigatecompanion.data.PresenceTracker
import io.github.frigatecompanion.data.WifiState
import io.github.frigatecompanion.data.NotificationSettings
import io.github.frigatecompanion.data.ReviewMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/** Liga e desliga o monitor conforme os ajustes. */
object NotificationController {

    /** Inicia o serviço se as notificações estão ligadas e a conexão configurada; senão, para. */
    suspend fun sync(context: Context) {
        val app = context.applicationContext
        val enabled = app.container.notificationSettings.current().enabled
        val configured = app.container.settings.state.filterNotNull().first().isConfigured
        val intent = Intent(app, NotificationService::class.java)
        if (enabled && configured) {
            try {
                ContextCompat.startForegroundService(app, intent)
            } catch (e: IllegalStateException) {
                // Android 12+ não deixa iniciar em segundo plano fora das exceções (boot, toque...).
                // Tenta de novo quando o app for aberto.
            }
        } else {
            app.stopService(intent)
        }
    }
}

/**
 * Serviço em primeiro plano que mantém o WebSocket `/ws` do Frigate aberto e transforma as
 * mensagens do tópico `reviews` em notificações. Não precisa de MQTT, Web Push nem Firebase.
 */
class NotificationService : Service() {

    private val container get() = applicationContext.container
    // Uma thread só: conexão, reconexão e estado nunca correm em paralelo.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val tracker = ReviewTracker()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Languages.wrap(newBase))
    }

    // Derivado do cliente compartilhado (mesmo JWT, certificado e pool de conexões): só muda o
    // ping, que detecta conexões mortas, e tira o tempo limite de leitura (o socket fica ocioso).
    private val wsClient by lazy {
        container.api.client.newBuilder()
            .pingInterval(45, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    /** Ajustes salvos pelo usuário. */
    private var savedSettings = NotificationSettings()
    /** Ajustes que valem agora (com o horário de fora de casa, se for o caso). */
    @Volatile private var settings = NotificationSettings()
    private val presenceTracker = PresenceTracker()
    private var wifi: WifiState = WifiState.NotConnected
    private var presenceJob: Job? = null
    @Volatile private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var pauseJob: Job? = null
    private var attempt = 0
    private var started = false

    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // Voltou a rede: tenta já, sem esperar o intervalo de espera crescente.
            scope.launch {
                if (container.notificationStatus.value.state == MonitorStatus.State.RECONNECTING) reconnectNow()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Precisa ir para primeiro plano logo, a cada início (limite de 5 s do Android).
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            Notifier.SERVICE_NOTIFICATION_ID,
            Notifier.serviceNotification(this, container.notificationStatus.value, settings.pausedUntil, settings.quickPauseMinutes, presenceLabel()),
            type,
        )
        if (!started) {
            started = true
            start()
        } else {
            // Chamado de novo (app aberto, permissão alterada): relê o Wi-Fi, o Android não avisa
            // quando a permissão de localização muda.
            scope.launch { watchWifi() }
        }
        return START_STICKY
    }

    private fun start() {
        setStatus(MonitorStatus(MonitorStatus.State.CONNECTING))
        scope.launch {
            container.notificationSettings.settings.collect { s ->
                savedSettings = s
                updatePresence()
                // Pausa mudou (pelo app ou pela notificação): o bloco das Configurações rápidas acompanha.
                PauseTileService.requestUpdate(this@NotificationService)
                if (!s.enabled) {
                    stopSelf()
                    return@collect
                }
                schedulePauseEnd(s.pausedUntil)
                refreshServiceNotification()
            }
        }
        scope.launch { watchWifi() }
        // O serviço fica rodando: confere atualizações do app (no máximo uma vez por dia).
        scope.launch {
            while (true) {
                container.updates.checkIfDue()
                delay(6 * 60 * 60_000L)
            }
        }
        scope.launch {
            val connection = container.settings.state.filterNotNull().first()
            if (!connection.isConfigured) {
                setStatus(MonitorStatus(MonitorStatus.State.NOT_CONFIGURED))
            } else {
                connect()
                runCatching { connectivity.registerDefaultNetworkCallback(networkCallback) }
                // Trocou entre o endereço local e o principal: reconecta no novo.
                container.addresses.usingLocal.drop(1).collect { reconnectNow() }
            }
        }
    }

    override fun onDestroy() {
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        socket?.close(1000, null)
        socket = null
        scope.cancel()
        container.notificationStatus.value = MonitorStatus.STOPPED
        container.presenceStatus.value = null
        super.onDestroy()
    }

    // ---------- Conexão ----------

    private fun connect() {
        val request = Request.Builder().url(container.api.webSocketUrl()).build()
        socket = wsClient.newWebSocket(request, Listener())
    }

    private fun reconnectNow() {
        reconnectJob?.cancel()
        socket?.cancel()
        socket = null
        setStatus(MonitorStatus(MonitorStatus.State.CONNECTING))
        connect()
    }

    private fun scheduleReconnect(error: String?) {
        setStatus(MonitorStatus(MonitorStatus.State.RECONNECTING, error))
        val wait = BACKOFF_SECONDS[attempt.coerceAtMost(BACKOFF_SECONDS.lastIndex)]
        attempt++
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(wait * 1000L)
            if (socket == null) connect()
        }
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            scope.launch {
                if (socket !== webSocket) return@launch
                attempt = 0
                setStatus(MonitorStatus(MonitorStatus.State.CONNECTED))
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            // O /ws também manda estatísticas e estados das câmeras: descarta pelo texto o que não é
            // revisão nem objeto rastreado antes de interpretar o JSON inteiro.
            val now = System.currentTimeMillis()
            val toNotify = when {
                text.contains("\"reviews\"") ->
                    listOfNotNull(ReviewMessage.fromWebSocket(text)?.let { tracker.onReview(it, settings, now) })
                // Objetos entrando em zonas: a revisão nem sempre é atualizada quando isso acontece.
                text.contains("\"events\"") && text.contains("entered_zones") ->
                    ObjectUpdate.fromWebSocket(text)?.let { tracker.onObject(it, settings, now) }.orEmpty()
                else -> emptyList()
            }
            toNotify.forEach { review -> scope.launch { notify(review) } }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            lost(webSocket, null)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            lost(webSocket, response?.let { "HTTP ${it.code}" } ?: t.javaClass.simpleName)
        }

        private fun lost(webSocket: WebSocket, error: String?) {
            scope.launch {
                if (socket !== webSocket) return@launch
                socket = null
                scheduleReconnect(error)
            }
        }
    }

    // ---------- Notificações ----------

    private suspend fun notify(review: ReviewMessage) {
        val image = if (settings.showImage) loadImage(review) else null
        Notifier.showReview(this, review, image, settings.quickPauseMinutes)
    }

    /** Quadro da detecção com a caixa; se falhar, a miniatura do objeto ou a da revisão. */
    private suspend fun loadImage(review: ReviewMessage): Bitmap? {
        val api = container.api
        val urls = buildList {
            review.detections.firstOrNull()?.let {
                add(api.eventSnapshotUrl(it))
                add(api.eventThumbnailUrl(it))
            }
            review.thumbPath?.let { add(api.reviewThumbnailUrl(it)) }
        }
        for (url in urls) {
            val bytes = api.fetchBytes(url) ?: continue
            withContext(Dispatchers.Default) { decodeSampled(bytes) }?.let { return it }
        }
        return null
    }

    /** Decodifica reduzindo para ~720 px de largura (a notificação não mostra mais que isso). */
    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 720) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    // ---------- Estado ----------

    private fun setStatus(status: MonitorStatus) {
        if (container.notificationStatus.value == status) return
        container.notificationStatus.value = status
        refreshServiceNotification()
    }

    private fun refreshServiceNotification() {
        if (!Notifier.canPost(this)) return
        try {
            NotificationManagerCompat.from(this).notify(
                Notifier.SERVICE_NOTIFICATION_ID,
                Notifier.serviceNotification(this, container.notificationStatus.value, settings.pausedUntil, settings.quickPauseMinutes, presenceLabel()),
            )
        } catch (e: SecurityException) {
            // Sem permissão: o Android ainda mostra o aviso do serviço na gaveta de tarefas ativas.
        }
    }

    // ---------- Em casa / fora ----------

    private var wifiJob: Job? = null

    private fun watchWifi() {
        wifiJob?.cancel()
        wifiJob = scope.launch {
            WifiMonitor.states(this@NotificationService).collect {
                wifi = it
                updatePresence()
            }
        }
    }

    /** Recalcula em casa / fora e os ajustes que valem; agenda a confirmação de saída de casa. */
    private fun updatePresence() {
        val now = System.currentTimeMillis()
        presenceTracker.awayDelayMillis = savedSettings.awayDelayMinutes * 60_000L
        val presence = presenceTracker.update(wifi, savedSettings.homeSsids, now)
        settings = savedSettings.forPresence(presence)
        container.presenceStatus.value =
            if (savedSettings.homeAwayEnabled) PresenceStatus(presence, wifi) else null
        presenceJob?.cancel()
        presenceTracker.recheckAt()?.let { at ->
            presenceJob = scope.launch {
                delay((at - System.currentTimeMillis()).coerceAtLeast(0) + 500)
                updatePresence()
            }
        }
        refreshServiceNotification()
    }

    private fun presenceLabel(): String? = container.presenceStatus.value?.let {
        str(if (it.presence == Presence.HOME) R.string.presence_home else R.string.presence_away)
    }

    /** Atualiza o aviso fixo quando a pausa acaba. */
    private fun schedulePauseEnd(pausedUntil: Long) {
        pauseJob?.cancel()
        val wait = pausedUntil - System.currentTimeMillis()
        if (wait <= 0) return
        pauseJob = scope.launch {
            delay(wait + 1000)
            refreshServiceNotification()
        }
    }

    private companion object {
        val BACKOFF_SECONDS = longArrayOf(2, 5, 10, 30, 60)
    }
}
