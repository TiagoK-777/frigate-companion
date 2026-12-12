package io.github.frigatecompanion.ui.cameras

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.Camera
import kotlinx.coroutines.launch

/**
 * Ordem das câmeras no início (e, por consequência, na grade ao vivo e nas outras listas).
 * Arrasta-se pela alça à direita; o leitor de tela tem as ações "mover para cima/baixo".
 * A ordem fica só no celular e é salva ao soltar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraOrderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val items = remember { mutableStateListOf<Camera>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()

    // Acompanha a lista salva, exceto no meio de um arrasto.
    LaunchedEffect(cameras) {
        if (dragging == null) {
            items.clear()
            items.addAll(cameras)
        }
    }
    LaunchedEffect(Unit) { if (cameras.isEmpty()) container.cameras.refresh() }

    fun save() {
        val names = items.map { it.name }
        scope.launch { container.settings.setCameraOrder(names) }
    }

    fun move(from: Int, to: Int) {
        if (from == to || to !in items.indices) return
        items.add(to, items.removeAt(from))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(R.string.camera_order_title)) },
                actions = {
                    IconButton(onClick = { scope.launch { container.settings.setCameraOrder(emptyList()) } }) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.camera_order_reset))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            item(key = "hint") {
                Text(
                    stringResource(R.string.camera_order_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            itemsIndexed(items, key = { _, camera -> camera.name }) { index, camera ->
                val isDragging = camera.name == dragging
                val moveUp = stringResource(R.string.camera_move_up)
                val moveDown = stringResource(R.string.camera_move_down)
                // A URL leva um parâmetro anti-cache que muda a cada chamada: gera uma vez só por câmera,
                // senão a miniatura recarregaria (e piscaria) a cada passo do arrasto.
                val thumbnail = remember(camera.name) { container.api.latestImageUrl(camera.name, height = 120) }
                ListItem(
                    headlineContent = { Text(camera.displayName) },
                    supportingContent = if (!camera.enabled) {
                        { Text(stringResource(R.string.camera_disabled)) }
                    } else {
                        null
                    },
                    leadingContent = {
                        AsyncImage(
                            model = thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(80.dp)
                                .aspectRatio(16f / 9f)
                                .clip(MaterialTheme.shapes.small),
                        )
                    },
                    trailingContent = {
                        Icon(
                            Icons.Filled.DragHandle,
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .padding(12.dp)
                                .pointerInput(camera.name) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragging = camera.name
                                            dragOffset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                            // Passou da metade do vizinho: troca de lugar com ele. A posição
                                            // do item na lista muda, então o deslocamento desconta essa altura.
                                            val from = items.indexOfFirst { it.name == camera.name }
                                            val visible = listState.layoutInfo.visibleItemsInfo
                                            val next = visible.firstOrNull { it.key == items.getOrNull(from + 1)?.name }
                                            val previous = visible.firstOrNull { it.key == items.getOrNull(from - 1)?.name }
                                            if (next != null && dragOffset > next.size / 2f) {
                                                move(from, from + 1)
                                                dragOffset -= next.size
                                            } else if (previous != null && dragOffset < -previous.size / 2f) {
                                                move(from, from - 1)
                                                dragOffset += previous.size
                                            }
                                        },
                                        onDragEnd = {
                                            dragging = null
                                            dragOffset = 0f
                                            save()
                                        },
                                        onDragCancel = {
                                            dragging = null
                                            dragOffset = 0f
                                            save()
                                        },
                                    )
                                },
                        )
                    },
                    tonalElevation = if (isDragging) 6.dp else 0.dp,
                    shadowElevation = if (isDragging) 6.dp else 0.dp,
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                        .then(if (isDragging) Modifier else Modifier.animateItem())
                        .semantics {
                            customActions = buildList {
                                if (index > 0) {
                                    add(CustomAccessibilityAction(moveUp) { move(index, index - 1); save(); true })
                                }
                                if (index < items.lastIndex) {
                                    add(CustomAccessibilityAction(moveDown) { move(index, index + 1); save(); true })
                                }
                            }
                        },
                )
            }
        }
    }
}
