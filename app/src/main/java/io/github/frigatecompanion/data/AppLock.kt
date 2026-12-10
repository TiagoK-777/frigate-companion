package io.github.frigatecompanion.data

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppLockPrefs(val enabled: Boolean = false, val timeoutSeconds: Int = DEFAULT_TIMEOUT) {
    companion object {
        const val DEFAULT_TIMEOUT = 60

        /** Opções de "bloquear depois de", em segundos (0 = assim que sair do app). */
        val TIMEOUT_OPTIONS = listOf(0, 60, 5 * 60, 15 * 60)
    }
}

/** Se o app deve voltar bloqueado depois de [elapsedMs] em segundo plano. */
internal fun shouldRelock(elapsedMs: Long, timeoutSeconds: Int): Boolean = elapsedMs >= timeoutSeconds * 1000L

/**
 * Estado do bloqueio do app. Fica no AppContainer (vive com o processo), então girar a tela ou
 * trocar o idioma não bloqueia de novo; um processo novo sempre começa bloqueado.
 */
class AppLock(private val settings: SettingsRepository, private val scope: CoroutineScope) {

    /** null = ainda carregando do disco. */
    val prefs: StateFlow<AppLockPrefs?> = settings.appLock.stateIn(scope, SharingStarted.Eagerly, null)

    private var unlocked = false
    private var backgroundAt: Long? = null

    /** A tela de bloqueio abre o pedido de digital sozinha quando isto é true (e zera). */
    private val _promptRequested = MutableStateFlow(true)
    val promptRequested: StateFlow<Boolean> = _promptRequested.asStateFlow()

    /** true enquanto o pedido de digital/senha está aberto (a tela de senha do sistema para a activity). */
    @Volatile var authenticating = false

    // Atualizado na hora (não por um fluxo assíncrono): ao voltar ao app o bloqueio precisa valer
    // antes de as telas receberem ON_START, senão o vídeo começa a tocar por trás.
    private val _locked = MutableStateFlow<Boolean?>(null)

    /** null = ainda não se sabe; true = mostrar a tela de bloqueio. */
    val locked: StateFlow<Boolean?> = _locked.asStateFlow()

    init {
        scope.launch { prefs.collect { refresh() } }
    }

    @Synchronized
    private fun refresh() {
        _locked.value = prefs.value?.let { it.enabled && !unlocked }
    }

    fun onBackground() {
        if (!authenticating) backgroundAt = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        val at = backgroundAt ?: return
        backgroundAt = null
        val p = prefs.value ?: return
        if (p.enabled && shouldRelock(SystemClock.elapsedRealtime() - at, p.timeoutSeconds)) {
            unlocked = false
            refresh()
        }
        // Voltou ao app ainda bloqueado (ou recém-bloqueado): pede a digital de novo.
        if (locked.value != false) _promptRequested.value = true
    }

    fun consumePrompt() {
        _promptRequested.value = false
    }

    fun unlock() {
        unlocked = true
        refresh()
    }

    /** Liga ou desliga (depois de confirmar a digital na tela de ajustes). */
    fun setEnabled(enabled: Boolean) {
        unlock()
        scope.launch { settings.setAppLockEnabled(enabled) }
    }

    fun setTimeout(seconds: Int) {
        scope.launch { settings.setAppLockTimeout(seconds) }
    }

    /** O celular ficou sem bloqueio de tela: desliga o bloqueio para não trancar o usuário fora. */
    fun disableBecauseUnavailable() = setEnabled(false)
}
