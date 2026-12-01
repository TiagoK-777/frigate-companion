package io.github.frigatecompanion.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/**
 * Métricas do Frigate (`GET /api/stats`). Campos que a versão do servidor não manda ficam
 * null ou vazios (ex.: qualidade da conexão das câmeras só existe nas versões novas).
 */
data class ServerStats(
    val version: String?,
    val latestVersion: String?,
    val uptimeSeconds: Long?,
    /** Quando o Frigate calculou estas métricas (epoch, segundos). */
    val lastUpdated: Long?,
    val cpuPercent: Double?,
    val memPercent: Double?,
    val gpus: List<GpuStats>,
    val detectors: List<DetectorStats>,
    val detectionFps: Double?,
    val cameras: List<CameraStats>,
    val storage: List<StorageStats>,
    /** Nome do enriquecimento (ex.: "image_embedding") -> tempo médio em ms. */
    val enrichments: Map<String, Double>,
) {
    /** Há versão estável mais nova que a do servidor. */
    val updateAvailable: Boolean
        get() {
            val current = version?.substringBefore('-') ?: return false
            val latest = latestVersion?.takeIf { it.isNotBlank() && it != "disabled" } ?: return false
            return compareVersions(latest, current) > 0
        }

    companion object {
        fun parse(root: JsonElement): ServerStats? {
            val obj = root as? JsonObject ?: return null
            val service = obj.obj("service")
            val system = obj.obj("cpu_usages")?.obj("frigate.full_system")
            return ServerStats(
                version = service?.text("version"),
                latestVersion = service?.text("latest_version"),
                uptimeSeconds = service?.num("uptime")?.toLong(),
                lastUpdated = service?.num("last_updated")?.toLong(),
                cpuPercent = system?.num("cpu"),
                memPercent = system?.num("mem"),
                gpus = obj.obj("gpu_usages")?.map { (name, v) ->
                    val g = v as? JsonObject
                    GpuStats(name, g?.num("gpu"), g?.num("mem"))
                }.orEmpty(),
                detectors = obj.obj("detectors")?.map { (name, v) ->
                    val d = v as? JsonObject
                    DetectorStats(name, d?.num("inference_speed"), d?.num("temperature"), d?.num("cpu"))
                }.orEmpty(),
                detectionFps = obj.num("detection_fps"),
                cameras = obj.obj("cameras")?.mapNotNull { (name, v) ->
                    val c = v as? JsonObject ?: return@mapNotNull null
                    CameraStats(
                        name = name,
                        cameraFps = c.num("camera_fps") ?: 0.0,
                        processFps = c.num("process_fps") ?: 0.0,
                        detectionFps = c.num("detection_fps") ?: 0.0,
                        skippedFps = c.num("skipped_fps") ?: 0.0,
                        detectionEnabled = (c["detection_enabled"] as? JsonPrimitive)?.let {
                            it.booleanOrNull ?: (it.contentOrNull == "1")
                        } ?: true,
                        connectionQuality = c.text("connection_quality"),
                        reconnectsLastHour = c.num("reconnects_last_hour")?.toInt(),
                    )
                }.orEmpty(),
                storage = service?.obj("storage")?.mapNotNull { (path, v) ->
                    val s = v as? JsonObject ?: return@mapNotNull null
                    StorageStats(path, s.num("total") ?: return@mapNotNull null, s.num("used") ?: 0.0)
                }.orEmpty(),
                enrichments = obj.obj("embeddings")?.entries
                    ?.filter { it.key.endsWith("_speed") }
                    ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.number()?.let { k.removeSuffix("_speed") to it } }
                    ?.toMap()
                    .orEmpty(),
            )
        }

        /**
         * Histórico do tempo de inferência por detector (`/api/stats/history?keys=detectors,service`),
         * do mais antigo para o mais novo.
         */
        fun parseInferenceHistory(root: JsonElement): Map<String, List<Double>> {
            val out = LinkedHashMap<String, MutableList<Double>>()
            (root as? JsonArray)?.forEach { point ->
                (point as? JsonObject)?.obj("detectors")?.forEach { (name, v) ->
                    (v as? JsonObject)?.num("inference_speed")?.let { out.getOrPut(name) { mutableListOf() } += it }
                }
            }
            return out
        }
    }
}

data class GpuStats(val name: String, val gpuPercent: Double?, val memPercent: Double?)

data class DetectorStats(val name: String, val inferenceMs: Double?, val temperature: Double?, val cpuPercent: Double?)

data class CameraStats(
    val name: String,
    val cameraFps: Double,
    val processFps: Double,
    val detectionFps: Double,
    val skippedFps: Double,
    val detectionEnabled: Boolean,
    /** "excellent", "fair", "poor"... (Frigate 0.17+). */
    val connectionQuality: String?,
    val reconnectsLastHour: Int?,
) {
    /** Sem quadros chegando: câmera desligada ou fora do ar. */
    val offline: Boolean get() = cameraFps <= 0.0
}

/** Ponto de montagem; tamanhos em MB, como o Frigate manda. */
data class StorageStats(val path: String, val totalMb: Double, val usedMb: Double) {
    val fraction: Float get() = if (totalMb > 0) (usedMb / totalMb).toFloat().coerceIn(0f, 1f) else 0f
}

/** Espaço das gravações por câmera (`/api/recordings/storage`), em MB e MB/h. */
data class CameraStorage(val usageMb: Double, val bandwidthMbPerHour: Double?)

fun parseCameraStorage(root: JsonElement): Map<String, CameraStorage> =
    (root as? JsonObject)?.mapNotNull { (name, v) ->
        val o = v as? JsonObject ?: return@mapNotNull null
        name to CameraStorage(o.num("usage") ?: return@mapNotNull null, o.num("bandwidth"))
    }?.toMap().orEmpty()

/** "0.18.3" > "0.18.2"; partes que não são número contam como 0. */
fun compareVersions(a: String, b: String): Int {
    val pa = a.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val pb = b.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val c = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}

/** 2079897.6 MB -> "1,98 TB". */
fun formatMegabytes(mb: Double, locale: Locale = Locale.getDefault()): String = when {
    mb >= 1024.0 * 1024 -> String.format(locale, "%.2f TB", mb / (1024.0 * 1024))
    mb >= 1024 -> String.format(locale, "%.1f GB", mb / 1024)
    else -> String.format(locale, "%.0f MB", mb)
}

/** 290054 s -> "3 d 8 h"; 4000 s -> "1 h 6 min". */
fun formatUptime(seconds: Long): String {
    val d = seconds / 86_400
    val h = seconds % 86_400 / 3_600
    val m = seconds % 3_600 / 60
    return when {
        d > 0 -> "$d d $h h"
        h > 0 -> "$h h $m min"
        else -> "$m min"
    }
}

private fun JsonObject.obj(key: String) = this[key] as? JsonObject

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

/** Número que pode vir como texto ("16.6", "3.33%"). */
private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.number()

private fun JsonPrimitive.number(): Double? =
    contentOrNull?.trim()?.removeSuffix("%")?.toDoubleOrNull()?.takeIf { !it.isNaN() }
