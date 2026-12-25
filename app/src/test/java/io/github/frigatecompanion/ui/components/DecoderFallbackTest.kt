package io.github.frigatecompanion.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DecoderFallbackTest {
    private val isSoftware = { name: String -> name.startsWith("c2.android.") }

    @Test
    fun `usa só os decodificadores de software quando existem`() {
        val names = listOf("c2.exynos.hevc.decoder", "c2.android.hevc.decoder")
        assertEquals(listOf("c2.android.hevc.decoder"), onlySoftware(names, isSoftware))
    }

    @Test
    fun `sem decodificador de software mantém a lista`() {
        val names = listOf("c2.exynos.hevc.decoder")
        assertEquals(names, onlySoftware(names, isSoftware))
    }

    @Test
    fun `detalhes trazem só o que é conhecido`() {
        assertEquals(
            "video/hevc · hvc1.1.6.L153.B0 · 2560x1920 · c2.exynos.hevc.decoder",
            decoderDetails("video/hevc", "hvc1.1.6.L153.B0", 2560, 1920, "c2.exynos.hevc.decoder"),
        )
        assertEquals("video/avc", decoderDetails("video/avc", null, -1, -1, null))
        assertNull(decoderDetails(null, null, 0, 0, null))
    }
}
