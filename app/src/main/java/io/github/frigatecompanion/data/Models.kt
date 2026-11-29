package io.github.frigatecompanion.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
) {
    val score: Double? get() = data?.topScore ?: legacyTopScore
}

@Serializable
data class EventData(
    @SerialName("top_score") val topScore: Double? = null,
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
