package io.github.frigatecompanion.data

import kotlinx.serialization.json.JsonObject
import io.github.frigatecompanion.R
import androidx.annotation.StringRes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class Camera(
    val name: String,
    val enabled: Boolean,
    /** Rótulo -> nome do stream no go2rtc (ex.: "Principal" -> "garagem"). */
    val streams: Map<String, String>,
    /** Stream do go2rtc usado na detecção (geralmente o sub), se a entrada vier do restream. */
    val detectStream: String? = null,
    val width: Int,
    val height: Int,
    val trackedObjects: List<String>,
    val order: Int,
    /** Tem ONVIF configurado no Frigate (pré-requisito para PTZ). */
    val onvifConfigured: Boolean = false,
    /** Zonas configuradas na câmera (`cameras.*.zones`). */
    val zones: List<String> = emptyList(),
    /** Gravação ligada no Frigate (`cameras.*.record.enabled`). */
    val recordEnabled: Boolean = false,
    /** O Frigate guarda também os trechos sem movimento de um evento manual. */
    val keepsStillRecording: Boolean = false,
) {
    val displayName: String get() = prettyCameraName(name)
    val aspectRatio: Float get() = (width.toFloat() / height.coerceAtLeast(1)).coerceIn(0.5f, 3f)

    /**
     * Stream leve (sub) para a grade, ou null se a câmera não tiver um: abrir o principal
     * de várias câmeras ao mesmo tempo sobrecarrega o decodificador do aparelho.
     */
    fun gridStream(go2rtcStreams: Set<String> = emptySet()): String? =
        chooseSubStream(name, streams, detectStream, go2rtcStreams)
}

private val SUB_HINTS = listOf("sub", "low", "baixa", "lq")

private fun String.looksSub() = lowercase().let { s -> SUB_HINTS.any { s.contains(it) } }

/**
 * Escolhe o stream secundário, nesta ordem:
 * 1. em `live.streams`, rótulo ou nome contendo "sub", "low", "baixa" ou "lq";
 * 2. o stream da entrada de detecção, se for diferente do principal;
 * 3. no go2rtc, um stream com o nome da câmera e "sub" (ex.: `garagem_sub`);
 * 4. com mais de um stream em `live.streams`, o último (o principal costuma vir primeiro).
 */
fun chooseSubStream(
    camera: String,
    streams: Map<String, String>,
    detectStream: String?,
    go2rtcStreams: Set<String>,
): String? {
    streams.entries.firstOrNull { it.key.looksSub() }?.let { return it.value }
    streams.values.firstOrNull { it.looksSub() }?.let { return it }
    val main = streams.values.firstOrNull() ?: camera
    if (detectStream != null && detectStream != main) return detectStream
    val lower = camera.lowercase()
    go2rtcStreams.firstOrNull { it.lowercase().startsWith(lower) && it.looksSub() }?.let { return it }
    if (streams.size > 1) return streams.values.last()
    return null
}

/** "rtsp://127.0.0.1:8554/garagem_sub?video=copy" -> "garagem_sub" (só para o restream local). */
fun restreamName(path: String): String? {
    val m = Regex("""^rtsps?://(?:[^@/]*@)?(127\.0\.0\.1|localhost|\[::1]):8554/([^?/]+)""").find(path) ?: return null
    return m.groupValues[2].takeIf { it.isNotBlank() }
}

/**
 * Streams cadastrados no go2rtc embutido no Frigate. Sem `go2rtc.streams` na configuração
 * a lista vem vazia e não há vídeo ao vivo (nem RTSP nem MSE): o app mostra `latest.jpg`.
 * [names] null = não deu para consultar; aí o app tenta o vídeo mesmo assim.
 */
data class Go2rtcStreams(val names: Set<String>?, val talk: Set<String> = emptySet()) {
    fun has(stream: String): Boolean = names == null || stream in names

    /** Se o stream tem canal de volta de áudio (alto-falante da câmera) para o áudio bidirecional. */
    fun supportsTalk(stream: String): Boolean = stream in talk
}

/**
 * Lê a resposta do `/api/go2rtc/streams`. Cada fonte conectada (`producers`) lista as mídias
 * do ponto de vista do go2rtc: "audio, recvonly, ..." é o áudio que vem da câmera e
 * "audio, sendonly, ..." é o backchannel, o áudio que o go2rtc consegue mandar para ela.
 * É o mesmo critério da interface web do Frigate para mostrar o botão de falar.
 */
internal fun parseGo2rtcStreams(root: JsonElement): Go2rtcStreams {
    val obj = root as? JsonObject ?: return Go2rtcStreams(emptySet())
    val talk = obj.filter { (_, stream) ->
        val producers = (stream as? JsonObject)?.get("producers") as? JsonArray ?: return@filter false
        producers.any { producer ->
            val medias = (producer as? JsonObject)?.get("medias") as? JsonArray ?: return@any false
            medias.any { (it as? JsonPrimitive)?.contentOrNull?.contains("audio, sendonly") == true }
        }
    }.keys
    return Go2rtcStreams(obj.keys, talk)
}

/** Quantas câmeras a grade mostra por página. */
@Serializable
enum class GridLayout(val perPage: Int?, @StringRes val label: Int) {
    ALL(null, R.string.grid_all),
    TWO(2, R.string.grid_two),
    FOUR(4, R.string.grid_four),
    NINE(9, R.string.grid_nine),
}

/**
 * Colunas que deixam cada célula (proporção [aspect] largura/altura) o maior possível
 * dentro de [width] x [height]. Serve para retrato e paisagem.
 */
