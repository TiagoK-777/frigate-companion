package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class IssueReportTest {
    private fun draft(report: String?) =
        issueDraft("https://github.com/x/y/issues/new", "Título & cia", listOf("App: 1.0"), report, listOf("ontem · crash"))

    private fun body(draft: IssueDraft) = URLDecoder.decode(draft.url.substringAfter("&body="), "UTF-8")

    @Test
    fun `relatório curto vai inteiro`() {
        val draft = draft("java.lang.Error: x\n\tat a.b(C:1)")
        assertNull(draft.fullReport)
        assertTrue(draft.url.contains("?title=T%C3%ADtulo+%26+cia&body="))
        assertTrue(body(draft).contains("java.lang.Error: x\n\tat a.b(C:1)"))
        assertTrue(body(draft).contains("- ontem · crash"))
    }

    @Test
    fun `sem relatório não há bloco de código`() {
        assertFalse(body(draft(null)).contains("```"))
    }

    @Test
    fun `relatório longo cabe no limite e mantém a causa`() {
        val frames = (1..300).joinToString("\n") { "\tat pacote.Classe.metodo(SourceFile:$it)" }
        val report = "java.lang.Error: x\n$frames\nCaused by: java.io.IOException: y\n$frames"
        val draft = draft(report)
        assertTrue(draft.url.length <= MAX_ISSUE_URL)
        assertTrue(body(draft).contains("Caused by: java.io.IOException: y"))
        assertEquals(report, draft.fullReport)
    }

    @Test
    fun `texto sem pilha também cabe no limite`() {
        val draft = draft("ação 🎥 ".repeat(5_000))
        assertTrue(draft.url.length <= MAX_ISSUE_URL)
        assertNotNull(draft.fullReport)
    }

    @Test
    fun `ANR fica só com a thread principal`() {
        val text = mainThread("Subject: ANR\n\n\"Signal\" prio=5\n  at x\n\n\"main\" prio=5\n  at a.b\n\n\"outra\" prio=5\n  at c.d")
        assertTrue(text.contains("at a.b"))
        assertFalse(text.contains("outra"))
    }

    @Test
    fun `tira endereços, IPs e e-mails`() {
        val hosts = listOf("frigate.casa.com")
        fun r(text: String) = redact(text, hosts)
        assertEquals("GET <url> falhou", r("GET https://user:senha@frigate.casa.com/api/sala?token=abc falhou"))
        assertEquals("Failed to connect to /<ip>:5000", r("Failed to connect to /192.168.1.10:5000"))
        assertEquals("connect to [<ip>]:443", r("connect to [2804:14c:65::1]:443"))
        assertEquals("Unable to resolve host <server>: x", r("Unable to resolve host \"outro.lan\": x"))
        assertEquals("<server>:443 failed to respond", r("Frigate.casa.com:443 failed to respond"))
        assertEquals("de <email>", r("de ana@casa.com.br"))
    }

    @Test
    fun `não mexe em horas, versões nem na pilha`() {
        val text = "Time: 2026-12-25 21:19:08 -0300\nFrigate Companion 0.5.0-beta4 (500)\n\tat a.b.c.d(SourceFile:12)"
        assertEquals(text, redact(text, emptyList()))
    }
}
