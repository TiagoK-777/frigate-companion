package io.github.frigatecompanion.data

import kotlinx.serialization.Serializable

/**
 * Prévia de uma hora de gravação (`/api/preview/...`): um MP4 pequeno (320x180, ~1 quadro por
 * segundo) que o Frigate gera para todo o tempo gravado, não só para eventos. O tempo do vídeo
 * acompanha o relógio: o segundo N do arquivo é `start + N`.
 */
@Serializable
data class PreviewClip(val src: String, val start: Double, val end: Double)

/** Quadro solto da hora atual, que ainda não virou MP4 (fica no cache do Frigate). */
data class PreviewFrame(val name: String, val time: Double)

/** Prévia que cobre o instante [t], se houver. */
fun clipAt(clips: List<PreviewClip>, t: Double): PreviewClip? =
    clips.firstOrNull { t >= it.start && t < it.end }

/**
 * Quadro mais próximo de [t] entre os quadros soltos (ordenados por tempo). Fora da faixa
 * coberta (com folga de [tolerance] segundos) não devolve nada, para não mostrar outra hora.
 */
fun frameAt(frames: List<PreviewFrame>, t: Double, tolerance: Double = 60.0): PreviewFrame? {
    if (frames.isEmpty()) return null
    var lo = 0
    var hi = frames.size - 1
    while (lo < hi) { // primeiro quadro com time >= t
        val mid = (lo + hi) / 2
        if (frames[mid].time < t) lo = mid + 1 else hi = mid
    }
    val after = frames[lo]
    val before = frames.getOrNull(lo - 1)
    val best = if (before != null && t - before.time <= after.time - t) before else after
    return best.takeIf { kotlin.math.abs(it.time - t) <= tolerance }
}

/** `preview_casa_frente-1796775746.044243.webp` → instante do quadro. */
internal fun parsePreviewFrame(name: String): PreviewFrame? {
    val time = name.substringAfterLast('-', "").substringBeforeLast('.').toDoubleOrNull() ?: return null
    return PreviewFrame(name, time)
}