fun bestGridColumns(count: Int, width: Float, height: Float, aspect: Float = 16f / 9f): Int {
    if (count <= 1) return 1
    var best = 1
    var bestWidth = 0f
    for (cols in 1..count) {
        val rows = (count + cols - 1) / cols
        val cell = minOf(width / cols, height / rows * aspect)
        if (cell > bestWidth + 0.5f) {
            bestWidth = cell
            best = cols
        }
    }
    return best
}

fun prettyCameraName(name: String): String =
    name.replace('_', ' ').replaceFirstChar { it.uppercase() }

@Serializable
data class FrigateEvent(
    val id: String,
    val camera: String,
    val label: String,
    @SerialName("start_time") val startTime: Double,
    @SerialName("end_time") val endTime: Double? = null,
    @SerialName("has_clip") val hasClip: Boolean = false,
    @SerialName("has_snapshot") val hasSnapshot: Boolean = false,
    val zones: List<String> = emptyList(),
    val data: EventData? = null,
    /** Guardado: o Frigate não apaga o evento nem a imagem quando o prazo vence. */
    @SerialName("retain_indefinitely") val retained: Boolean = false,
    /** true = já enviado ao Frigate+ como falso positivo. */
    @SerialName("false_positive") val falsePositive: Boolean? = null,
    @SerialName("top_score") val legacyTopScore: Double? = null,
    /** Pode vir como texto, como `[nome, score]` ou nulo, conforme a versão do Frigate. */
    @SerialName("sub_label") val subLabelRaw: JsonElement? = null,
) {
    val score: Double? get() = data?.topScore ?: legacyTopScore

    /** Identificação extra: nome reconhecido (rosto, carro conhecido…). */
    val subLabel: String?
        get() = when (val raw = subLabelRaw) {
            is JsonPrimitive -> raw.contentOrNull
            is JsonArray -> (raw.firstOrNull() as? JsonPrimitive)?.contentOrNull
            else -> null
        }?.takeIf { it.isNotBlank() }

    val licensePlate: String? get() = data?.recognizedLicensePlate?.takeIf { it.isNotBlank() }

    val canSendFalsePositive: Boolean get() = hasSnapshot && endTime != null && falsePositive != true

    /** Descrição escrita pela IA generativa do Frigate (`genai`), se houver. */
    val description: String? get() = data?.description?.takeIf { it.isNotBlank() }
}

@Serializable
data class EventData(
    @SerialName("top_score") val topScore: Double? = null,
    @SerialName("recognized_license_plate") val recognizedLicensePlate: String? = null,
    val description: String? = null,
)

/** Recursos do servidor que mudam o que a interface oferece. */
data class ServerFeatures(
    val semanticSearch: Boolean = false,
    val genAi: Boolean = false,
    val licensePlates: Boolean = false,
    /** Frigate+ configurado. */
    val plus: Boolean = false,
    /** Velocidades em mph (`ui.unit_system: imperial`) em vez de km/h. */
    val imperialUnits: Boolean = false,
)

/** Resposta de `GET /api/{camera}/ptz/info`. */
@Serializable
data class PtzInfo(
    val name: String = "",
    /** Ex.: "pt", "zoom", "pt-r", "zoom-r", "zoom-a", "focus". */
    val features: List<String> = emptyList(),
    val presets: List<String> = emptyList(),
) {
    val canPanTilt: Boolean get() = features.any { it == "pt" || it.startsWith("pt-") }
    val canZoom: Boolean get() = features.any { it == "zoom" || it.startsWith("zoom-") }
    val hasControls: Boolean get() = canPanTilt || canZoom || presets.isNotEmpty()
}

class FrigateException(val code: Int, message: String) : Exception(message)

/** Trecho contínuo de gravação, em segundos Unix. */
data class RecordingRange(val start: Double, val end: Double)

/** Segmento de gravação devolvido por `/api/{camera}/recordings` (só os campos usados). */
@Serializable
internal data class RecordingSegment(
    @SerialName("start_time") val startTime: Double,
    @SerialName("end_time") val endTime: Double,
)

/**
 * Junta os segmentos (de ~10 s cada) em trechos contínuos. Intervalos de até [tolerance]
 * segundos entre um segmento e o próximo não contam como falha.
 */
fun mergeRecordings(segments: List<Pair<Double, Double>>, tolerance: Double = 2.0): List<RecordingRange> {
    val merged = mutableListOf<RecordingRange>()
    for ((start, end) in segments.sortedBy { it.first }) {
        if (end <= start) continue
        val last = merged.lastOrNull()
        if (last != null && start <= last.end + tolerance) {
            merged[merged.lastIndex] = last.copy(end = maxOf(last.end, end))
        } else {
            merged += RecordingRange(start, end)
        }
    }
    return merged
}

/**
 * Um evento manual é um alerta: o vídeo parado só fica se a retenção dos alertas for `all` ou se a
 * gravação contínua estiver ligada (`continuous` na 0.17+, `retain` com `mode: all` antes).
 */
internal fun keepsStillRecording(record: JsonObject?): Boolean {
    fun JsonObject?.obj(key: String) = this?.get(key) as? JsonObject
    fun JsonObject?.text(key: String) = (this?.get(key) as? JsonPrimitive)?.contentOrNull
    fun JsonObject?.days() = text("days")?.toDoubleOrNull() ?: 0.0
    val general = record.obj("retain")
    return record.obj("alerts").obj("retain").text("mode") == "all" ||
        record.obj("continuous").days() > 0 ||
        (general.text("mode") == "all" && general.days() > 0)
}
