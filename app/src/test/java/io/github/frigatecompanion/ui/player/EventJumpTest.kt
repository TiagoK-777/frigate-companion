package io.github.frigatecompanion.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventJumpTest {
    private val starts = listOf(300.0, 100.0, 200.0) // não precisa vir ordenado

    @Test
    fun `próximo evento depois da agulha`() {
        assertEquals(200.0, nextEventStart(starts, 100.0)!!, 0.0) // parado no início de um, vai ao seguinte
        assertEquals(100.0, nextEventStart(starts, 0.0)!!, 0.0)
        assertNull(nextEventStart(starts, 300.0))
    }

    @Test
    fun `anterior volta ao começo do atual ou ao de antes`() {
        assertEquals(200.0, previousEventStart(starts, 250.0)!!, 0.0) // dentro do evento: volta ao começo
        assertEquals(100.0, previousEventStart(starts, 201.0)!!, 0.0) // logo no começo: o de antes
        assertNull(previousEventStart(starts, 101.0))
    }
}
