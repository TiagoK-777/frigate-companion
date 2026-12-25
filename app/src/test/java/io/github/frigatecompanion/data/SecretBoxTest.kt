package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.crypto.KeyGenerator

class SecretBoxTest {
    private fun box(): SecretBox {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return SecretBox { key }
    }

    @Test
    fun `cifra e decifra`() {
        val box = box()
        val encrypted = box.encrypt("s3nhã çom acento")
        assertNotEquals("s3nhã çom acento", encrypted)
        assertEquals("s3nhã çom acento", box.decrypt(encrypted))
    }

    @Test
    fun `a mesma senha nunca gera o mesmo texto cifrado`() {
        val box = box()
        assertNotEquals(box.encrypt("senha"), box.encrypt("senha"))
    }

    @Test
    fun `outra chave ou dado corrompido devolve null`() {
        val encrypted = box().encrypt("senha")
        assertNull(box().decrypt(encrypted))
        assertNull(box().decrypt("não é base64"))
        assertNull(box().decrypt(""))
    }
}
