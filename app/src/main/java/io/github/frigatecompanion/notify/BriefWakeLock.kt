package io.github.frigatecompanion.notify

import android.content.Context
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wake lock de CPU curto (PARTIAL_WAKE_LOCK), usado só durante o trabalho que não pode parar
 * no meio com a tela desligada: baixar a imagem e mostrar o aviso, ou fazer o handshake do
 * WebSocket. Nunca segura a tela e sempre tem timeout de segurança para não vazar se travar.
 *
 * Cada trecho usa seu próprio [PowerManager.WakeLock] (não contado por referência): o timeout
 * ou a soltura de um não interferem em outro trabalho que esteja acontecendo ao mesmo tempo.
 */
class BriefWakeLock(private val newHandle: () -> Handle) {

    /** Handle separado do Android para dar para testar o ciclo de vida na JVM. */
    interface Handle {
        fun acquire(timeoutMs: Long)
        fun release()
    }

    /**
     * Adquire agora e devolve uma função de soltura idempotente (pode chamar em onOpen,
     * onFailure, cancelamento etc. sem soltar mais de uma vez).
     */
    fun acquire(timeoutMs: Long): () -> Unit {
        val handle = try {
            newHandle()
        } catch (e: RuntimeException) {
            null
        } ?: return {}
        try {
            handle.acquire(timeoutMs)
        } catch (e: RuntimeException) {
            // ROM recusou o wake lock: segue sem ele (degrada só o conforto, nunca trava o app).
            return {}
        }
        val released = AtomicBoolean(false)
        return {
            if (released.compareAndSet(false, true)) {
                try {
                    handle.release()
                } catch (e: RuntimeException) {
                    // Já solto ou timeout já expirado: não há o que fazer.
                }
            }
        }
    }

    /** Mantém a CPU acordada só enquanto [block] roda; libera no finally (exceção ou cancelamento). */
    suspend fun <T> around(timeoutMs: Long, block: suspend () -> T): T {
        val release = acquire(timeoutMs)
        try {
            return block()
        } finally {
            release()
        }
    }

    companion object {
        fun forContext(context: Context, tag: String): BriefWakeLock = BriefWakeLock {
            val pm = context.getSystemService(PowerManager::class.java)
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag).apply { setReferenceCounted(false) }
            object : Handle {
                override fun acquire(timeoutMs: Long) = lock.acquire(timeoutMs)
                override fun release() {
                    if (lock.isHeld) lock.release()
                }
            }
        }
    }
}
