package io.github.frigatecompanion.data

import io.github.frigatecompanion.R
import androidx.annotation.StringRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** Gravidade de um item de revisão do Frigate. */
enum class Severity(val apiValue: String, @StringRes val label: Int) {
    ALERT("alert", R.string.severity_alerts),
    DETECTION("detection", R.string.severity_detections),
}

/**
 * Item de revisão (`/api/review`, Frigate 0.14+): um trecho de atividade numa câmera que junta
 * um ou mais objetos rastreados. É o que o Frigate mostra na tela principal dele.
 */
data class ReviewSegment(
    val id: String,
    val camera: String,
    val startTime: Double,
    /** null enquanto a atividade ainda está acontecendo. */
    val endTime: Double?,
    val severity: Severity,
    val reviewed: Boolean,
    val thumbPath: String?,
    val objects: List<String>,
    val subLabels: List<String>,
    val zones: List<String>,
    val audio: List<String>,
    /** IDs dos objetos rastreados (eventos) que fazem parte da revisão. */
    val detections: List<String>,
) {
    /** Objetos sem o sufixo "-verified" que o Frigate põe quando reconhece (ex.: "person-verified"). */
    val labels: List<String> get() = (objects.map { it.removeSuffix("-verified") } + audio).distinct()

    /**
     * Evento a abrir. O Frigate mantém a revisão de um evento apagado: sem nenhum evento (null),
     * abre-se a gravação da câmera.
     */
    fun eventToOpen(deleted: Set<String>): String? = detections.firstOrNull { it !in deleted }

    companion object {
        fun parse(root: JsonObject): ReviewSegment? {
            val data = root["data"] as? JsonObject
            return ReviewSegment(
                id = root.text("id") ?: return null,
                camera = root.text("camera") ?: return null,
                startTime = root.number("start_time") ?: return null,
                endTime = root.number("end_time"),
                severity = if (root.text("severity") == Severity.DETECTION.apiValue) Severity.DETECTION else Severity.ALERT,
                reviewed = (root["has_been_reviewed"] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.intOrNull == 1) }
                    ?: false,
                thumbPath = root.text("thumb_path"),
                objects = data.texts("objects"),
                subLabels = data.texts("sub_labels"),
                zones = data.texts("zones"),
                audio = data.texts("audio"),
                detections = data.texts("detections"),
            )
        }

        fun parseList(root: JsonElement): List<ReviewSegment> =
            (root as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parse) } ?: emptyList()
    }
}

/** Quantos itens ainda não foram revistos nas últimas 24 h (`/api/review/summary`). */
data class ReviewSummary(val unreviewedAlerts: Int, val unreviewedDetections: Int) {
    fun unreviewed(severity: Severity) = when (severity) {
        Severity.ALERT -> unreviewedAlerts
        Severity.DETECTION -> unreviewedDetections
    }

    companion object {
        fun parse(root: JsonElement): ReviewSummary? {
            val day = (root as? JsonObject)?.get("last24Hours") as? JsonObject ?: return null
            fun count(key: String) = (day[key] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 0
            return ReviewSummary(
                unreviewedAlerts = (count("total_alert") - count("reviewed_alert")).coerceAtLeast(0),
                unreviewedDetections = (count("total_detection") - count("reviewed_detection")).coerceAtLeast(0),
            )
        }
    }
}

/**
 * Resumo das revisões compartilhado entre telas (contador na barra inferior e na aba Revisão)
 * e os alertas recentes mostrados no início.
 */
class ReviewStore(private val api: FrigateApi) {
    private val _summary = MutableStateFlow<ReviewSummary?>(null)
    val summary: StateFlow<ReviewSummary?> = _summary.asStateFlow()

    suspend fun refresh() {
        try {
            _summary.value = api.getReviewSummary()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Servidor antigo ou fora do ar: o contador simplesmente some.
        }
    }

    private val _recentAlerts = MutableStateFlow<List<ReviewSegment>>(emptyList())

    /** Alertas não revistos da última hora, do mais novo para o mais antigo. */
    val recentAlerts: StateFlow<List<ReviewSegment>> = _recentAlerts.asStateFlow()

    suspend fun refreshRecentAlerts() {
        try {
            _recentAlerts.value = api.getReviews(
                severity = Severity.ALERT,
                onlyUnreviewed = true,
                after = System.currentTimeMillis() / 1000.0 - RECENT_SECONDS,
                limit = RECENT_LIMIT,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Servidor antigo ou fora do ar: fica o que já estava na tela.
        }
    }

    /** Abrir um alerta conta como revisá-lo (igual ao Frigate): ele sai da faixa na hora. */
    suspend fun openedRecentAlert(item: ReviewSegment) {
        _recentAlerts.update { list -> list.filterNot { it.id == item.id } }
        try {
            api.markReviewed(listOf(item.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Não marcou: a próxima atualização traz o alerta de volta.
        }
        refresh()
    }

    private companion object {
        const val RECENT_LIMIT = 10
        const val RECENT_SECONDS = 3600
    }
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

/** Lista de textos; aceita também `[nome, score]` (formato de sub_labels em algumas versões). */
private fun JsonObject?.texts(key: String): List<String> =
    (this?.get(key) as? JsonArray)?.mapNotNull { it.firstText() }?.distinct() ?: emptyList()

private fun JsonElement.firstText(): String? = when (this) {
    is JsonPrimitive -> contentOrNull?.takeIf { it.isNotBlank() }
    is JsonArray -> firstOrNull()?.firstText()
    else -> null
}
