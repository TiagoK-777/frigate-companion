package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionSettingsTest {

    @Test
    fun `sem esquema usa http, exceto na porta 8971`() {
        assertEquals("http://192.168.1.10:5000", ConnectionSettings.normalizeUrl(" 192.168.1.10:5000/ "))
        assertEquals("https://192.168.1.10:8971", ConnectionSettings.normalizeUrl("192.168.1.10:8971"))
        assertEquals("https://frigate.casa", ConnectionSettings.normalizeUrl("https://frigate.casa/"))
        assertEquals("http://nvr", ConnectionSettings.normalizeUrl("nvr"))
    }

    @Test
    fun `modo automatico usa o servidor so em https`() {
        assertFalse(ConnectionSettings(baseUrl = "http://192.168.1.10:5000").liveOverServer)
        assertTrue(ConnectionSettings(baseUrl = "https://frigate.casa").liveOverServer)
        assertTrue(ConnectionSettings(baseUrl = "http://x:5000", liveMode = LiveMode.SERVER).liveOverServer)
        assertFalse(ConnectionSettings(baseUrl = "https://x", liveMode = LiveMode.RTSP).liveOverServer)
    }

    @Test
    fun `go2rtc desconhecido nao bloqueia o video`() {
        assertTrue(Go2rtcStreams(null).has("garagem"))
        assertFalse(Go2rtcStreams(emptySet()).has("garagem"))
        assertTrue(Go2rtcStreams(setOf("garagem")).has("garagem"))
    }

    @Test
    fun `impressao digital formatada com dois pontos`() {
        assertEquals("AB:12:CD", formatFingerprint("AB12CD"))
    }

    @Test
    fun `endereco local troca so o endereco e o modo do ao vivo segue ele`() {
        val s = ConnectionSettings(
            baseUrl = "https://frigate.casa",
            username = "admin",
            localUrl = "http://192.168.1.10:5000",
        )
        val local = s.withLocalAddress()
        assertEquals("http://192.168.1.10:5000", local.baseUrl)
        assertEquals("admin", local.username)
        assertTrue(local.usingLocal)
        // http no local: o automático vai de RTSP direto, menor latência em casa.
        assertFalse(local.liveOverServer)
        assertTrue(s.liveOverServer)
    }

    @Test
    fun `sem endereco local continua no principal`() {
        val s = ConnectionSettings(baseUrl = "https://frigate.casa")
        assertFalse(s.hasLocalAddress)
        assertEquals(s, s.withLocalAddress())
    }

    @Test
    fun `confia nos certificados dos dois enderecos`() {
        assertEquals(setOf("AA", "BB"), ConnectionSettings(pinnedCertificate = "AA", localPinnedCertificate = "BB").pinnedCertificates)
        assertEquals(setOf("AA"), ConnectionSettings(pinnedCertificate = "AA").pinnedCertificates)
    }
}
