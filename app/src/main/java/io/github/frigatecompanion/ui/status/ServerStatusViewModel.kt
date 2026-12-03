package io.github.frigatecompanion.ui.status

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import io.github.frigatecompanion.AppContainer
import io.github.frigatecompanion.data.CameraStorage
import io.github.frigatecompanion.data.ServerStats
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ServerStatusUiState(
    val stats: ServerStats? = null,
    val cameraStorage: Map<String, CameraStorage> = emptyMap(),
    /** Detector -> tempos de inferência (ms), do mais antigo ao mais novo. */
    val inferenceHistory: Map<String, List<Double>> = emptyMap(),
    /** CPU geral (%) desde que a tela abriu: o histórico do servidor com CPU é pesado demais. */
    val cpuHistory: List<Double> = emptyList(),
    val error: String? = null,
)

/**
 * Métricas do Frigate. A tela chama [poll] periodicamente só enquanto está visível;
 * o servidor recalcula as métricas a cada ~15 s.
 */
class ServerStatusViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(ServerStatusUiState())
    val state: StateFlow<ServerStatusUiState> = _state.asStateFlow()
    private var historyLoaded = false
    private var storageLoadedAt = 0L

    suspend fun poll() = coroutineScope {
        val api = container.api
        if (!historyLoaded) {
            launch {
                runCatchingNonCancel { api.getInferenceHistory() }?.let { history ->
                    historyLoaded = true
                    // Mantém o que já chegou pelas consultas enquanto o histórico baixava.
                    _state.update { s -> s.copy(inferenceHistory = history.mergedWith(s.inferenceHistory)) }
                }
            }
        }
        // O espaço por câmera muda devagar e custa uma consulta ao banco: no máximo a cada 5 min.
        if (System.currentTimeMillis() - storageLoadedAt > STORAGE_INTERVAL_MS) {
            launch {
                runCatchingNonCancel { api.getCameraStorage() }?.let { storage ->
                    storageLoadedAt = System.currentTimeMillis()
                    _state.update { it.copy(cameraStorage = storage) }
                }
            }
        }
        try {
            val stats = api.getStats() ?: throw IllegalStateException(str(R.string.error_unexpected_response))
            _state.update { s ->
                val fresh = s.stats?.lastUpdated == null || stats.lastUpdated != s.stats.lastUpdated
                s.copy(
                    stats = stats,
                    error = null,
                    cpuHistory = if (fresh && stats.cpuPercent != null) {
                        (s.cpuHistory + stats.cpuPercent).takeLast(MAX_POINTS)
                    } else {
                        s.cpuHistory
                    },
                    inferenceHistory = if (fresh) s.inferenceHistory.appending(stats) else s.inferenceHistory,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(error = e.friendlyMessage()) }
        }
    }

    private fun Map<String, List<Double>>.appending(stats: ServerStats): Map<String, List<Double>> {
        val out = toMutableMap()
        stats.detectors.forEach { d ->
            d.inferenceMs?.let { out[d.name] = (out[d.name].orEmpty() + it).takeLast(MAX_POINTS) }
        }
        return out
    }

    private fun Map<String, List<Double>>.mergedWith(recent: Map<String, List<Double>>) =
        (keys + recent.keys).associateWith { (this[it].orEmpty() + recent[it].orEmpty()).takeLast(MAX_POINTS) }

    private suspend fun <T> runCatchingNonCancel(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        const val POLL_INTERVAL_MS = 10_000L
        private const val STORAGE_INTERVAL_MS = 5 * 60_000L
        private const val MAX_POINTS = 120
    }
}
