package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridTest {
    private fun sub(
        streams: Map<String, String>,
        detect: String? = null,
        go2rtc: Set<String> = emptySet(),
    ) = chooseSubStream("cam", streams, detect, go2rtc)

    @Test
    fun subPeloRotulo() {
        assertEquals("cam_sub", sub(linkedMapOf("Main" to "cam", "Sub" to "cam_sub")))
    }

    @Test
    fun subPeloNomeDoStream() {
        assertEquals("cam_low", sub(linkedMapOf("A" to "cam_hd", "B" to "cam_low")))
    }

    @Test
    fun subPelaEntradaDeDeteccao() {
        assertEquals("cam_detect", sub(mapOf("Principal" to "cam"), detect = "cam_detect"))
        // Detecção no mesmo stream do principal não conta.
        assertNull(sub(mapOf("Principal" to "cam"), detect = "cam"))
    }

    @Test
    fun subPeloGo2rtc() {
        assertEquals("cam_sub", sub(mapOf("Principal" to "cam"), go2rtc = setOf("cam", "cam_sub", "outra_sub")))
    }

    @Test
    fun semIndicioUsaOUltimo() {
        assertEquals("b", sub(linkedMapOf("A" to "a", "B" to "b")))
    }

    @Test
    fun soOPrincipalNaoTemSub() {
        assertNull(sub(mapOf("Principal" to "cam")))
        assertNull(sub(emptyMap()))
    }

    @Test
    fun nomeDoRestream() {
        assertEquals("cam_sub", restreamName("rtsp://127.0.0.1:8554/cam_sub?video=copy"))
        assertEquals("cam", restreamName("rtsp://user:pw@localhost:8554/cam"))
        assertNull(restreamName("rtsp://192.168.1.20:554/h264Preview_01_sub"))
    }

    @Test
    fun colunasEmRetratoEPaisagem() {
        // Retrato (393 x 700): 4 câmeras ficam maiores numa coluna só.
        assertEquals(1, bestGridColumns(4, 393f, 700f))
        // Paisagem (800 x 360): 4 câmeras em 2 x 2.
        assertEquals(2, bestGridColumns(4, 800f, 360f))
        assertEquals(3, bestGridColumns(9, 800f, 360f))
        assertEquals(1, bestGridColumns(1, 100f, 100f))
    }
}
