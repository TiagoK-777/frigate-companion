package io.github.frigatecompanion.ui.search

import androidx.compose.foundation.layout.WindowInsets
import io.github.frigatecompanion.ui.components.CollapsingHeaderScaffold
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import coil.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.FilterButton
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.MessageState
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.SelectOption
import io.github.frigatecompanion.ui.components.formatDateTime
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class SearchSheet { CAMERAS, LABELS, PLATES, SUB_LABELS }

/** Exemplos de busca. O modelo do Frigate (Jina) entende melhor inglês. */
private val EXAMPLES = listOf(
    "Pessoa de camiseta vermelha" to "person wearing a red shirt",
    "Pessoa com mochila" to "person carrying a backpack",
    "Carro branco" to "white car",
    "Caminhonete" to "pickup truck",
    "Cachorro" to "dog",
    "Pessoa à noite" to "person at night",
)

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
    var periodMenu by remember { mutableStateOf(false) }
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
    val plateOptions = state.knownPlates.map { SelectOption(it, it, Icons.Filled.Badge) }
    val subLabelOptions = state.knownSubLabels.map { SelectOption(it, it, Icons.Filled.Label) }

    CollapsingHeaderScaffold(
        header = {
            TopAppBar(windowInsets = WindowInsets(0), title = { Text("Pesquisa", fontWeight = FontWeight.Bold) })
            OutlinedTextField(
                value = state.input,
                onValueChange = vm::onInputChange,
                placeholder = { Text("Descreva o que procura…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.input.isNotEmpty() || state.query != null || state.similarTo != null) {
                        IconButton(onClick = vm::clearSearch) {
                            Icon(Icons.Filled.Close, contentDescription = "Limpar busca")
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )

            // Filtros
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Box {
                    FilterChip(
                        selected = state.period != SearchPeriod.ALL,
                        onClick = { periodMenu = true },
                        label = { Text("Período: ${state.period.label}") },
                    )
                    DropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                        SearchPeriod.entries.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.label) },
                                onClick = {
                                    vm.setPeriod(p)
                                    periodMenu = false
                                },
                            )
                        }
                    }
                }
                FilterButton("Câmeras", "Todas", cameraOptions, state.cameras, { openSheet = SearchSheet.CAMERAS })
                FilterButton("Objetos", "Todos", labelOptions, state.labels, { openSheet = SearchSheet.LABELS })
                if (plateOptions.isNotEmpty()) {
                    FilterButton("Placa", "Todas", plateOptions, state.plates, { openSheet = SearchSheet.PLATES })
                }
                if (subLabelOptions.isNotEmpty()) {
                    FilterButton("Identificado", "Todos", subLabelOptions, state.subLabels, { openSheet = SearchSheet.SUB_LABELS })
                }
                if (state.hasFilters) {
                    TextButton(onClick = vm::clearFilters) { Text("Limpar") }
                }
            }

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
                state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                state.error != null && state.results.isEmpty() -> MessageState(
                    icon = Icons.Filled.SearchOff,
                    message = state.error.orEmpty(),
                )
                !state.isActive -> Suggestions(
                    semanticEnabled = state.features.semanticSearch,
                    recent = recent,
                    onPick = { text ->
                        focus.clearFocus()
                        vm.submit(text)
                    },
                    onClearRecent = vm::clearRecentSearches,
                )
                state.results.isEmpty() -> MessageState(
                    icon = Icons.Filled.SearchOff,
                    message = "Nenhum evento encontrado.",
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
                            onClick = { onOpenEvent(event.id) },
                            onFindSimilar = if (state.features.semanticSearch) ({ vm.findSimilar(event) }) else null,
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

    val sheet = openSheet
    if (sheet != null) {
        val (title, options, selected, apply) = when (sheet) {
            SearchSheet.CAMERAS -> SheetSpec("Câmeras", cameraOptions, state.cameras, vm::setCameras)
            SearchSheet.LABELS -> SheetSpec("Objetos", labelOptions, state.labels, vm::setLabels)
            SearchSheet.PLATES -> SheetSpec("Placas", plateOptions, state.plates, vm::setPlates)
            SearchSheet.SUB_LABELS -> SheetSpec("Identificados", subLabelOptions, state.subLabels, vm::setSubLabels)
        }
        MultiSelectSheet(
            title = title,
            options = options,
            selected = selected,
            onDismiss = { openSheet = null },
            onApply = {
                apply(it)
                openSheet = null
            },
        )
    }
}

private data class SheetSpec(
    val title: String,
    val options: List<SelectOption>,
    val selected: Set<String>,
    val apply: (Set<String>) -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(
    semanticEnabled: Boolean,
    recent: List<String>,
    onPick: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!semanticEnabled) {
            Text(
                "A busca semântica está desligada no Frigate (semantic_search). " +
                    "Ainda dá para pesquisar usando os filtros acima.",
                color = MaterialTheme.colorScheme.error,
            )
            return
        }
        if (recent.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recentes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onClearRecent) { Text("Limpar") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.forEach { q ->
                    AssistChip(
                        onClick = { onPick(q) },
                        label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, Modifier.size(18.dp)) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Text("Experimente", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EXAMPLES.forEach { (label, query) ->
                AssistChip(onClick = { onPick(query) }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Dica: a busca compara o texto com as imagens dos eventos. Descrições em inglês " +
                "costumam funcionar melhor (ex.: \"person with umbrella\"). Toque no ícone de imagem " +
                "em um resultado para achar eventos parecidos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
                Text("Parecidos com", style = MaterialTheme.typography.labelMedium)
                Text(
                    "${Labels.name(event.label)} · ${prettyCameraName(event.camera)}",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            IconButton(onClick = onClear) { Icon(Icons.Filled.Close, contentDescription = "Sair da busca por parecidos") }
        }
    }
}

@Composable
private fun ResultCard(
    event: FrigateEvent,
    thumbnailUrl: String,
    onClick: () -> Unit,
    onFindSimilar: (() -> Unit)?,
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
            if (onFindSimilar != null) {
                IconButton(
                    onClick = onFindSimilar,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(34.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape),
                ) {
                    Icon(Icons.Filled.ImageSearch, contentDescription = "Buscar parecidos", tint = Color.White)
                }
            }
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
