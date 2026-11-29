package io.github.frigatecompanion.data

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
    val width: Int,
    val height: Int,
    val trackedObjects: List<String>,
    val order: Int,
    /** Tem ONVIF configurado no Frigate (pré-requisito para PTZ). */
    val onvifConfigured: Boolean = false,
) {
    val displayName: String get() = prettyCameraName(name)
    val aspectRatio: Float get() = (width.toFloat() / height.coerceAtLeast(1)).coerceIn(0.5f, 3f)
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
}

@Serializable
data class EventData(
    @SerialName("top_score") val topScore: Double? = null,
    @SerialName("recognized_license_plate") val recognizedLicensePlate: String? = null,
)

/** Recursos do servidor que mudam o que a interface oferece. */
data class ServerFeatures(
    val semanticSearch: Boolean = false,
    val genAi: Boolean = false,
    val licensePlates: Boolean = false,
)

/** Filtros da busca. Conjuntos vazios = sem filtro. */
data class SearchFilters(
    val cameras: Set<String> = emptySet(),
    val labels: Set<String> = emptySet(),
    val plates: Set<String> = emptySet(),
    val subLabels: Set<String> = emptySet(),
    /** Só eventos depois deste instante (segundos Unix). */
    val after: Double? = null,
) {
    val isEmpty: Boolean
        get() = cameras.isEmpty() && labels.isEmpty() && plates.isEmpty() && subLabels.isEmpty() && after == null
}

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
