package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewsTest {
    private val clips = listOf(
        PreviewClip("/clips/previews/cam/0-3600.mp4", 0.0, 3600.0),
        PreviewClip("/clips/previews/cam/3600-7200.mp4", 3600.0, 7200.0),
    )

    @Test
    fun `prévia que cobre o instante`() {
        assertEquals(clips[0], clipAt(clips, 10.0))
        assertEquals(clips[1], clipAt(clips, 3600.0))
        assertNull(clipAt(clips, 7200.0))
    }

    @Test
    fun `lê o instante do nome do quadro`() {
        val frame = parsePreviewFrame("preview_casa_l_esquerdo-1796775746.044243.webp")
        assertEquals(1796775746.044243, frame!!.time, 1e-6)
        assertNull(parsePreviewFrame("preview_cam.webp"))
    }

    @Test
    fun `quadro mais próximo, sem sair da faixa coberta`() {
        val frames = listOf(100.0, 101.2, 102.5, 110.0).map { PreviewFrame("f$it", it) }
        assertEquals(101.2, frameAt(frames, 101.5)!!.time, 0.0)
        assertEquals(102.5, frameAt(frames, 102.0)!!.time, 0.0)
        assertEquals(100.0, frameAt(frames, 50.0)!!.time, 0.0)
        assertEquals(110.0, frameAt(frames, 500.0, tolerance = 400.0)!!.time, 0.0)
        assertNull(frameAt(frames, 500.0))
        assertNull(frameAt(emptyList(), 1.0))
    }
}
