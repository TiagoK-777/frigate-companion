package io.github.frigatecompanion.ui.events

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.frigatecompanion.AppContainer
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EventsUiState(
    val events: List<FrigateEvent> = emptyList(),
    /** Vazio = todas. */
    val cameras: Set<String> = emptySet(),
    /** Vazio = todos. */
    val labels: Set<String> = emptySet(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
)

/** Mantém a lista e os filtros ao navegar para o player e voltar. */
class EventsViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(EventsUiState())
    val state: StateFlow<EventsUiState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        refresh()
        viewModelScope.launch { if (container.cameras.state.value.isEmpty()) container.cameras.refresh() }
    }

    fun setCameras(cameras: Set<String>) {
        _state.update { it.copy(cameras = cameras) }
        refresh()
    }

    fun setLabels(labels: Set<String>) {
        _state.update { it.copy(labels = labels) }
        refresh()
    }

    fun clearFilters() {
        _state.update { it.copy(cameras = emptySet(), labels = emptySet()) }
        refresh()
    }

    // A API do Frigate aceita listas separadas por vírgula.
    private val EventsUiState.cameraParam get() = cameras.takeIf { it.isNotEmpty() }?.joinToString(",")
    private val EventsUiState.labelParam get() = labels.takeIf { it.isNotEmpty() }?.joinToString(",")

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val s = _state.value
            try {
                val list = container.api.getEvents(camera = s.cameraParam, label = s.labelParam, limit = PAGE_SIZE)
                _state.update {
                    it.copy(events = list, loading = false, endReached = list.size < PAGE_SIZE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.endReached || s.events.isEmpty()) return
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            try {
                val more = container.api.getEvents(
                    camera = s.cameraParam,
                    label = s.labelParam,
                    before = s.events.last().startTime,
                    limit = PAGE_SIZE,
                )
                _state.update {
                    it.copy(
                        events = (it.events + more).distinctBy { e -> e.id },
                        loadingMore = false,
                        endReached = more.size < PAGE_SIZE,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false, error = e.friendlyMessage()) }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 50
    }
}
