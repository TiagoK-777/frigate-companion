package io.github.frigatecompanion.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Agenda semanal das notificações, hora a hora: [hours] tem 7 máscaras de 24 bits
 * (índice 0 = segunda, como `DayOfWeek.value - 1`); o bit `h` ligado = avisa das h:00 às h:59.
 */
@Serializable
data class NotificationSchedule(val hours: List<Int> = List(7) { ALL_DAY }) {
    init {
        require(hours.size == 7)
    }

    fun isActive(day: DayOfWeek, hour: Int): Boolean = hours[day.value - 1] and (1 shl hour) != 0

    fun with(day: DayOfWeek, hour: Int, active: Boolean): NotificationSchedule {
        val i = day.value - 1
        val bit = 1 shl hour
        val mask = if (active) hours[i] or bit else hours[i] and bit.inv()
        return if (mask == hours[i]) this else NotificationSchedule(hours.toMutableList().also { it[i] = mask })
    }

    val isAlways: Boolean get() = hours.all { it == ALL_DAY }
    val isNever: Boolean get() = hours.all { it == 0 }
    val activeHours: Int get() = hours.sumOf { Integer.bitCount(it) }

    /** Texto para guardar no DataStore: "16777215,16777215,...". */
    fun encode(): String = hours.joinToString(",")

    companion object {
        const val ALL_DAY = (1 shl 24) - 1

        val ALWAYS = NotificationSchedule()
        val NEVER = NotificationSchedule(List(7) { 0 })

        /** Mesmo intervalo de horas em todos os dias; [from] > [to] atravessa a meia-noite. */
        fun everyDay(from: Int, to: Int): NotificationSchedule {
            var mask = 0
            var h = from
            while (h != to) {
                mask = mask or (1 shl h)
                h = (h + 1) % 24
            }
            return NotificationSchedule(List(7) { mask })
        }

        /** Segunda a sexta das [from] às [to]; fim de semana inteiro de fora. */
        fun weekdays(from: Int, to: Int): NotificationSchedule {
            val day = everyDay(from, to).hours[0]
            return NotificationSchedule(List(7) { if (it < 5) day else 0 })
        }

        fun decode(text: String?): NotificationSchedule {
            val parts = text?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
            if (parts == null || parts.size != 7) return ALWAYS
            return NotificationSchedule(parts.map { it and ALL_DAY })
        }
    }
}

