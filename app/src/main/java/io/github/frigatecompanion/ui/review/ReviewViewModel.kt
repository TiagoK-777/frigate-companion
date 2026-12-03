package io.github.frigatecompanion.ui.review

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.frigatecompanion.AppContainer
import io.github.frigatecompanion.data.ReviewSegment
import io.github.frigatecompanion.data.Severity
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewUiState(
    val severity: Severity = Severity.ALERT,
    /** Só os itens ainda não revistos (padrão, como no Frigate). */
    val onlyUnreviewed: Boolean = true,
    /** Vazio = todas. */
    val cameras: Set<String> = emptySet(),
    /** Vazio = todos. */
    val labels: Set<String> = emptySet(),
    val items: List<ReviewSegment> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
    /** Aviso passageiro (snackbar); a tela zera depois de mostrar. */
    val message: String? = null,
) {
    val unreviewedLoaded: List<ReviewSegment> get() = items.filterNot { it.reviewed }
}

/** Lista de revisão com filtros e paginação; sobrevive à ida ao player e volta. */
class ReviewViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        refresh()
        viewModelScope.launch { if (container.cameras.state.value.isEmpty()) container.cameras.refresh() }
    }

    fun setSeverity(severity: Severity) {
        if (severity == _state.value.severity) return
        _state.update { it.copy(severity = severity, items = emptyList()) }
        refresh()
    }

    fun setOnlyUnreviewed(only: Boolean) {
        _state.update { it.copy(onlyUnreviewed = only) }
        refresh()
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

    fun messageShown() = _state.update { it.copy(message = null) }

    // A API do Frigate aceita listas separadas por vírgula.
    private val ReviewUiState.cameraParam get() = cameras.takeIf { it.isNotEmpty() }?.joinToString(",")
    private val ReviewUiState.labelParam get() = labels.takeIf { it.isNotEmpty() }?.joinToString(",")

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            launch { container.reviews.refresh() }
            val s = _state.value
            try {
                val list = container.api.getReviews(
                    severity = s.severity,
                    onlyUnreviewed = s.onlyUnreviewed,
                    cameras = s.cameraParam,
                    labels = s.labelParam,
                    limit = PAGE_SIZE,
                )
                _state.update { it.copy(items = list, loading = false, endReached = list.size < PAGE_SIZE) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.endReached || s.items.isEmpty()) return
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            try {
                val more = container.api.getReviews(
                    severity = s.severity,
                    onlyUnreviewed = s.onlyUnreviewed,
                    cameras = s.cameraParam,
                    labels = s.labelParam,
                    before = s.items.last().startTime,
                    limit = PAGE_SIZE,
                )
                _state.update {
                    it.copy(
                        items = (it.items + more).distinctBy { r -> r.id },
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

    /** Abrir um item conta como revisá-lo (igual ao Frigate). */
    fun opened(item: ReviewSegment) {
        if (!item.reviewed) setReviewed(listOf(item.id), true, quiet = true)
    }

    fun toggleReviewed(item: ReviewSegment) = setReviewed(listOf(item.id), !item.reviewed)

    fun markAllReviewed() {
        val ids = _state.value.unreviewedLoaded.map { it.id }
        if (ids.isNotEmpty()) setReviewed(ids, true)
    }

    /**
     * Atualiza a lista na hora e desfaz se o servidor recusar. Os itens marcados continuam
     * visíveis (esmaecidos) até a próxima atualização, para a lista não pular sob o dedo.
     */
    private fun setReviewed(ids: List<String>, reviewed: Boolean, quiet: Boolean = false) {
        val idSet = ids.toSet()
        fun apply(value: Boolean) = _state.update { s ->
            s.copy(items = s.items.map { if (it.id in idSet) it.copy(reviewed = value) else it })
        }
        apply(reviewed)
        viewModelScope.launch {
            try {
                if (reviewed) container.api.markReviewed(ids) else ids.forEach { container.api.markUnreviewed(it) }
                if (!quiet && ids.size > 1) _state.update { it.copy(message = plural(R.plurals.items_marked_reviewed, ids.size, ids.size)) }
                container.reviews.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                apply(!reviewed)
                _state.update { it.copy(message = str(R.string.mark_failed, e.friendlyMessage())) }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 50
    }
}
