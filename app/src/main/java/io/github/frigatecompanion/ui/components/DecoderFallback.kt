package io.github.frigatecompanion.ui.components

import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * Escolhe o decodificador do player. Começa na ordem do Android (o do chip primeiro); com
 * [softwareOnly] ligado usa só os do próprio Android, para os aparelhos em que o do chip recusa
 * o vídeo da câmera. Vale a partir do próximo `prepare()`.
 */
@UnstableApi
internal class FallbackCodecSelector : MediaCodecSelector {
    /** Ligado na thread principal e lido na de reprodução. */
    @Volatile
    var softwareOnly = false

    override fun getDecoderInfos(mimeType: String, secure: Boolean, tunneling: Boolean): List<MediaCodecInfo> {
        val infos = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        return if (softwareOnly) onlySoftware(infos) { it.softwareOnly } else infos
    }
}

/** Só os itens de software; sem nenhum, devolve a lista inteira para não ficar sem decodificador. */
internal fun <T> onlySoftware(items: List<T>, isSoftware: (T) -> Boolean): List<T> =
    items.filter(isSoftware).ifEmpty { items }

/** Formato e decodificador que falharam, para o usuário informar num relato; null se não for do decodificador. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlaybackException.decoderDetails(): String? {
    val decoder = when (val error = cause) {
        is MediaCodecRenderer.DecoderInitializationException -> error.codecInfo?.name
        is MediaCodecDecoderException -> error.codecInfo?.name
        else -> return null
    }
    val format = (this as? ExoPlaybackException)?.rendererFormat
    return decoderDetails(format?.sampleMimeType, format?.codecs, format?.width ?: 0, format?.height ?: 0, decoder)
}

internal fun decoderDetails(mimeType: String?, codecs: String?, width: Int, height: Int, decoder: String?): String? =
    listOfNotNull(mimeType, codecs, if (width > 0 && height > 0) "${width}x$height" else null, decoder)
        .joinToString(" · ")
        .ifEmpty { null }
