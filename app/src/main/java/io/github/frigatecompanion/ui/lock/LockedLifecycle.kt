package io.github.frigatecompanion.ui.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.flow.Flow

/**
 * Ciclo de vida que segue o da activity, mas não passa de CREATED enquanto [isPaused] for true.
 * O conteúdo atrás da tela de bloqueio continua montado (a navegação não perde o lugar),
 * mas tudo que respeita o ciclo de vida para: players liberados, fluxos e botão voltar parados.
 */
private class CappedLifecycleOwner(
    private val parent: LifecycleOwner,
    private val isPaused: () -> Boolean,
) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    val observer = LifecycleEventObserver { _, _ -> update() }

    fun update() {
        val parentState = parent.lifecycle.currentState
        val target = if (isPaused() && parentState > Lifecycle.State.CREATED) Lifecycle.State.CREATED else parentState
        // Depois de destruído o LifecycleRegistry não aceita mais mudanças.
        if (registry.currentState != Lifecycle.State.DESTROYED) registry.currentState = target
    }
}

/**
 * [isPaused] é lido a cada mudança do ciclo de vida da activity (na hora, sem esperar recomposição);
 * [pausedFlow] avisa quando ele muda com a activity parada no mesmo estado (bloquear/desbloquear).
 */
@Composable
fun PausableLifecycle(isPaused: () -> Boolean, pausedFlow: Flow<*>, content: @Composable () -> Unit) {
    val parent = LocalLifecycleOwner.current
    val owner = remember(parent) { CappedLifecycleOwner(parent, isPaused) }
    DisposableEffect(owner) {
        parent.lifecycle.addObserver(owner.observer)
        onDispose { parent.lifecycle.removeObserver(owner.observer) }
    }
    LaunchedEffect(owner) { pausedFlow.collect { owner.update() } }
    CompositionLocalProvider(LocalLifecycleOwner provides owner, content = content)
}
