package io.github.frigatecompanion.ui.search

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.frigatecompanion.AppContainer
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.SearchFilters
import io.github.frigatecompanion.data.ServerFeatures
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchPeriod(@StringRes val label: Int, val seconds: Long?) {
    DAY(R.string.period_day, 86_400),
    WEEK(R.string.period_week, 7 * 86_400),
    MONTH(R.string.period_month, 30 * 86_400),
    ALL(R.string.period_all, null),
}

data class SearchUiState(
    /** Texto digitado (ainda não buscado). */
    val input: String = "",
    /** Texto da última busca feita. */
    val query: String? = null,
    /** Evento de referência da busca por parecidos. */
    val similarTo: FrigateEvent? = null,
    val cameras: Set<String> = emptySet(),
    val labels: Set<String> = emptySet(),
    val plates: Set<String> = emptySet(),
    val subLabels: Set<String> = emptySet(),
    val period: SearchPeriod = SearchPeriod.ALL,
    val results: List<FrigateEvent> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
    val features: ServerFeatures = ServerFeatures(),
    val knownPlates: List<String> = emptyList(),
    val knownSubLabels: List<String> = emptyList(),
    /** Muda a cada busca nova (a tela volta a grade para o topo). */
    val searchId: Int = 0,
) {
    val hasFilters: Boolean
        get() = cameras.isNotEmpty() || labels.isNotEmpty() || plates.isNotEmpty() ||
            subLabels.isNotEmpty() || period != SearchPeriod.ALL

    /** Há uma busca por texto ou por parecidos (sem ela, a grade mostra os eventos mais recentes). */
    val hasSearch: Boolean get() = !query.isNullOrBlank() || similarTo != null
}

class SearchViewModel(private val container: AppContainer) : ViewModel() {
    private val api = container.api
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    val recentSearches: StateFlow<List<String>> = container.settings.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private var job: Job? = null

    init {
        // Sem busca, a tela já abre com os eventos mais recentes.
        run()
        viewModelScope.launch {
            if (container.cameras.state.value.isEmpty()) container.cameras.refresh()
        }
        viewModelScope.launch {
            val features = try {
                api.getServerFeatures()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ServerFeatures()
            }
            val plates = if (features.licensePlates) api.getRecognizedPlates() else emptyList()
            val subLabels = api.getSubLabels()
            _state.update { it.copy(features = features, knownPlates = plates, knownSubLabels = subLabels) }
        }
    }

    fun onInputChange(text: String) = _state.update { it.copy(input = text) }

    fun submit(text: String = _state.value.input) {
        val q = text.trim()
        _state.update { it.copy(input = q, query = q.ifEmpty { null }, similarTo = null) }
        if (q.isNotEmpty()) viewModelScope.launch { container.settings.addRecentSearch(q) }
        run()
    }

    fun findSimilar(event: FrigateEvent) {
        _state.update { it.copy(similarTo = event, query = null, input = "") }
        run()
    }

    /** Abre a busca por parecidos a partir do id (vindo do player de evento). */
    fun findSimilar(eventId: String) {
        if (_state.value.similarTo?.id == eventId) return
        viewModelScope.launch {
            try {
                findSimilar(api.getEvent(eventId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = e.friendlyMessage()) }
            }
        }
    }

    fun clearSearch() {
        job?.cancel()
        _state.update {
            it.copy(input = "", query = null, similarTo = null, results = emptyList(), error = null, loading = false)
        }
        run()
    }

    fun setCameras(v: Set<String>) = updateFilters { it.copy(cameras = v) }
    fun setLabels(v: Set<String>) = updateFilters { it.copy(labels = v) }
    fun setPlates(v: Set<String>) = updateFilters { it.copy(plates = v) }
    fun setSubLabels(v: Set<String>) = updateFilters { it.copy(subLabels = v) }
    fun setPeriod(v: SearchPeriod) = updateFilters { it.copy(period = v) }

    fun clearFilters() = updateFilters {
        it.copy(cameras = emptySet(), labels = emptySet(), plates = emptySet(), subLabels = emptySet(), period = SearchPeriod.ALL)
    }

    private fun updateFilters(change: (SearchUiState) -> SearchUiState) {
        _state.update(change)
        run()
    }

    private fun SearchUiState.filters() = SearchFilters(
        cameras = cameras,
        labels = labels,
        plates = plates,
        subLabels = subLabels,
        after = period.seconds?.let { System.currentTimeMillis() / 1000.0 - it },
    )

    private suspend fun fetch(s: SearchUiState, offset: Int) = api.searchEvents(
        query = s.query,
        similarTo = s.similarTo?.id,
        filters = s.filters(),
        includeDescriptions = s.features.genAi,
        limit = PAGE_SIZE,
        offset = offset,
    ).filter { it.id != s.similarTo?.id } // o evento de referência já aparece no banner

    private fun run() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update {
                it.copy(loading = true, error = null, results = emptyList(), endReached = false, searchId = it.searchId + 1)
            }
            try {
                val list = fetch(_state.value, 0)
                _state.update { it.copy(results = list, loading = false, endReached = list.size < PAGE_SIZE) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.endReached || s.results.isEmpty()) return
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            try {
                val more = fetch(s, s.results.size)
                _state.update {
                    it.copy(
                        results = (it.results + more).distinctBy { e -> e.id },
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

    fun clearRecentSearches() {
        viewModelScope.launch { container.settings.clearRecentSearches() }
    }

    private companion object {
        const val PAGE_SIZE = 30
    }
}
