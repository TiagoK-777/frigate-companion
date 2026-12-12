package io.github.frigatecompanion.ui.review

import androidx.annotation.StringRes
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.ReviewSegment
import io.github.frigatecompanion.data.Severity
import io.github.frigatecompanion.ui.components.CollapsingHeaderScaffold
import io.github.frigatecompanion.ui.components.DayHeader
import io.github.frigatecompanion.ui.components.FilterButton
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.MessageState
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.ReviewRow
import io.github.frigatecompanion.ui.components.SelectOption
import io.github.frigatecompanion.ui.components.formatDay
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class FilterSheet { CAMERAS, LABELS }

/**
 * Aba Revisão: alertas e detecções do Frigate, por padrão só os ainda não revistos.
 * Abrir um item marca como revisto. Sem objeto rastreado (ex.: só áudio) abre a reprodução.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(onOpenEvent: (String) -> Unit, onOpenPlayback: (String) -> Unit) {
    val container = LocalContext.current.container
    val vm: ReviewViewModel = viewModel { ReviewViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val summary by container.reviews.summary.collectAsStateWithLifecycle()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    var openSheet by remember { mutableStateOf<FilterSheet?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }
    // Ao trocar de gravidade ou filtro a lista volta ao topo.
    LaunchedEffect(state.severity, state.onlyUnreviewed, state.cameras, state.labels) {
        listState.scrollToItem(0)
    }

    val cameraOptions = cameras.map { SelectOption(it.name, it.displayName, Icons.Filled.Videocam) }
    val labelOptions = cameras.flatMap { it.trackedObjects }
        .distinct()
        .ifEmpty { listOf("person", "car") }
        .map { SelectOption(it, Labels.name(it), Labels.icon(it), Labels.color(it)) }
        .sortedBy { it.label }

    when (openSheet) {
        FilterSheet.CAMERAS -> MultiSelectSheet(
            title = stringResource(R.string.filter_cameras),
            options = cameraOptions,
            selected = state.cameras,
            onDismiss = { openSheet = null },
            onApply = {
                vm.setCameras(it)
                openSheet = null
            },
        )
        FilterSheet.LABELS -> MultiSelectSheet(
            title = stringResource(R.string.filter_objects),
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

    fun open(item: ReviewSegment) {
        vm.opened(item)
        val eventId = item.detections.firstOrNull()
        if (eventId != null) onOpenEvent(eventId) else onOpenPlayback(item.camera)
    }

    CollapsingHeaderScaffold(
        header = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = { Text(stringResource(R.string.tab_review)) },
                actions = {
                    IconButton(onClick = vm::markAllReviewed, enabled = state.unreviewedLoaded.isNotEmpty()) {
                        Icon(Icons.Filled.DoneAll, contentDescription = stringResource(R.string.mark_all_reviewed))
                    }
                },
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Severity.entries.forEachIndexed { index, severity ->
                    SegmentedButton(
                        selected = state.severity == severity,
                        onClick = { vm.setSeverity(severity) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = Severity.entries.size),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(severity.label))
                            // Não revistos nas últimas 24 h, como no Frigate.
                            val count = summary?.unreviewed(severity) ?: 0
                            if (count > 0) {
                                Spacer(Modifier.width(8.dp))
                                Badge { Text(if (count > 99) "99+" else count.toString()) }
                            }
                        }
                    }
                }
            }
            // Filtros compactos: cada botão abre uma lista com busca e seleção múltipla.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                FilterChip(
                    selected = state.onlyUnreviewed,
                    onClick = { vm.setOnlyUnreviewed(!state.onlyUnreviewed) },
                    label = { Text(stringResource(R.string.filter_unreviewed)) },
                    leadingIcon = if (state.onlyUnreviewed) {
                        { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
                FilterButton(
                    title = stringResource(R.string.filter_cameras),
                    allLabel = stringResource(R.string.all_cameras),
                    options = cameraOptions,
                    selected = state.cameras,
                    onClick = { openSheet = FilterSheet.CAMERAS },
                )
                FilterButton(
                    title = stringResource(R.string.filter_objects),
                    allLabel = stringResource(R.string.all_objects),
                    options = labelOptions,
                    selected = state.labels,
                    onClick = { openSheet = FilterSheet.LABELS },
                )
                if (state.cameras.isNotEmpty() || state.labels.isNotEmpty()) {
                    TextButton(onClick = vm::clearFilters) { Text(stringResource(R.string.clear)) }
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
                state.error != null && state.items.isEmpty() -> MessageState(
                    icon = Icons.Filled.CloudOff,
                    message = state.error.orEmpty(),
                    actionLabel = stringResource(R.string.retry),
                    onAction = vm::refresh,
                )
                state.items.isEmpty() && !state.loading -> MessageState(
                    icon = Icons.Filled.TaskAlt,
                    message = when {
                        !state.onlyUnreviewed -> stringResource(R.string.review_empty)
                        state.severity == Severity.ALERT -> stringResource(R.string.review_no_alerts)
                        else -> stringResource(R.string.review_no_detections)
                    },
                    actionLabel = if (state.onlyUnreviewed) stringResource(R.string.review_show_reviewed) else null,
                    onAction = if (state.onlyUnreviewed) ({ vm.setOnlyUnreviewed(false) }) else null,
                )
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    var lastDay: String? = null
                    state.items.forEach { item ->
                        val day = formatDay(item.startTime)
                        if (day != lastDay) {
                            lastDay = day
                            item(key = "day-$day-${item.id}") { DayHeader(day) }
                        }
                        item(key = item.id) {
                            ReviewRow(
                                item = item,
                                thumbnailUrl = item.thumbPath?.let(container.api::reviewThumbnailUrl),
                                onClick = { open(item) },
                                onToggleReviewed = { vm.toggleReviewed(item) },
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
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}