/** Ajustes das notificações. Conjuntos vazios = sem filtro. */
@Serializable
data class NotificationSettings(
    val enabled: Boolean = false,
    val alerts: Boolean = true,
    val detections: Boolean = false,
    val cameras: Set<String> = emptySet(),
    val labels: Set<String> = emptySet(),
    /**
     * Zonas exigidas, como "camera/zona" (ver [zoneKey]). Vale por câmera: uma câmera com zona
     * marcada só avisa quando a revisão passa por uma das zonas marcadas dela; câmeras sem
     * nenhuma zona marcada (ou sem zonas no Frigate) avisam normalmente.
     */
    val zones: Set<String> = emptySet(),
    /** Agenda padrão, usada pelas câmeras sem agenda própria. */
    val schedule: NotificationSchedule = NotificationSchedule(),
    /** Agenda própria de cada câmera; substitui a padrão. */
    val cameraSchedules: Map<String, NotificationSchedule> = emptyMap(),
    /** Tempo mínimo entre duas notificações da mesma câmera. */
    val cooldownMinutes: Int = 0,
    val showImage: Boolean = true,
    /** Pausadas até este instante (milissegundos Unix); 0 = não pausadas. Não entra no backup. */
    @Transient val pausedUntil: Long = 0,
    /** Tempo da pausa: o "Pausar" dos ajustes, o botão das notificações e o bloco das Configurações rápidas. */
    val quickPauseMinutes: Int = DEFAULT_QUICK_PAUSE,
    /** Redes Wi-Fi (SSID) de casa. Vazio = modo em casa / fora desligado. */
    val homeSsids: Set<String> = emptySet(),
    /** O que muda quando o celular não está no Wi-Fi de casa. */
    val awayMode: AwayMode = AwayMode.ALWAYS,
    /** Horário usado fora de casa com [AwayMode.SCHEDULE] (vale para todas as câmeras). */
    val awaySchedule: NotificationSchedule = NotificationSchedule(),
    /** Minutos longe do Wi-Fi de casa até contar como fora (0 = na hora). */
    val awayDelayMinutes: Int = 3,
    /**
     * Avisar câmera fora do ar. Não segue o horário (queda de madrugada é a que mais
     * importa), mas respeita a pausa e o filtro de câmeras.
     */
    val offlineCameras: Boolean = true,
    /** Avisar quando o Frigate para de responder (mesmas regras). */
    val offlineServer: Boolean = true,
    /** Minutos seguidos fora do ar até avisar. */
    val offlineDelayMinutes: Int = 2,
    /** Avisar CPU ou memória do servidor acima do limite por alguns minutos ([UsageTracker]). */
    val highUsageAlerts: Boolean = false,
    /** Limites em % de uso. */
    val cpuLimit: Int = 90,
    val memLimit: Int = 90,
) {
    val homeAwayEnabled: Boolean get() = homeSsids.isNotEmpty()

    /**
     * Ajustes que valem agora. Em casa (ou com o modo desligado) ficam como estão; fora de casa o
     * horário é trocado conforme [awayMode]. Filtros, intervalo e pausa valem nos dois casos.
     */
    fun forPresence(presence: Presence): NotificationSettings {
        if (!homeAwayEnabled || presence == Presence.HOME) return this
        return when (awayMode) {
            AwayMode.SAME -> this
            AwayMode.ALWAYS -> copy(schedule = NotificationSchedule.ALWAYS, cameraSchedules = emptyMap())
            AwayMode.SCHEDULE -> copy(schedule = awaySchedule, cameraSchedules = emptyMap())
        }
    }

    fun isPaused(nowMillis: Long): Boolean = pausedUntil > nowMillis

    fun scheduleFor(camera: String): NotificationSchedule = cameraSchedules[camera] ?: schedule

    /** Zonas marcadas de uma câmera (só os nomes). */
    fun zonesFor(camera: String): Set<String> {
        val prefix = "$camera/"
        return zones.filterTo(mutableSetOf()) { it.startsWith(prefix) }.mapTo(mutableSetOf()) { it.removePrefix(prefix) }
    }

    /** Se a revisão passa pelos filtros (sem contar repetição e intervalo entre avisos). */
    fun accepts(review: ReviewMessage, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!enabled || isPaused(nowMillis)) return false
        val severityOk = when (review.severity) {
            ReviewMessage.ALERT -> alerts
            ReviewMessage.DETECTION -> detections
            else -> false
        }
        if (!severityOk) return false
        if (cameras.isNotEmpty() && review.camera !in cameras) return false
        if (labels.isNotEmpty() && review.labels.none { it in labels }) return false
        val requiredZones = zonesFor(review.camera)
        if (requiredZones.isNotEmpty() && review.zones.none { it in requiredZones }) return false
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        return scheduleFor(review.camera).isActive(now.dayOfWeek, now.hour)
    }

    companion object {
        fun zoneKey(camera: String, zone: String) = "$camera/$zone"
    }
}

/**
 * Item de revisão publicado pelo Frigate no tópico `reviews` (WebSocket `/ws` ou MQTT).
 * O Frigate manda `{"type": "new|update|end", "before": {...}, "after": {...}}`; aqui fica o `after`.
 */
