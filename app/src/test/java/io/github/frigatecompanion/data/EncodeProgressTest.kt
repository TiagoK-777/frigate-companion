package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EncodeProgressTest {
    @Test
    fun `sem duracao nao ha porcentagem`() {
        assertNull(encodeProgress(5_000_000, 0))
    }

    @Test
    fun `segue o tempo gravado e so fecha 100 por cento no fim`() {
        assertEquals(0f, encodeProgress(0, 10_000_000)!!, 0f)
        assertEquals(0.5f, encodeProgress(5_000_000, 10_000_000)!!, 0.001f)
        assertEquals(0.99f, encodeProgress(12_000_000, 10_000_000)!!, 0f)
    }
}
