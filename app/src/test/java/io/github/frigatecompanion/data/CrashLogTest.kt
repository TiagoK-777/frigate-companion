package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    private val trace = """
        java.lang.IllegalStateException: Unsupported concurrent change during composition
        	at androidx.compose.runtime.Recomposer.a(SourceFile:1)
        Caused by: java.lang.RuntimeException: inner
    """.trimIndent()

    private fun report() = buildCrashReport(
        time = 0L,
        versionName = "0.3.0",
        versionCode = 300,
        device = "Xiaomi Mi A2",
        android = "13 (API 33)",
        thread = "main",
        stackTrace = trace + "\n\n",
    )

    @Test
    fun `relatório traz versão, aparelho e a pilha inteira`() {
        val text = report()
        assertTrue(text.startsWith("Frigate Companion 0.3.0 (300)\n"))
        assertTrue(text.contains("Device: Xiaomi Mi A2\n"))
        assertTrue(text.contains("Thread: main\n"))
        assertTrue(text.endsWith("Caused by: java.lang.RuntimeException: inner\n"))
    }

    @Test
    fun `título é a primeira linha da pilha sem o pacote`() {
        assertEquals("IllegalStateException: Unsupported concurrent change during composition", crashTitle(report()))
        assertEquals("NullPointerException", crashTitle("cabeçalho\n\njava.lang.NullPointerException\n\tat x"))
        assertEquals("", crashTitle("só cabeçalho"))
    }

    @Test
    fun `mantém só as falhas mais recentes`() {
        val names = listOf("crash-100.txt", "crash-300.txt", "outro.txt", "crash-200.txt", "crash-50.txt")
        assertEquals(listOf("crash-100.txt", "crash-50.txt"), CrashLog.filesToPrune(names, keep = 2))
        assertEquals(emptyList<String>(), CrashLog.filesToPrune(names, keep = 10))
    }

    @Test
    fun `hora vem do nome do arquivo`() {
        assertEquals(123L, CrashLog.timeFromName("crash-123.txt"))
        assertNull(CrashLog.timeFromName("crash-abc.txt"))
        assertNull(CrashLog.timeFromName("notes.txt"))
    }
}
