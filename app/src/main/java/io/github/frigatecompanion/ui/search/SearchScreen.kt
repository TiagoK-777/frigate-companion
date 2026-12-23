package io.github.frigatecompanion.ui.search

import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.frigatecompanion.data.SearchFilters
import io.github.frigatecompanion.data.SearchPeriod
import io.github.frigatecompanion.data.SearchSort
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.filled.History
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import io.github.frigatecompanion.ui.components.CollapsingHeaderScaffold
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.MessageState
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.SelectOption
import io.github.frigatecompanion.ui.components.formatDateTime
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class SearchSheet { CAMERAS, LABELS, MORE }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    similarToEventId: String?,
    onOpenEvent: (String) -> Unit,
) {
    val container = LocalContext.current.container
    val vm: SearchViewModel = viewModel { SearchViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    var openSheet by remember { mutableStateOf<SearchSheet?>(null) }
    // Com o campo em foco, as buscas recentes tomam o lugar da grade (se houver alguma).
    var fieldFocused by remember { mutableStateOf(false) }
    BackHandler(enabled = fieldFocused) { focus.clearFocus() }
    val gridState = rememberLazyGridState()

    LaunchedEffect(similarToEventId) { similarToEventId?.let(vm::findSimilar) }
    LaunchedEffect(state.searchId) { gridState.scrollToItem(0) }

    // Rolagem infinita
    LaunchedEffect(gridState) {
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= gridState.layoutInfo.totalItemsCount - 6
        }.distinctUntilChanged().collect { if (it) vm.loadMore() }
    }

    val cameraOptions = cameras.map { SelectOption(it.name, it.displayName, Icons.Filled.Videocam) }
    val labelOptions = cameras.flatMap { it.trackedObjects }.distinct()
        .map { SelectOption(it, Labels.name(it), Labels.icon(it), Labels.color(it)) }
        .sortedBy { it.label }
    // Com câmeras escolhidas, só as zonas delas.
    val zones = cameras.filter { state.filters.cameras.isEmpty() || it.name in state.filters.cameras }
        .flatMap { it.zones }.distinct().sorted()

    CollapsingHeaderScaffold(
        header = {
            TopAppBar(windowInsets = WindowInsets(0), title = { Text(stringResource(R.string.tab_search)) })
            OutlinedTextField(
                value = state.input,
                onValueChange = vm::onInputChange,
                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.input.isNotEmpty() || state.hasSearch) {
                        IconButton(onClick = vm::clearSearch) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focus.clearFocus()
                    vm.submit()
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .onFocusChanged { fieldFocused = it.isFocused },
            )

            // Os dois filtros principais e a folha com os demais.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                FilterMenuChip(stringResource(R.string.filter_cameras), Icons.Filled.Videocam, state.filters.cameras.isNotEmpty()) {
                    openSheet = SearchSheet.CAMERAS
                }
                FilterMenuChip(stringResource(R.string.filter_objects), Icons.Filled.Category, state.filters.labels.isNotEmpty()) {
                    openSheet = SearchSheet.LABELS
                }
                FilterMenuChip(stringResource(R.string.more_filters), Icons.Filled.Tune, state.filters.hasMore) {
                    openSheet = SearchSheet.MORE
                }
            }
            ActiveFilters(state, cameraOptions, labelOptions, vm::setFilters)

            state.similarTo?.let { ref ->
                SimilarBanner(
                    event = ref,
                    thumbnailUrl = container.api.eventThumbnailUrl(ref.id),
                    onClear = vm::clearSearch,
                )
            }
        },
    ) {
            when {
                fieldFocused && recent.isNotEmpty() -> RecentSearches(
                    recent = recent,
                    onPick = { text ->
                        focus.clearFocus()
                        vm.submit(text)
                    },
                    onClear = vm::clearRecentSearches,
                )
                state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                state.error != null && state.results.isEmpty() -> MessageState(
                    icon = Icons.Filled.SearchOff,
                    message = state.error.orEmpty(),
                )
                state.results.isEmpty() -> MessageState(
                    icon = Icons.Filled.SearchOff,
                    message = stringResource(R.string.no_events_found),
                )
                else -> LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.results, key = { it.id }) { event ->
                        ResultCard(
                            event = event,
                            thumbnailUrl = container.api.eventThumbnailUrl(event.id),
                            // Os detalhes do evento têm o botão "Buscar parecidos".
                            onClick = { onOpenEvent(event.id) },
                        )
                    }
                    if (state.loadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
    }

    when (openSheet) {
        SearchSheet.CAMERAS -> MultiSelectSheet(
            title = stringResource(R.string.filter_cameras),
            options = cameraOptions,
            selected = state.filters.cameras,
            onDismiss = { openSheet = null },
            onApply = {
                vm.setFilters(state.filters.copy(cameras = it))
                openSheet = null
            },
        )
        SearchSheet.LABELS -> MultiSelectSheet(
            title = stringResource(R.string.filter_objects),
            options = labelOptions,
            selected = state.filters.labels,
            onDismiss = { openSheet = null },
            onApply = {
                vm.setFilters(state.filters.copy(labels = it))
                openSheet = null
            },
        )
        SearchSheet.MORE -> SearchFiltersSheet(
            state = state,
            zones = zones,
            onDismiss = { openSheet = null },
            onApply = {
                vm.setFilters(it)
                openSheet = null
            },
        )
        null -> Unit
    }
}

