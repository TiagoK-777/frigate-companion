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
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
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
import io.github.frigatecompanion.data.OfflineTracker
import io.github.frigatecompanion.data.ReviewMessage
import io.github.frigatecompanion.data.ServerStats
import io.github.frigatecompanion.data.UsageTracker
import io.github.frigatecompanion.data.parseStatsMessage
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
                // O vigia e o alarme tentam de novo depois.
            } catch (e: SecurityException) {
                // Permissão de primeiro plano retirada/alterada: idem, tenta nas próximas rodadas.
            }
            // Duas redes de segurança: WorkManager (15 min) e alarme (5 min / ao remover dos recentes).
            ServiceWatchdog.schedule(app)
            ServiceReviveReceiver.scheduleNext(app)
        } else {
            app.stopService(intent)
            ServiceWatchdog.cancel(app)
            ServiceReviveReceiver.cancel(app)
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
    private val briefWakeLock by lazy { BriefWakeLock.forContext(this, "frigatecompanion:notify") }
    /** Libera o wake lock do handshake atual (idempotente); limpo quando conecta, cai ou destrói. */
    @Volatile private var lastConnectLock: (() -> Unit)? = null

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
    @Volatile private var lastReconnectKickMs = 0L
    @Volatile private var networkCallbackRegisteredMs = 0L
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // O registro inicial devolve as redes já ativas; ignora essa rajada para não
            // derrubar o primeiro handshake do socket.
            if (System.currentTimeMillis() - networkCallbackRegisteredMs < REGISTRATION_SETTLE_MS) return
            // Voltou a rede (ou trocou, ex.: Wi-Fi -> 4G): tenta já, sem esperar o intervalo
            // crescente. O socket pode continuar "conectado" na rede antiga até o ping falhar.
            scope.launch {
                val state = container.notificationStatus.value.state
                val needsKick = state == MonitorStatus.State.RECONNECTING ||
                    (state == MonitorStatus.State.CONNECTED && network != connectedNetwork)
                if (!needsKick) return@launch
                val now = System.currentTimeMillis()
                if (now - lastReconnectKickMs < RECONNECT_KICK_THROTTLE_MS) return@launch
                lastReconnectKickMs = now
                reconnectNow()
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
        try {
            ServiceCompat.startForeground(
                this,
                Notifier.SERVICE_NOTIFICATION_ID,
                Notifier.serviceNotification(this, container.notificationStatus.value, settings.pausedUntil, settings.quickPauseMinutes, presenceLabel()),
                type,
            )
        } catch (e: IllegalStateException) {
            // Android 12+ pode recusar o primeiro plano num reinício pelo START_STICKY;
            // sem ele o serviço não pode continuar, então encerra sem insistir.
            stopSelf()
            return START_NOT_STICKY
        } catch (e: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            start()
        } else {
            // Chamado de novo (app aberto, permissão alterada, alarme/vigia): relê o Wi-Fi e,
            // se estava esperando o backoff, tenta reconectar agora.
            scope.launch {
                if (container.notificationStatus.value.state == MonitorStatus.State.RECONNECTING) reconnectNow()
                watchWifi()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Tirar o app dos recentes pode derrubar o processo inteiro no Xiaomi/Samsung. Agenda um
        // disparo logo depois; o sync relê os ajustes e só religa se as notificações estiverem ligadas.
        ServiceReviveReceiver.scheduleImmediate(applicationContext)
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
                clearDisabledAlerts()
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
                offline.restore(container.notificationSettings.offlineNotified())
                clearDisabledAlerts()
                connect()
                networkCallbackRegisteredMs = System.currentTimeMillis()
                runCatching { connectivity.registerDefaultNetworkCallback(networkCallback) }
                // Trocou entre o endereço local e o principal: reconecta no novo.
                container.addresses.usingLocal.drop(1).collect { reconnectNow() }
            }
        }
    }

    override fun onDestroy() {
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        lastConnectLock?.invoke()
        lastConnectLock = null
        socket?.close(1000, null)
        socket = null
        scope.cancel()
        container.notificationStatus.value = MonitorStatus.STOPPED
        container.presenceStatus.value = null
        super.onDestroy()
    }

    // ---------- Conexão ----------

    private fun connect() {
        // Segura a CPU só durante o handshake (TCP + TLS): sem isso o Doze pode suspender a
        // rede no meio da conexão. Solta no onOpen/lost ou no timeout curto. Nunca segura no
        // delay do backoff entre tentativas.
        lastConnectLock?.invoke()
        val lock = briefWakeLock.acquire(RECONNECT_WAKELOCK_MS)
        lastConnectLock = lock
        val request = Request.Builder().url(container.api.webSocketUrl()).build()
        socket = wsClient.newWebSocket(request, Listener(lock))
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

    private inner class Listener(private val releaseConnectLock: () -> Unit) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            // Handshake terminou: já pode deixar a CPU voltar a dormir, sem esperar a corrotina.
            releaseConnectLock()
            scope.launch {
                if (socket !== webSocket) return@launch
                attempt = 0
                setStatus(MonitorStatus(MonitorStatus.State.CONNECTED))
                onServerConnected()
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            // O /ws também manda os estados das câmeras: descarta pelo texto o que não é
            // revisão nem objeto rastreado antes de interpretar o JSON inteiro.
            // As estatísticas (uma vez por minuto) trazem as câmeras sem vídeo e o uso do servidor.
            val now = System.currentTimeMillis()
            if ((settings.offlineCameras || settings.highUsageAlerts) && text.contains("\"stats\"")) {
                parseStatsMessage(text)?.let { stats ->
                    scope.launch { if (socket === webSocket) onStats(stats) }
                    return
                }
            }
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
            lost(webSocket, null, serverDown = true)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            lost(
                webSocket,
                response?.let { "HTTP ${it.code}" } ?: t.javaClass.simpleName,
                // Respondeu, mesmo recusando (ex.: 401): está no ar. 5xx = proxy no ar, Frigate não.
                serverDown = response == null || response.code >= 500,
            )
        }

        private fun lost(webSocket: WebSocket, error: String?, serverDown: Boolean) {
            // Só libera o lock DESTE socket (a soltura é idempotente), nunca o do novo socket.
            releaseConnectLock()
            scope.launch {
                if (socket !== webSocket) return@launch
                socket = null
                scheduleReconnect(error)
                onServerFailure(serverDown)
            }
        }
    }

    // ---------- Notificações ----------

    private suspend fun notify(review: ReviewMessage): Unit = briefWakeLock.around(NOTIFY_WAKELOCK_MS) {
        // Com a tela desligada, evita a CPU suspender entre baixar o quadro e chamar notify().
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

    // ---------- Câmera ou servidor fora do ar, uso alto ----------

    private val offline = OfflineTracker()
    private var offlineCheck: Job? = null
    /** Rede em que a última conexão funcionou, e se ela tinha internet. */
    private var connectedNetwork: Network? = null
    private var connectedWithInternet = false

    private val cpuUsage = UsageTracker()
    private val memUsage = UsageTracker()

    private fun onStats(stats: ServerStats) {
        if (stats.cameras.isNotEmpty()) onCameraStates(stats.cameras.associate { it.name to it.offline })
        val s = settings
        if (!s.highUsageAlerts) return
        onUsage(cpuUsage, stats.cpuPercent, s.cpuLimit, memory = false)
        onUsage(memUsage, stats.memPercent, s.memLimit, memory = true)
    }

    private fun onUsage(tracker: UsageTracker, percent: Double?, limit: Int, memory: Boolean) {
        when (tracker.onSample(percent, limit, SystemClock.elapsedRealtime())) {
            UsageTracker.Result.DUE -> if (percent != null && canAlert()) {
                Notifier.showHighUsage(this, memory, percent.toInt(), (UsageTracker.HOLD / 60_000).toInt())
                tracker.markAlerted()
            }
            UsageTracker.Result.NORMAL -> Notifier.cancelHighUsage(this, memory)
            UsageTracker.Result.NONE -> Unit
        }
    }

    private fun onCameraStates(cameras: Map<String, Boolean>) {
        val s = settings
        if (!s.offlineCameras || offlineCheck?.isActive == true) return
        val watched = if (s.cameras.isEmpty()) cameras else cameras.filterKeys { it in s.cameras }
        val step = offline.onCameras(watched, SystemClock.elapsedRealtime(), s.offlineDelayMinutes * 60_000L)
        step.recovered.forEach { Notifier.showOffline(this, it, online = true) }
        step.gone.forEach { Notifier.cancelOffline(this, it) }
        offlineCheck = scope.launch {
            briefWakeLock.around(NOTIFY_WAKELOCK_MS) {
                if (step.recovered.isNotEmpty() || step.gone.isNotEmpty()) saveOffline()
                // Pausado ou sem permissão: continua pendente e avisa depois, se ainda estiver fora.
                if (step.due.isNotEmpty() && canAlert()) alertCameras(step.due)
            }
        }
    }

    private suspend fun alertCameras(due: List<String>) {
        // Câmera desligada de propósito também fica sem quadros: confere na configuração atual.
        val cameras = container.cameras.refresh().getOrNull() ?: return
        val enabled = cameras.filter { it.enabled }.map { it.name }.toSet()
        if (!canAlert() || !settings.offlineCameras) return
        val (down, disabled) = due.partition { it in enabled }
        disabled.forEach { offline.postpone(it, SystemClock.elapsedRealtime() + DISABLED_RECHECK_MS) }
        down.forEachIndexed { i, camera ->
            Notifier.showOffline(this, camera, silent = i > 0)
            offline.markAlerted(camera)
        }
        if (down.isNotEmpty()) saveOffline()
    }

    private fun onServerConnected() {
        connectedNetwork = connectivity.activeNetwork
        connectedWithInternet = hasInternet(connectedNetwork)
        if (offline.onServerConnected()) {
            Notifier.showOffline(this, null, online = true)
            scope.launch { saveOffline() }
        }
    }

    private fun onServerFailure(serverDown: Boolean) {
        val s = settings
        val due = offline.onServerFailure(
            SystemClock.elapsedRealtime(),
            s.offlineDelayMinutes * 60_000L,
            reliable = serverDown && s.offlineServer && !networkSuspended() && onConnectedNetwork(),
        )
        if (!due || !canAlert()) return
        Notifier.showOffline(this, null)
        offline.markAlerted(OfflineTracker.SERVER)
        scope.launch { saveOffline() }
    }

    /**
     * O celular continua na mesma rede em que o Frigate respondia. Em outra rede (saiu de casa, por
     * exemplo) o endereço pode simplesmente não ser alcançável; sem internet, o problema é a rede.
     */
    private fun onConnectedNetwork(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        return network == connectedNetwork && (hasInternet(network) || !connectedWithInternet)
    }

    private fun hasInternet(network: Network?): Boolean =
        connectivity.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    /** Celular dormindo (Doze) sem a liberação de bateria: o Android corta a rede do app. */
    private fun networkSuspended(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        return power.isDeviceIdleMode && !power.isIgnoringBatteryOptimizations(packageName)
    }

    private fun canAlert(): Boolean =
        !settings.isPaused(System.currentTimeMillis()) && Notifier.canPost(this)

    private suspend fun saveOffline() = container.notificationSettings.saveOfflineNotified(offline.alerted)

    /** Avisos desligados nos ajustes: esquece as quedas e tira os que ninguém mais vai atualizar. */
    private suspend fun clearDisabledAlerts() {
        val s = container.notificationSettings.current()
        if (!s.highUsageAlerts) {
            listOf(cpuUsage, memUsage).forEach { it.clear() }
            listOf(false, true).forEach { Notifier.cancelHighUsage(this, memory = it) }
        }
        val before = offline.alerted
        if (!s.offlineCameras) offline.clearCameras().forEach { Notifier.cancelOffline(this, it) }
        if (!s.offlineServer && offline.onServerConnected()) Notifier.cancelOffline(this, null)
        if (offline.alerted != before) saveOffline()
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
        /** De quanto em quanto tempo rever uma câmera desligada no Frigate. */
        const val DISABLED_RECHECK_MS = 15 * 60_000L
        /** Rajada inicial de onAvailable ao registrar o callback não é troca de rede. */
        const val REGISTRATION_SETTLE_MS = 2_000L
        /** Evita várias reconexões quando Wi-Fi e 4G sobem juntos. */
        const val RECONNECT_KICK_THROTTLE_MS = 3_000L
        /** Teto do wake lock ao baixar imagem e postar aviso (em geral termina em <1 s). */
        const val NOTIFY_WAKELOCK_MS = 20_000L
        /** Teto do wake lock para o handshake WebSocket/TLS; libera antes se conectar ou falhar. */
        const val RECONNECT_WAKELOCK_MS = 20_000L
        val BACKOFF_SECONDS = longArrayOf(2, 5, 10, 30, 60)
    }
}
