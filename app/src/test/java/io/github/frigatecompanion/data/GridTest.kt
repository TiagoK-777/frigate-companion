package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridTest {
    @Test
    fun subPeloRotulo() {
        assertEquals("cam_sub", pickSubStream(linkedMapOf("Main" to "cam", "Sub" to "cam_sub")))
    }

    @Test
    fun subPeloNomeDoStream() {
        assertEquals("cam_low", pickSubStream(linkedMapOf("A" to "cam_hd", "B" to "cam_low")))
    }

    @Test
    fun semIndicioUsaOUltimo() {
        assertEquals("b", pickSubStream(linkedMapOf("A" to "a", "B" to "b")))
    }

    @Test
    fun unicoStream() {
        assertEquals("cam", pickSubStream(mapOf("Principal" to "cam")))
        assertNull(pickSubStream(emptyMap()))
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