data class ReviewMessage(
    val type: String,
    val id: String,
    val camera: String,
    val severity: String,
    val startTime: Double,
    val objects: List<String>,
    val subLabels: List<String>,
    val zones: List<String>,
    /** IDs dos objetos rastreados (eventos) que fazem parte da revisão. */
    val detections: List<String>,
    val thumbPath: String?,
) {
    /** Objetos sem o sufixo "-verified" que o Frigate põe quando reconhece (ex.: "person-verified"). */
    val labels: List<String> get() = objects.map { it.removeSuffix("-verified") }.distinct()

    companion object {
        const val ALERT = "alert"
        const val DETECTION = "detection"

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /**
         * Lê uma mensagem do WebSocket do Frigate (`{"topic": ..., "payload": ...}`).
         * Devolve null se não for do tópico `reviews` ou se vier num formato desconhecido.
         */
        fun fromWebSocket(text: String): ReviewMessage? {
            val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            if (root.string("topic") != "reviews") return null
            return when (val payload = root["payload"]) {
                is JsonObject -> parse(payload)
                is JsonPrimitive -> payload.contentOrNull?.let(::parse)
                else -> null
            }
        }

        fun parse(payload: String): ReviewMessage? =
            (runCatching { json.parseToJsonElement(payload) }.getOrNull() as? JsonObject)?.let(::parse)

        private fun parse(root: JsonObject): ReviewMessage? {
            val after = root["after"] as? JsonObject ?: return null
            val data = after["data"] as? JsonObject
            return ReviewMessage(
                type = root.string("type") ?: "new",
                id = after.string("id") ?: return null,
                camera = after.string("camera") ?: return null,
                severity = after.string("severity") ?: ALERT,
                startTime = (after["start_time"] as? JsonPrimitive)?.doubleOrNull ?: 0.0,
                objects = data.strings("objects"),
                subLabels = data.strings("sub_labels"),
                zones = data.strings("zones"),
                detections = data.strings("detections"),
                thumbPath = after.string("thumb_path"),
            )
        }

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

        /** Lista de textos; aceita também `[nome, score]` (formato de sub_labels em algumas versões). */
        private fun JsonObject?.strings(key: String): List<String> =
            (this?.get(key) as? JsonArray)?.mapNotNull { it.firstText() }?.distinct() ?: emptyList()

        private fun JsonElement.firstText(): String? = when (this) {
            is JsonPrimitive -> contentOrNull?.takeIf { it.isNotBlank() }
            is JsonArray -> firstOrNull()?.firstText()
            else -> null
        }
    }
}

/**
 * Decide quais revisões viram notificação. Uma revisão do Frigate pode durar minutos e juntar
 * várias passagens (objetos rastreados) seguidas; por isso a revisão avisa de novo sempre que
 * ganha um objeto que ainda não foi avisado. Cada câmera respeita o intervalo mínimo entre avisos.
 * Só `new` e `update` contam: a revisão pode passar a ser alerta ou ganhar um objeto ou uma zona
 * no meio do caminho. O `end` chega tarde demais para ser útil.
 */
class NotificationGate(private val maxRemembered: Int = 300) {
    /** Revisão -> objetos já avisados (ou silenciados pelo intervalo). */
    private val notified = LinkedHashMap<String, Set<String>>()
    private val lastByCamera = HashMap<String, Long>()

    /**
     * Objetos novos que justificam um aviso agora, ou null se não for para avisar.
     * [eligible] = objetos da revisão que contam (ex.: só os que entraram na zona exigida).
     * Lista vazia = avisar a revisão em si (primeiro aviso de uma revisão sem objetos conhecidos).
     */
    @Synchronized
    fun newDetections(
        review: ReviewMessage,
        settings: NotificationSettings,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        eligible: List<String> = review.detections,
    ): List<String>? {
        if (review.type != "new" && review.type != "update") return null
        if (!settings.accepts(review, nowMillis, zone)) return null
        val seen = notified[review.id]
        val fresh = eligible.filter { seen == null || it !in seen }
        if (seen != null && fresh.isEmpty()) return null

        // Objetos decididos: não avisam depois, nem se o intervalo acabar.
        remember(review.id, seen.orEmpty() + eligible)
        val last = lastByCamera[review.camera]
        val cooldown = settings.cooldownMinutes * 60_000L
        if (cooldown > 0 && last != null && nowMillis - last < cooldown) return null
        lastByCamera[review.camera] = nowMillis
        return fresh
    }

