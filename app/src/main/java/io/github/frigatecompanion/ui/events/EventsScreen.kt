package io.github.frigatecompanion.ui.events

import androidx.compose.foundation.layout.WindowInsets
import io.github.frigatecompanion.ui.components.CollapsingHeaderScaffold
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.frigatecompanion.container
import io.github.frigatecompanion.ui.components.DayHeader
import io.github.frigatecompanion.ui.components.EventRow
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.MessageState
import io.github.frigatecompanion.ui.components.formatDay
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.frigatecompanion.ui.components.FilterButton
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.SelectOption

private enum class FilterSheet { CAMERAS, LABELS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(onOpenEvent: (String) -> Unit) {
    val container = LocalContext.current.container
    val vm: EventsViewModel = viewModel { EventsViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var openSheet by remember { mutableStateOf<FilterSheet?>(null) }

    val cameraOptions = cameras.map { SelectOption(it.name, it.displayName, Icons.Filled.Videocam) }
    val labelOptions = cameras.flatMap { it.trackedObjects }
        .distinct()
        .ifEmpty { listOf("person", "car") }
        .map { SelectOption(it, Labels.name(it), Labels.icon(it), Labels.color(it)) }
        .sortedBy { it.label }

    when (openSheet) {
        FilterSheet.CAMERAS -> MultiSelectSheet(
            title = "Câmeras",
            options = cameraOptions,
            selected = state.cameras,
            onDismiss = { openSheet = null },
            onApply = {
                vm.setCameras(it)
                openSheet = null
            },
        )
        FilterSheet.LABELS -> MultiSelectSheet(
            title = "Objetos",
            options = labelOptions,
            selected = state.labels,
            onDismiss = { openSheet = null },
            onApply = {
                vm.setLabels(it)
                openSheet = null
            },
        )
        null -> Unit
    }

    // Carrega mais quando faltam poucos itens para o fim da lista.
    LaunchedEffect(listState) {
        snapshotFlow {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) vm.loadMore() }
    }

    CollapsingHeaderScaffold(
        header = {
            TopAppBar(windowInsets = WindowInsets(0), title = { Text("Eventos", fontWeight = FontWeight.Bold) })
            // Barra de filtros compacta: cada botão abre uma lista com busca e seleção múltipla.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                FilterButton(
                    title = "Câmeras",
                    allLabel = "Todas",
                    options = cameraOptions,
                    selected = state.cameras,
                    onClick = { openSheet = FilterSheet.CAMERAS },
                )
                FilterButton(
                    title = "Objetos",
                    allLabel = "Todos",
                    options = labelOptions,
                    selected = state.labels,
                    onClick = { openSheet = FilterSheet.LABELS },
                )
                if (state.cameras.isNotEmpty() || state.labels.isNotEmpty()) {
                    TextButton(onClick = vm::clearFilters) { Text("Limpar") }
                }
            }
        },
    ) {
            PullToRefreshBox(
                isRefreshing = state.loading,
                onRefresh = vm::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.error != null && state.events.isEmpty() -> MessageState(
                        icon = Icons.Filled.CloudOff,
                        message = state.error.orEmpty(),
                        actionLabel = "Tentar novamente",
                        onAction = vm::refresh,
                    )
                    state.events.isEmpty() && !state.loading -> MessageState(
                        icon = Icons.Filled.EventBusy,
                        message = "Nenhum evento encontrado.",
                    )
                    else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        var lastDay: String? = null
                        state.events.forEach { event ->
                            val day = formatDay(event.startTime)
                            if (day != lastDay) {
                                lastDay = day
                                item(key = "day-$day-${event.id}") { DayHeader(day) }
                            }
                            item(key = event.id) {
                                EventRow(
                                    event = event,
                                    thumbnailUrl = container.api.eventThumbnailUrl(event.id),
                                    onClick = { onOpenEvent(event.id) },
                                )
                            }
                        }
                        if (state.loadingMore) {
                            item(key = "loading-more") {
                                Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                        }
                    }
                }
            }
    }
}
