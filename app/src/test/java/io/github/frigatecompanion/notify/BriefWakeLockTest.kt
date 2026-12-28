package io.github.frigatecompanion.notify

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefWakeLockTest {

    private class FakeHandle(val failAcquire: Boolean = false) : BriefWakeLock.Handle {
        var acquiredWith: Long? = null
        var releases = 0
        override fun acquire(timeoutMs: Long) {
            if (failAcquire) throw SecurityException("sem permissão de wake lock")
            acquiredWith = timeoutMs
        }
        override fun release() {
            releases++
        }
    }

    @Test
    fun `around adquire com timeout e solta no fim normal`() = runBlocking {
        val handle = FakeHandle()
        val lock = BriefWakeLock { handle }
        val result = lock.around(20_000L) { "feito" }
        assertEquals("feito", result)
        assertEquals(20_000L, handle.acquiredWith)
        assertEquals(1, handle.releases)
    }

    @Test
    fun `soltura acontece mesmo com excecao ou cancelamento`() = runBlocking {
        val h1 = FakeHandle()
        try {
            BriefWakeLock { h1 }.around(5_000L) { throw IllegalStateException("falhou") }
        } catch (_: IllegalStateException) {
        }
        assertEquals(1, h1.releases)

        val h2 = FakeHandle()
        try {
            BriefWakeLock { h2 }.around(5_000L) { throw CancellationException("cancelado") }
        } catch (_: CancellationException) {
        }
        assertEquals(1, h2.releases)
    }

    @Test
    fun `funcao de soltura e idempotente e trabalhos simultaneos sao independentes`() {
        val handles = mutableListOf<FakeHandle>()
        val lock = BriefWakeLock { FakeHandle().also { handles.add(it) } }

        val releaseA = lock.acquire(10_000L)
        val releaseB = lock.acquire(10_000L)
        assertEquals(2, handles.size)

        releaseA()
        releaseA() // segunda chamada não pode mexer no contador do B nem soltar duas vezes
        assertEquals(1, handles[0].releases)
        assertEquals(0, handles[1].releases)

        releaseB()
        releaseB()
        assertEquals(1, handles[1].releases)
    }

    @Test
    fun `se a ROM recusar o wake lock o trabalho ainda roda`() = runBlocking {
        var ran = false
        val lock = BriefWakeLock { FakeHandle(failAcquire = true) }
        lock.around(10_000L) { ran = true }
        assertTrue(ran)
    }
}
