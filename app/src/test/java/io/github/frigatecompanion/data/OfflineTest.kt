package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTest {
    private val min = 60_000L
    private val delay = 2 * min
    private val down = mapOf("garagem" to true, "jardim" to false)
    private val up = mapOf("garagem" to false, "jardim" to false)

    @Test
    fun `lê as câmeras sem quadros, CPU e memória no tópico stats`() {
        val inner = """{\"cpu_usages\":{\"frigate.full_system\":{\"cpu\":\"91.5\",\"mem\":\"40.0\"}},""" +
            """\"cameras\":{\"garagem\":{\"camera_fps\":0.0},\"jardim\":{\"camera_fps\":5.1}}}"""
        listOf("\"$inner\"", inner.replace("\\", "")).forEach { payload ->
            val stats = parseStatsMessage("""{"topic":"stats","payload":$payload}""")!!
            assertEquals(down, stats.cameras.associate { it.name to it.offline })
            assertEquals(91.5, stats.cpuPercent!!, 0.01)
            assertEquals(40.0, stats.memPercent!!, 0.01)
        }
        assertNull(parseStatsMessage("""{"topic":"events","payload":"$inner"}"""))
        assertNull(parseStatsMessage("não é json"))
    }

    @Test
    fun `avisa uma vez depois do tempo e de novo só em outra queda`() {
        val t = OfflineTracker()
        assertTrue(t.onCameras(down, 0, delay).due.isEmpty())
        assertTrue(t.onCameras(down, min, delay).due.isEmpty())
        assertEquals(listOf("garagem"), t.onCameras(down, 2 * min, delay).due)
        // Sem confirmar (pausado ou sem resposta do servidor), continua pendente.
        assertEquals(listOf("garagem"), t.onCameras(down, 3 * min, delay).due)
        t.markAlerted("garagem")
        assertTrue(t.onCameras(down, 4 * min, delay).due.isEmpty())
        assertEquals(listOf("garagem"), t.onCameras(up, 5 * min, delay).recovered)
        assertTrue(t.onCameras(up, 6 * min, delay).recovered.isEmpty())
        t.onCameras(down, 7 * min, delay)
        assertEquals(listOf("garagem"), t.onCameras(down, 9 * min, delay).due)
    }

    @Test
    fun `queda curta não avisa`() {
        val t = OfflineTracker()
        t.onCameras(down, 0, delay)
        val step = t.onCameras(up, min, delay)
        assertTrue(step.recovered.isEmpty())
        assertTrue(t.onCameras(down, 2 * min, delay).due.isEmpty())
    }

    @Test
    fun `recomeça a contar depois de muito tempo sem notícias`() {
        val t = OfflineTracker()
        t.onCameras(down, 0, delay)
        assertTrue(t.onCameras(down, 60 * min, delay).due.isEmpty())
        assertEquals(listOf("garagem"), t.onCameras(down, 62 * min, delay).due)
    }

    @Test
    fun `câmera desligada no Frigate fica adiada`() {
        val t = OfflineTracker()
        t.postpone("garagem", 5 * min)
        assertTrue(t.onCameras(down, 6 * min, delay).due.isEmpty())
        assertEquals(listOf("garagem"), t.onCameras(down, 7 * min, delay).due)
    }

    @Test
    fun `reinício do serviço não repete o aviso`() {
        val t = OfflineTracker()
        t.restore(setOf("garagem", OfflineTracker.SERVER))
        assertTrue(t.onServerConnected())
        assertTrue(t.onCameras(down, 10 * min, 0).due.isEmpty())
        // Saiu do Frigate ou do filtro de câmeras.
        assertEquals(listOf("garagem"), t.onCameras(mapOf("jardim" to false), 11 * min, delay).gone)
        assertTrue(t.alerted.isEmpty())
    }

    @Test
    fun `servidor só conta falhas confiáveis`() {
        val t = OfflineTracker()
        assertFalse(t.onServerFailure(0, delay, reliable = true))
        assertFalse(t.onServerFailure(min, delay, reliable = false))
        assertFalse(t.onServerFailure(2 * min, delay, reliable = true))
        assertTrue(t.onServerFailure(4 * min, delay, reliable = true))
        t.markAlerted(OfflineTracker.SERVER)
        assertFalse(t.onServerFailure(5 * min, delay, reliable = true))
        // As câmeras não mexem no aviso do servidor.
        assertTrue(t.onCameras(up, 6 * min, delay).gone.isEmpty())
        assertTrue(t.onServerConnected())
        assertFalse(t.onServerConnected())
    }

    @Test
    fun `desligar o aviso das câmeras mantém o do servidor`() {
        val t = OfflineTracker()
        t.restore(setOf("garagem", OfflineTracker.SERVER))
        assertEquals(setOf("garagem"), t.clearCameras())
        assertEquals(setOf(OfflineTracker.SERVER), t.alerted)
    }

    @Test
    fun `uso alto só avisa depois de alguns minutos seguidos`() {
        val t = UsageTracker()
        assertEquals(UsageTracker.Result.NONE, t.onSample(95.0, 90, 0))
        assertEquals(UsageTracker.Result.NORMAL, t.onSample(50.0, 90, 4 * min))
        assertEquals(UsageTracker.Result.NONE, t.onSample(95.0, 90, 5 * min))
        assertEquals(UsageTracker.Result.NONE, t.onSample(null, 90, 6 * min))
        assertEquals(UsageTracker.Result.DUE, t.onSample(90.0, 90, 10 * min))
        t.markAlerted()
        assertEquals(UsageTracker.Result.NONE, t.onSample(99.0, 90, 20 * min))
        // Oscilar em volta do limite não repete o aviso.
        assertEquals(UsageTracker.Result.NONE, t.onSample(88.0, 90, 21 * min))
        assertEquals(UsageTracker.Result.NONE, t.onSample(95.0, 90, 30 * min))
        assertEquals(UsageTracker.Result.NORMAL, t.onSample(80.0, 90, 31 * min))
    }
}
