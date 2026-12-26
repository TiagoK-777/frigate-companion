package io.github.frigatecompanion.data

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * Cliente da API HTTP do Frigate (0.14+).
 *
 * - Porta 5000: API interna, sem autenticação (rede local).
 * - Porta 8971: API autenticada; o login devolve um JWT no cookie `frigate_token`.
 */
class FrigateApi(private val settings: () -> ConnectionSettings) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Volatile
    private var token: String? = null
    private val loginLock = Any()

    /** Certificado sendo testado na tela de conexão (ainda não salvo). */
    @Volatile
    private var candidatePin: String = ""

    private val trust = PinningTrustManager {
        (settings().pinnedCertificates + candidatePin).filterTo(mutableSetOf()) { it.isNotBlank() }
    }

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .sslSocketFactory(trust.sslContext().socketFactory, trust)
        .hostnameVerifier(trust.hostnameVerifier())
        .build()

    /**
     * Cliente sem o JWT do Frigate, para hosts de fora (GitHub). Mesmo pool de conexões;
     * o token nunca deve ir para outro servidor.
     */
    val publicClient: OkHttpClient get() = baseClient

    /** Cliente compartilhado (API, imagens do Coil e vídeos do ExoPlayer). */
    val client: OkHttpClient = baseClient.newBuilder()
        .addInterceptor { chain -> authIntercept(chain) }
        .build()

    // ---------- Autenticação ----------

    private fun Request.withToken(): Request {
        val t = token ?: return this
        return newBuilder()
            .header("Authorization", "Bearer $t")
            .header("Cookie", "$COOKIE_NAME=$t")
            .build()
    }

    private fun authIntercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val used = token
        val response = chain.proceed(request.withToken())
        val s = settings()
        if (response.code == 401 && s.hasCredentials) {
            response.close()
            // Várias requisições podem receber 401 juntas: só a primeira refaz o login, as outras
            // reaproveitam o token novo (logins repetidos fazem o Frigate responder 429).
            synchronized(loginLock) { if (token == used) loginBlocking(s) }
            return chain.proceed(request.withToken())
        }
        return response
    }

    private fun loginBlocking(s: ConnectionSettings): Boolean {
        if (!s.hasCredentials) {
            token = null
            return true
        }
        val body = buildJsonObject {
            put("user", s.username)
            put("password", s.password)
        }.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("${s.baseUrl}/api/login").post(body).build()
        baseClient.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw FrigateException(r.code, str(R.string.error_login_failed, r.code))
            val newToken = r.headers("Set-Cookie")
                .firstOrNull { it.startsWith("$COOKIE_NAME=") }
                ?.substringAfter("=")
                ?.substringBefore(";")
            token = newToken
            return newToken != null
        }
    }

    /**
     * Testa uma configuração (sem salvar). Retorna o número de câmeras encontradas.
     * [loginFirst] false = só faz login se o servidor pedir (endereço local na porta 5000,
     * que não tem autenticação e recusa o login).
     */
    suspend fun testConnection(s: ConnectionSettings, loginFirst: Boolean = true): Result<Int> = withContext(Dispatchers.IO) {
        candidatePin = s.pinnedCertificate
        // Conexões abertas com a confiança antiga não podem ser reaproveitadas.
        client.connectionPool.evictAll()
        try {
            val config = if (loginFirst) {
                synchronized(loginLock) { loginBlocking(s) }
                getString("${s.baseUrl}/api/config")
            } else {
                val plain = baseClient.newCall(Request.Builder().url("${s.baseUrl}/api/config").build()).execute()
                    .use { r -> if (r.isSuccessful) r.body?.string().orEmpty() else if (r.code == 401) null else throw FrigateException(r.code, "HTTP ${r.code}") }
                plain ?: run {
                    synchronized(loginLock) { loginBlocking(s) }
                    getString("${s.baseUrl}/api/config")
                }
            }
            Result.success(parseCameras(json.parseToJsonElement(config).jsonObject).size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SSLException) {
            Result.failure(untrustedCertificate(s) ?: e)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            candidatePin = ""
        }
    }

    /** Cliente com prazos curtos para saber se o endereço local responde. */
    private val probeClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Se um Frigate responde em [baseUrl] agora. Basta o `/api/version` responder (200, ou 401
     * na porta 8971 com autenticação); fora de casa a conexão falha ou demora e o prazo curto corta.
     */
    suspend fun isReachable(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            probeClient.newCall(Request.Builder().url("$baseUrl/api/version").build()).execute().use { r ->
                r.code == 401 || (r.isSuccessful && r.body?.string().orEmpty().trim().firstOrNull()?.isDigit() == true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /** Endereço trocou (local <-> principal): conexões abertas com o outro host não servem mais. */
    fun onAddressChanged() {
        client.connectionPool.evictAll()
    }

    /** Se o servidor usa um certificado que o sistema não reconhece, devolve os dados dele. */
    private fun untrustedCertificate(s: ConnectionSettings): UntrustedCertificateException? {
        val url = s.baseUrl.toHttpUrlOrNull() ?: return null
        if (!url.isHttps) return null
        val cert = runCatching { fetchServerCertificate(url.host, url.port) }.getOrNull() ?: return null
        val fingerprint = cert.sha256()
        if (fingerprint == s.pinnedCertificate) return null // já confiado: o erro é outro
        return UntrustedCertificateException(
            fingerprint = fingerprint,
            subject = cert.subjectX500Principal.name,
            selfSigned = cert.subjectX500Principal == cert.issuerX500Principal,
        )
    }

    // ---------- Endpoints ----------

    suspend fun getCameras(): List<Camera> = withContext(Dispatchers.IO) {
        val config = getString(url("/api/config"))
        parseCameras(json.parseToJsonElement(config).jsonObject)
    }

    /** Streams do go2rtc embutido (`GET /api/go2rtc/streams`); nomes nulos se a consulta falhar. */
    suspend fun getGo2rtcStreams(): Go2rtcStreams = withContext(Dispatchers.IO) {
        try {
            parseGo2rtcStreams(json.parseToJsonElement(getString(url("/api/go2rtc/streams"))))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Go2rtcStreams(null)
        }
    }

    suspend fun getEvents(
        camera: String? = null,
        label: String? = null,
        before: Double? = null,
        after: Double? = null,
        limit: Int = 40,
    ): List<FrigateEvent> = withContext(Dispatchers.IO) {
        val builder = url("/api/events").toHttpUrl().newBuilder()
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("include_thumbnails", "0")
        camera?.let { builder.addQueryParameter("cameras", it) }
        label?.let { builder.addQueryParameter("labels", it) }
        before?.let { builder.addQueryParameter("before", String.format(Locale.US, "%.3f", it)) }
        after?.let { builder.addQueryParameter("after", String.format(Locale.US, "%.3f", it)) }
        val body = getString(builder.build().toString())
        json.decodeFromString(ListSerializer(FrigateEvent.serializer()), body)
    }

    // ---------- Revisão (0.14+) ----------

    /**
     * Itens de revisão, do mais novo para o mais antigo. [onlyUnreviewed] = só os não revistos.
     * Sem `after` o Frigate devolve só as últimas 24 h (e 0 conta como "sem"), por isso o padrão é 1.
     */
    suspend fun getReviews(
        severity: Severity,
        onlyUnreviewed: Boolean,
        cameras: String? = null,
        labels: String? = null,
        after: Double = 1.0,
        before: Double? = null,
        limit: Int = 50,
    ): List<ReviewSegment> = withContext(Dispatchers.IO) {
        val builder = url("/api/review").toHttpUrl().newBuilder()
            .addQueryParameter("severity", severity.apiValue)
            .addQueryParameter("reviewed", if (onlyUnreviewed) "0" else "1")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("after", String.format(Locale.US, "%.3f", after))
        cameras?.let { builder.addQueryParameter("cameras", it) }
        labels?.let { builder.addQueryParameter("labels", it) }
        before?.let { builder.addQueryParameter("before", String.format(Locale.US, "%.3f", it)) }
        ReviewSegment.parseList(json.parseToJsonElement(getString(builder.build().toString())))
    }

    suspend fun getReviewSummary(): ReviewSummary? = withContext(Dispatchers.IO) {
        ReviewSummary.parse(json.parseToJsonElement(getString(url("/api/review/summary"))))
    }

    /** Marca como revistos (`POST /api/reviews/viewed`). */
    suspend fun markReviewed(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val body = buildJsonObject {
            put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
        }.toString().toRequestBody("application/json".toMediaType())
        send(Request.Builder().url(url("/api/reviews/viewed")).post(body).build())
    }

    /** Volta a marcar como não revisto (`DELETE /api/review/{id}/viewed`). */
    suspend fun markUnreviewed(id: String) = withContext(Dispatchers.IO) {
        send(Request.Builder().url(url("/api/review/${enc(id)}/viewed")).delete().build())
    }

    // ---------- Status do servidor ----------

    suspend fun getStats(): ServerStats? = withContext(Dispatchers.IO) {
        ServerStats.parse(json.parseToJsonElement(getString(url("/api/stats"))))
    }

    /** Só detectores e serviço: com `cpu_usages` o histórico passa de 1 MB. */
    suspend fun getInferenceHistory(): Map<String, List<Double>> = withContext(Dispatchers.IO) {
        ServerStats.parseInferenceHistory(
            json.parseToJsonElement(getString(url("/api/stats/history?keys=detectors,service"))),
        )
    }

    suspend fun getCameraStorage(): Map<String, CameraStorage> = withContext(Dispatchers.IO) {
        parseCameraStorage(json.parseToJsonElement(getString(url("/api/recordings/storage"))))
    }

    // ---------- Eventos ----------

    suspend fun getEvent(id: String): FrigateEvent = withContext(Dispatchers.IO) {
        json.decodeFromString(FrigateEvent.serializer(), getString(url("/api/events/$id")))
    }

    /** Guarda o evento (e a imagem) para sempre, ou volta ao prazo normal. Não estende a gravação. */
    suspend fun setEventRetained(id: String, retained: Boolean) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url("/api/events/${enc(id)}/retain"))
        send((if (retained) request.post(EMPTY_BODY) else request.delete()).build())
    }

    /** Apaga o evento e a imagem dele; a gravação contínua fica. */
    suspend fun deleteEvent(id: String) = withContext(Dispatchers.IO) {
        send(Request.Builder().url(url("/api/events/${enc(id)}")).delete().build())
    }

    /** Envia a imagem ao Frigate+ marcada como falso positivo (serviço externo, sem desfazer). */
    suspend fun sendFalsePositive(id: String) = withContext(Dispatchers.IO) {
        send(Request.Builder().url(url("/api/events/${enc(id)}/false_positive")).put(EMPTY_BODY).build())
    }

    /**
     * Abre um evento manual sem duração (grava até [endManualEvent]) e devolve o id.
     * `on_demand` é o rótulo que a interface web usa na gravação sob demanda.
     */
    suspend fun startManualEvent(camera: String): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("duration", JsonNull)
            put("include_recording", true)
        }.toString().toRequestBody("application/json".toMediaType())
        val response = send(Request.Builder().url(url("/api/events/${enc(camera)}/on_demand/create")).post(body).build())
        ((json.parseToJsonElement(response) as? JsonObject)?.get("event_id") as? JsonPrimitive)?.contentOrNull
            ?: throw SerializationException("event_id")
    }

    suspend fun endManualEvent(id: String) = withContext(Dispatchers.IO) {
        val body = "{}".toRequestBody("application/json".toMediaType())
        send(Request.Builder().url(url("/api/events/${enc(id)}/end")).put(body).build())
        Unit
    }

    /**
     * Busca de eventos.
     * - [query]: busca semântica por texto (compara com as imagens e, se houver GenAI, as descrições)
     * - [similarTo]: eventos parecidos com este (por imagem)
     * - nenhum dos dois: só os filtros (a busca semântica exige texto)
     */
    suspend fun searchEvents(
        query: String?,
        similarTo: String?,
        filters: SearchFilters,
        includeDescriptions: Boolean,
        limit: Int,
        offset: Int,
    ): List<FrigateEvent> = withContext(Dispatchers.IO) {
        val semantic = !query.isNullOrBlank() || similarTo != null
        val builder = url(if (semantic) "/api/events/search" else "/api/events").toHttpUrl().newBuilder()
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("offset", offset.toString())
            .addQueryParameter("include_thumbnails", "0")
        when {
            similarTo != null -> builder
                .addQueryParameter("event_id", similarTo)
                .addQueryParameter("search_type", "similarity")
            !query.isNullOrBlank() -> builder
                .addQueryParameter("query", query.trim())
                .addQueryParameter("search_type", if (includeDescriptions) "thumbnail,description" else "thumbnail")
        }
        filters.queryParameters(Instant.now(), ZoneId.systemDefault())
            .forEach { (name, value) -> builder.addQueryParameter(name, value) }

        json.decodeFromString(ListSerializer(FrigateEvent.serializer()), getString(builder.build().toString()))
            .distinctBy { it.id } // a busca por similaridade pode repetir eventos
    }

    suspend fun getRecognizedPlates(): List<String> = getStringList("/api/recognized_license_plates")
    suspend fun getSubLabels(): List<String> = getStringList("/api/sub_labels")

    /** Atributos dos modelos de classificação (0.17+); vazio se não houver nenhum. */
    suspend fun getClassificationAttributes(): List<String> = getStringList("/api/classification/attributes")

    private suspend fun getStringList(path: String): List<String> = withContext(Dispatchers.IO) {
        try {
            json.decodeFromString(ListSerializer(String.serializer()), getString(url(path))).sorted()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getServerFeatures(): ServerFeatures = withContext(Dispatchers.IO) {
        val root = json.parseToJsonElement(getString(url("/api/config"))).jsonObject
        fun enabled(key: String) = ((root[key] as? JsonObject)?.get("enabled") as? JsonPrimitive)?.booleanOrNull == true
        val genAi = (root["genai"] as? JsonObject)?.let { g ->
            (g["provider"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true ||
                (g["enabled"] as? JsonPrimitive)?.booleanOrNull == true
        } == true
        ServerFeatures(
            semanticSearch = enabled("semantic_search"),
            genAi = genAi,
            licensePlates = enabled("lpr"),
            plus = enabled("plus"),
            imperialUnits = ((root["ui"] as? JsonObject)?.get("unit_system") as? JsonPrimitive)?.contentOrNull == "imperial",
        )
    }

    /** Recursos PTZ da câmera, ou null se ela não suporta PTZ. */
    suspend fun getPtzInfo(camera: String): PtzInfo? = withContext(Dispatchers.IO) {
        try {
            json.decodeFromString(PtzInfo.serializer(), getString(url("/api/$camera/ptz/info")))
                .takeIf { it.hasControls }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** URL do WebSocket do Frigate (o mesmo que a interface web usa para comandos). */
    fun webSocketUrl(): String {
        val base = settings().baseUrl
        return base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/ws"
    }

    /**
     * Trechos com gravação entre dois instantes (segundos Unix), já juntados.
     * O Frigate devolve um item por segmento (~10 s): um dia inteiro tem alguns milhares.
     */
    suspend fun getRecordings(camera: String, after: Double, before: Double): List<RecordingRange> =
        withContext(Dispatchers.IO) {
            val url = url("/api/$camera/recordings").toHttpUrl().newBuilder()
                .addQueryParameter("after", after.toLong().toString())
                .addQueryParameter("before", before.toLong().toString())
                .build()
                .toString()
            val segments = json.decodeFromString(ListSerializer(RecordingSegment.serializer()), getString(url))
            mergeRecordings(segments.map { it.startTime to it.endTime })
        }

    /**
     * Prévias (MP4 de baixa resolução, uma por hora) entre dois instantes. O Frigate responde
     * 404 quando não há nenhuma; servidores antigos também não têm a rota: lista vazia.
     */
    suspend fun getPreviews(camera: String, after: Double, before: Double): List<PreviewClip> =
        withContext(Dispatchers.IO) {
            try {
                val text = getString(url("/api/preview/$camera/start/${after.toLong()}/end/${before.toLong() + 1}"))
                json.decodeFromString(ListSerializer(PreviewClip.serializer()), text).sortedBy { it.start }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }

    /** Quadros soltos da hora atual (ainda sem MP4), ordenados por tempo. */
    suspend fun getPreviewFrames(camera: String, after: Double, before: Double): List<PreviewFrame> =
        withContext(Dispatchers.IO) {
            try {
                val text = getString(url("/api/preview/$camera/start/${after.toLong()}/end/${before.toLong() + 1}/frames"))
                json.decodeFromString(ListSerializer(String.serializer()), text)
                    .mapNotNull(::parsePreviewFrame)
                    .sortedBy { it.time }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }

    /**
     * Dias que têm gravação, para marcar no calendário.
     * Aceita os dois formatos que o Frigate já usou em `/recordings/summary`:
     * uma lista `[{"day": "2026-11-28", ...}]` ou um objeto `{"2026-11-28": true}`.
     */
    suspend fun getRecordingDays(camera: String): Set<LocalDate> = withContext(Dispatchers.IO) {
        recordingDays(url("/api/$camera/recordings/summary"))
    }

    /** Dias com gravação em qualquer uma das câmeras (vazio = todas). */
    suspend fun getRecordingDays(cameras: Set<String>): Set<LocalDate> = withContext(Dispatchers.IO) {
        recordingDays(url("/api/recordings/summary"), cameras)
    }

    private fun recordingDays(path: String, cameras: Set<String> = emptySet()): Set<LocalDate> {
        val url = path.toHttpUrl().newBuilder()
            .addQueryParameter("timezone", ZoneId.systemDefault().id)
            .apply { if (cameras.isNotEmpty()) addQueryParameter("cameras", cameras.joinToString(",")) }
            .build()
            .toString()
        val days = mutableSetOf<LocalDate>()
        when (val root = json.parseToJsonElement(getString(url))) {
            is JsonArray -> root.forEach { item ->
                ((item as? JsonObject)?.get("day") as? JsonPrimitive)?.contentOrNull
                    ?.let(::parseDay)?.let(days::add)
            }
            is JsonObject -> root.forEach { (key, value) ->
                if ((value as? JsonPrimitive)?.booleanOrNull != false) parseDay(key)?.let(days::add)
            }
            else -> Unit
        }
        return days
    }

    private fun parseDay(text: String): LocalDate? =
        runCatching { LocalDate.parse(text.take(10)) }.getOrNull()

    suspend fun fetchBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            // no-cache: pede ao proxy que confira com o Frigate em vez de usar uma cópia guardada.
            val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
            client.newCall(request).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes() else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Baixa e decodifica uma imagem (RGB_565 usa metade da memória). */
    suspend fun fetchBitmap(url: String): ImageBitmap? {
        val bytes = fetchBytes(url) ?: return null
        return withContext(Dispatchers.Default) {
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }
    }

    // ---------- URLs ----------

    private fun url(path: String) = settings().baseUrl + path

    /**
     * Imagem mais recente da câmera. O parâmetro `cache` muda a cada pedido: sem ele, proxies
     * reversos e CDNs (ex.: Cloudflare) guardam o `.jpg` e devolvem sempre a mesma imagem antiga.
     */
    fun latestImageUrl(camera: String, height: Int? = null): String =
        url("/api/$camera/latest.jpg").toHttpUrl().newBuilder()
            .apply { height?.let { addQueryParameter("h", it.toString()) } }
            .addQueryParameter("cache", System.currentTimeMillis().toString())
            .build()
            .toString()

    fun eventThumbnailUrl(id: String) = url("/api/events/$id/thumbnail.jpg")
    fun eventSnapshotUrl(id: String) = url("/api/events/$id/snapshot.jpg?bbox=1")
    /** Miniatura da revisão: `thumb_path` vem como caminho local do Frigate (/media/frigate/clips/...). */
    fun reviewThumbnailUrl(thumbPath: String) = url("/" + thumbPath.substringAfter("/media/frigate/").trimStart('/'))

    /**
     * GIF curto (320x180) da revisão, gerado pelo Frigate a partir da prévia. O `end` não é da API:
     * só muda a URL quando a revisão cresce, para o cache não prender uma versão incompleta.
     */
    fun reviewPreviewUrl(item: ReviewSegment) =
        url("/api/review/${enc(item.id)}/preview?format=gif&end=${item.endTime}")
    fun eventClipUrl(id: String) = url("/api/events/$id/clip.mp4")

    /** Gravação contínua entre dois instantes (segundos Unix) num único MP4, para baixar. */
    fun recordingClipUrl(camera: String, start: Long, end: Long) =
        url("/api/$camera/start/$start/end/$end/clip.mp4")

    /** Gravação contínua em HLS (VOD) entre dois instantes, em segundos Unix. */
    fun vodUrl(camera: String, start: Long, end: Long) =
        url("/vod/$camera/start/$start/end/$end/index.m3u8")

    /** MP4 de uma prévia; `src` já vem como caminho do servidor (`/clips/previews/...`). */
    fun previewClipUrl(clip: PreviewClip) = url("/" + clip.src.trimStart('/'))

    /** Imagem de um quadro solto da prévia da hora atual. */
    fun previewFrameUrl(frame: PreviewFrame) = url("/api/preview/${frame.name}/thumbnail.webp")

    /** Quadro da gravação em um instante (segundos Unix). */
    fun recordingSnapshotUrl(camera: String, time: Double) =
        url("/api/$camera/recordings/${String.format(Locale.US, "%.3f", time)}/snapshot.png")

    /**
     * Stream ao vivo pelo WebSocket MSE do go2rtc, exposto pelo nginx do Frigate
     * (o mesmo caminho da interface web). Passa por https e por proxy reverso.
     */
    fun mseUrl(stream: String): String {
        val base = webSocketUrl().removeSuffix("/ws")
        return "$base/live/mse/api/ws?src=${enc(stream)}"
    }

    /**
     * Sinalização WebRTC do go2rtc pelo nginx do Frigate (o mesmo caminho da interface web).
     * Usada só para o áudio bidirecional: o vídeo continua pelo RTSP ou MSE.
     */
    fun webRtcUrl(stream: String): String {
        val base = webSocketUrl().removeSuffix("/ws")
        return "$base/live/webrtc/api/ws?src=${enc(stream)}"
    }

    /** true = ao vivo pelo servidor (WebSocket); false = RTSP direto. */
    val liveOverServer: Boolean get() = settings().liveOverServer

    /** Stream ao vivo pelo restream RTSP do go2rtc embutido no Frigate. */
    fun rtspUrl(stream: String): String? {
        val s = settings()
        val host = s.host ?: return null
        val auth = if (s.rtspUsername.isNotBlank()) {
            "${enc(s.rtspUsername)}:${enc(s.rtspPassword)}@"
        } else {
            ""
        }
        return "rtsp://$auth$host:${s.rtspPort}/$stream"
    }

    // ---------- Internos ----------

    private fun getString(url: String): String {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw FrigateException(r.code, "HTTP ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    private fun send(request: Request): String {
        return client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw FrigateException(r.code, errorMessage(r) ?: "HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    /** O Frigate explica a falha em `{"success": false, "message": "..."}`. */
    private fun errorMessage(response: Response): String? = runCatching {
        val root = json.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject
        (root?.get("message") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun parseCameras(root: JsonObject): List<Camera> {
        val cameras = root["cameras"] as? JsonObject ?: return emptyList()
        return cameras.mapNotNull { (name, element) ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val live = o["live"] as? JsonObject

            // 0.16+: live.streams = { "Principal": "garagem", "Sub": "garagem_sub" }
            // Versões antigas: live.stream_name = "garagem"
            val streams = linkedMapOf<String, String>()
            (live?.get("streams") as? JsonObject)?.forEach { (label, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let { streams[label] = it }
            }
            if (streams.isEmpty()) {
                val legacy = (live?.get("stream_name") as? JsonPrimitive)?.contentOrNull
                streams[str(R.string.stream_main)] = legacy ?: name
            }

            // Entrada do ffmpeg com papel "detect": costuma ser o sub. Se vier do restream
            // do próprio go2rtc (rtsp://127.0.0.1:8554/nome), dá para abrir pelo mesmo nome.
            val detectInput = ((o["ffmpeg"] as? JsonObject)?.get("inputs") as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { input ->
                    (input["roles"] as? JsonArray)?.any { (it as? JsonPrimitive)?.contentOrNull == "detect" } == true
                }
                ?.let { (it["path"] as? JsonPrimitive)?.contentOrNull }

            val detect = o["detect"] as? JsonObject
            val objects = o["objects"] as? JsonObject
            val ui = o["ui"] as? JsonObject
            Camera(
                name = name,
                enabled = (o["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
                streams = streams,
                detectStream = detectInput?.let { restreamName(it) },
                width = (detect?.get("width") as? JsonPrimitive)?.intOrNull ?: 16,
                height = (detect?.get("height") as? JsonPrimitive)?.intOrNull ?: 9,
                trackedObjects = (objects?.get("track") as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    ?: emptyList(),
                order = (ui?.get("order") as? JsonPrimitive)?.intOrNull ?: 0,
                onvifConfigured = ((o["onvif"] as? JsonObject)?.get("host") as? JsonPrimitive)
                    ?.contentOrNull?.isNotBlank() == true,
                zones = (o["zones"] as? JsonObject)?.keys?.toList() ?: emptyList(),
                recordEnabled = ((o["record"] as? JsonObject)?.get("enabled") as? JsonPrimitive)?.booleanOrNull == true,
                keepsStillRecording = keepsStillRecording(o["record"] as? JsonObject),
            )
        }.sortedWith(compareBy({ it.order }, { it.name }))
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val COOKIE_NAME = "frigate_token"
        val EMPTY_BODY = ByteArray(0).toRequestBody()
    }
}

/** O servidor apresentou um certificado que o sistema não reconhece. */
class UntrustedCertificateException(
    val fingerprint: String,
    val subject: String,
    val selfSigned: Boolean,
) : Exception("Untrusted certificate")

/** Mensagem de erro amigável para mostrar na interface. */
fun Throwable.friendlyMessage(): String = when (this) {
    is FrigateException -> when (code) {
        401, 403 -> str(R.string.error_access_denied)
        404 -> str(R.string.error_not_found)
        else -> message ?: str(R.string.error_server_http, code)
    }
    is UnknownHostException -> str(R.string.error_unknown_host)
    is ConnectException -> str(R.string.error_connect)
    is SocketTimeoutException -> str(R.string.error_timeout)
    is SerializationException -> str(R.string.error_unexpected_response)
    is UntrustedCertificateException -> str(R.string.error_untrusted_certificate)
    is SSLException -> str(R.string.error_ssl)
    is IllegalArgumentException -> str(R.string.error_invalid_address)
    else -> message ?: javaClass.simpleName
}