    fun shouldNotify(
        review: ReviewMessage,
        settings: NotificationSettings,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean = newDetections(review, settings, nowMillis, zone) != null

    private fun remember(id: String, detections: Set<String>) {
        notified.remove(id)
        notified[id] = detections
        if (notified.size > maxRemembered) notified.remove(notified.keys.first())
    }
}

/**
 * Atualização de um objeto rastreado, do tópico `events` (`{"type", "before", "after"}`).
 * Serve para saber em que zonas o objeto entrou: o Frigate nem sempre manda um `update`
 * da revisão quando isso acontece (se ela já começou como alerta, a zona só aparece no `end`).
 */
data class ObjectUpdate(
    val id: String,
    val camera: String,
    val label: String?,
    val enteredZones: List<String>,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun fromWebSocket(text: String): ObjectUpdate? {
            val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            if ((root["topic"] as? JsonPrimitive)?.contentOrNull != "events") return null
            val payload = when (val p = root["payload"]) {
                is JsonObject -> p
                is JsonPrimitive -> p.contentOrNull
                    ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() as? JsonObject }
                else -> null
            } ?: return null
            val after = payload["after"] as? JsonObject ?: return null
            fun text(key: String) = (after[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            return ObjectUpdate(
                id = text("id") ?: return null,
                camera = text("camera") ?: return null,
                label = text("label"),
                enteredZones = (after["entered_zones"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    ?: emptyList(),
            )
        }
    }
}

/**
 * Acompanha as revisões em andamento e junta a elas as zonas que os objetos delas visitaram
 * (tópico `events`). Cada mensagem pode liberar uma notificação que antes não passava no
 * filtro de zonas. A decisão final continua no [NotificationGate].
 */
class ReviewTracker(private val gate: NotificationGate = NotificationGate()) {
    private val active = LinkedHashMap<String, ReviewMessage>()
    private val zonesByObject = LinkedHashMap<String, MutableSet<String>>()

    /** Revisão nova, atualizada ou terminada. Devolve a revisão (com as zonas somadas) se for para avisar. */
    @Synchronized
    fun onReview(
        review: ReviewMessage,
        settings: NotificationSettings,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ReviewMessage? {
        if (review.type == "end") {
            active.remove(review.id)
            review.detections.forEach { zonesByObject.remove(it) }
            return null
        }
        active.remove(review.id)
        active[review.id] = review
        while (active.size > MAX_ACTIVE) active.remove(active.keys.first())
        return evaluate(review, settings, nowMillis, zone)
    }

    /** Objeto rastreado mudou. Devolve as revisões dele que passaram a valer um aviso. */
    @Synchronized
    fun onObject(
        update: ObjectUpdate,
        settings: NotificationSettings,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ReviewMessage> {
        if (update.enteredZones.isEmpty()) return emptyList()
        val known = zonesByObject.getOrPut(update.id) { mutableSetOf() }
        if (!known.addAll(update.enteredZones)) return emptyList() // nenhuma zona nova
        while (zonesByObject.size > MAX_OBJECTS) zonesByObject.remove(zonesByObject.keys.first())
        return active.values
            .filter { it.camera == update.camera && update.id in it.detections }
            .mapNotNull { evaluate(it.copy(type = "update"), settings, nowMillis, zone) }
    }

    private fun evaluate(
        review: ReviewMessage,
        settings: NotificationSettings,
        nowMillis: Long,
        zone: ZoneId,
    ): ReviewMessage? {
        val extra = review.detections.flatMap { zonesByObject[it].orEmpty() }
        val merged = if (extra.all { it in review.zones }) review else review.copy(zones = (review.zones + extra).distinct())

        // Com zona exigida, só contam os objetos que entraram nela. Se nenhum objeto da revisão
        // tem zonas conhecidas (o tópico events não chegou), vale a zona da própria revisão.
        val required = settings.zonesFor(review.camera)
        val eligible = if (required.isEmpty()) {
            merged.detections
        } else {
            merged.detections.filter { d -> zonesByObject[d].orEmpty().any { it in required } }
                .ifEmpty { if (merged.detections.none { it in zonesByObject }) merged.detections else emptyList() }
        }
        val fresh = gate.newDetections(merged, settings, nowMillis, zone, eligible) ?: return null
        // O objeto mais recente vai primeiro: é a imagem dele que a notificação mostra e abre.
        val primary = fresh.lastOrNull() ?: return merged
        return merged.copy(detections = listOf(primary) + merged.detections.filter { it != primary })
    }

    private companion object {
        const val MAX_ACTIVE = 100
        const val MAX_OBJECTS = 500
    }
}

/** Tempo da pausa padrão (minutos). */
const val DEFAULT_QUICK_PAUSE = 60

/** Opções do tempo da pausa, em minutos. */
val QUICK_PAUSE_OPTIONS = listOf(15, 30, 60, 120, 240, 480)

/** "30 min", "2 h", "1 h 30 min". */
fun formatDuration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}
