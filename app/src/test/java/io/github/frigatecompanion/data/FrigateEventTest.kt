package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrigateEventTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun event(data: String) = json.decodeFromString(
        FrigateEvent.serializer(),
        """{"id":"1.2-a","camera":"garagem","label":"person","start_time":10.5,"data":$data}""",
    )

    @Test
    fun `le a descricao da IA`() {
        assertEquals("Pessoa no portão", event("""{"description":"Pessoa no portão","top_score":0.8}""").description)
    }

    @Test
    fun `descricao vazia ou ausente vira nulo`() {
        assertNull(event("""{"description":""}""").description)
        assertNull(event("""{"description":null}""").description)
        assertNull(event("{}").description)
    }

    @Test
    fun `falso positivo so com imagem, evento encerrado e ainda nao enviado`() {
        val done = event("{}").copy(hasSnapshot = true, endTime = 20.0)
        assertTrue(done.canSendFalsePositive)
        assertFalse(done.copy(endTime = null).canSendFalsePositive)
        assertFalse(done.copy(hasSnapshot = false).canSendFalsePositive)
        assertFalse(done.copy(falsePositive = true).canSendFalsePositive)
    }
}
