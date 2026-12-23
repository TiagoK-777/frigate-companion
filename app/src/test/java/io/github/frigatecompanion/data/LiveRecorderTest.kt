package io.github.frigatecompanion.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class LiveRecorderTest {
    /** Entrega os pedaços e depois cai ou trava, como um servidor desligado no meio. */
    private class FakeSource(private val chunks: Int, private val hang: Boolean = false) : CaptureSource {
        private var sent = 0
        override fun open() { if (chunks == 0) throw IOException("sem conexão") }
        override fun read(buffer: ByteArray): Int {
            if (sent++ < chunks) return 10
            if (hang) Thread.sleep(4_000)
            throw IOException("servidor caiu")
        }
        override fun close() = Unit
    }

    private fun tempFile() = File.createTempFile("gravacao", ".mp4").apply { deleteOnExit() }

    @Test
    fun `servidor cai no meio e o que ja veio fica no arquivo`() = runBlocking {
        val result = StreamCapture(FakeSource(chunks = 3), tempFile(), this).await()
        assertEquals(30L, result.file!!.length())
        assertFalse(result.complete)
    }

    @Test
    fun `parar com a transmissao travada nao espera nem perde o que veio`() = runBlocking {
        val capture = StreamCapture(FakeSource(chunks = 3, hang = true), tempFile(), this)
        delay(300)
        val start = System.nanoTime()
        val result = capture.stop()
        assertTrue((System.nanoTime() - start) / 1_000_000 < 3_000)
        assertEquals(30L, result.file!!.length())
        assertFalse(result.complete)
    }

    @Test
    fun `sem conexao nao ha arquivo`() = runBlocking {
        assertNull(StreamCapture(FakeSource(chunks = 0), tempFile(), this).await().file)
    }

    @Test
    fun `trechos parados so ficam com retencao all ou gravacao continua`() {
        fun keeps(text: String) = keepsStillRecording(Json.parseToJsonElement(text).jsonObject)
        val motion = """"alerts":{"retain":{"days":60.0,"mode":"motion"}}"""
        assertFalse(keepsStillRecording(null))
        assertFalse(keeps("""{"continuous":{"days":0.0},$motion}"""))
        assertFalse(keeps("""{"retain":{"days":0,"mode":"all"},$motion}"""))
        assertTrue(keeps("""{"continuous":{"days":3.0},$motion}"""))
        assertTrue(keeps("""{"retain":{"days":3,"mode":"all"},$motion}"""))
        assertTrue(keeps("""{"alerts":{"retain":{"days":60.0,"mode":"all"}}}"""))
    }
}