@Composable
private fun FilterMenuChip(text: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) },
    )
}

/**
 * O que está filtrando agora, um chip por filtro, quebrando linha em vez de rolar para o lado.
 * Tocar no chip remove aquele filtro.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveFilters(
    state: SearchUiState,
    cameraOptions: List<SelectOption>,
    labelOptions: List<SelectOption>,
    onChange: (SearchFilters) -> Unit,
) {
    val f = state.filters
    val yes = stringResource(R.string.yes)
    val no = stringResource(R.string.no)
    val active = buildList<Pair<String, SearchFilters>> {
        selectedNames(cameraOptions, f.cameras)?.let { add(it to f.copy(cameras = emptySet())) }
        selectedNames(labelOptions, f.labels)?.let { add(it to f.copy(labels = emptySet())) }
        if (f.dates != null) {
            add(formatDates(f.dates) to f.copy(dates = null))
        } else if (f.period != SearchPeriod.ALL) {
            add(stringResource(R.string.search_period, stringResource(f.period.label)) to f.copy(period = SearchPeriod.ALL))
        }
        f.time?.let { add(formatTimes(it) to f.copy(time = null)) }
        if (f.zones.isNotEmpty()) {
            add(f.zones.map(::prettyCameraName).sorted().joinToString(", ") to f.copy(zones = emptySet()))
        }
        selectedNames(emptyList(), f.subLabels)?.let { add(it to f.copy(subLabels = emptySet())) }
        selectedNames(emptyList(), f.plates)?.let { add(it to f.copy(plates = emptySet())) }
        selectedNames(emptyList(), f.attributes)?.let { add(it to f.copy(attributes = emptySet())) }
        if (f.score != SearchFilters.SCORE_RANGE) {
            add(stringResource(R.string.label_value, stringResource(R.string.score), formatScoreRange(f.score)) to f.copy(score = SearchFilters.SCORE_RANGE))
        }
        if (f.speed != SearchFilters.SPEED_RANGE) {
            add(formatSpeedRange(f.speed, state.features.imperialUnits) to f.copy(speed = SearchFilters.SPEED_RANGE))
        }
        f.hasSnapshot?.let { add(stringResource(R.string.label_value, stringResource(R.string.has_snapshot), if (it) yes else no) to f.copy(hasSnapshot = null)) }
        f.hasClip?.let { add(stringResource(R.string.label_value, stringResource(R.string.has_clip), if (it) yes else no) to f.copy(hasClip = null)) }
        f.submitted?.let { add(stringResource(R.string.label_value, stringResource(R.string.submitted_to_plus), if (it) yes else no) to f.copy(submitted = null)) }
        if (state.effectiveSort(f.sort) != SearchSort.DEFAULT) add(state.sortLabel(f.sort) to f.copy(sort = SearchSort.DEFAULT))
    }
    if (active.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        active.forEach { (text, without) ->
            InputChip(
                selected = true,
                onClick = { onChange(without) },
                label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp)) },
                trailingIcon = {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.remove_filter),
                        modifier = Modifier.size(InputChipDefaults.IconSize),
                    )
                },
            )
        }
        if (active.size > 1) {
            TextButton(onClick = { onChange(SearchFilters()) }) { Text(stringResource(R.string.clear)) }
        }
    }
}

/** Buscas recentes: toque repete a busca. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(
    recent: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.recent_searches), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onClear) { Text(stringResource(R.string.clear)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            recent.forEach { q ->
                AssistChip(
                    onClick = { onPick(q) },
                    label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
                )
            }
        }
    }
}

@Composable
private fun SimilarBanner(event: FrigateEvent, thumbnailUrl: String, onClear: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 72.dp, height = 44.dp).clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.similar_to), style = MaterialTheme.typography.labelMedium)
                Text(
                    "${Labels.name(event.label)} · ${prettyCameraName(event.camera)}",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            IconButton(onClick = onClear) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.exit_similar_search)) }
        }
    }
}

@Composable
private fun ResultCard(
    event: FrigateEvent,
    thumbnailUrl: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f)) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Icon(
                Labels.icon(event.label),
                contentDescription = Labels.name(event.label),
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Labels.color(event.label).copy(alpha = 0.85f))
                    .padding(4.dp)
                    .size(14.dp),
            )
            (event.licensePlate ?: event.subLabel)?.let { tag ->
                Text(
                    tag,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                prettyCameraName(event.camera),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatDateTime(event.startTime),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
