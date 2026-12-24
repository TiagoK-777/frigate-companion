package io.github.frigatecompanion.ui.files

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.frigatecompanion.R
import io.github.frigatecompanion.data.SavedFile
import io.github.frigatecompanion.data.SavedFileType
import io.github.frigatecompanion.data.SavedFiles
import io.github.frigatecompanion.data.byDay
import io.github.frigatecompanion.data.ofType
import io.github.frigatecompanion.ui.components.MessageState
import io.github.frigatecompanion.ui.components.formatDateTime
import io.github.frigatecompanion.ui.components.formatDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Fotos e vídeos que o app salvou no celular: ver, compartilhar e apagar.
 * [openId] = abre direto nesse arquivo (atalho "Ver" de quando a foto é salva); voltar sai da tela.
 */
@Composable
fun SavedFilesScreen(openId: Long?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState()
    var files by remember { mutableStateOf<List<SavedFile>?>(null) }
    var type by rememberSaveable { mutableStateOf(SavedFileType.ALL) }
    var viewingId by rememberSaveable { mutableStateOf(openId) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var toDelete by remember { mutableStateOf<List<SavedFile>?>(null) }

    // Relê ao voltar para o app: a galeria pode ter apagado alguma coisa.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch { files = SavedFiles.list(context) }
        onPauseOrDispose { job.cancel() }
    }

    val all = files
    val viewing = all?.firstOrNull { it.id == viewingId }
    val closeViewer = { if (viewingId == openId) onBack() else viewingId = null }

    if (all == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    } else if (viewing != null) {
        BackHandler(onBack = closeViewer)
        SavedFileViewer(viewing, onBack = closeViewer, onDelete = { toDelete = listOf(viewing) })
    } else {
        FileGrid(
            files = all,
            type = type,
            onTypeChange = { type = it; selectedIds = emptySet() },
            // Só conta o que ainda existe: pode ter sido apagado pela galeria.
            selected = all.filter { it.id in selectedIds },
            onSelectedChange = { selectedIds = it },
            onOpen = { viewingId = it.id },
            onDelete = { toDelete = it },
            onBack = onBack,
            state = gridState,
            snackbar = snackbar,
        )
    }

    toDelete?.let { targets ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(pluralStringResource(R.plurals.files_delete_title, targets.size, targets.size)) },
            text = { Text(stringResource(R.string.files_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        toDelete = null
                        scope.launch {
                            val failed = SavedFiles.delete(context, targets)
                            val wasViewing = viewing != null
                            files = SavedFiles.list(context)
                            selectedIds = emptySet()
                            if (wasViewing && failed == 0) closeViewer()
                            if (failed > 0) {
                                snackbar.showSnackbar(context.resources.getQuantityString(R.plurals.files_delete_failed, failed, failed))
                            }
                        }
                    },
                ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileGrid(
    files: List<SavedFile>,
    type: SavedFileType,
    onTypeChange: (SavedFileType) -> Unit,
    selected: List<SavedFile>,
    onSelectedChange: (Set<Long>) -> Unit,
    onOpen: (SavedFile) -> Unit,
    onDelete: (List<SavedFile>) -> Unit,
    onBack: () -> Unit,
    state: LazyGridState,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val visible = remember(files, type) { files.ofType(type) }
    val days = remember(visible) { visible.byDay() }
    val selectedIds = remember(selected) { selected.map { it.id }.toSet() }
    val selecting = selected.isNotEmpty()
    BackHandler(enabled = selecting) { onSelectedChange(emptySet()) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (selecting) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { onSelectedChange(emptySet()) }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.files_clear_selection))
                        }
                    },
                    title = { Text(pluralStringResource(R.plurals.selected_count, selected.size, selected.size)) },
                    actions = {
                        IconButton(onClick = { onSelectedChange(visible.map { it.id }.toSet()) }) {
                            Icon(Icons.Filled.SelectAll, contentDescription = stringResource(R.string.files_select_all))
                        }
                        IconButton(onClick = { shareFiles(context, selected) }) {
                            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share))
                        }
                        IconButton(onClick = { onDelete(selected) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    },
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    title = { Text(stringResource(R.string.settings_files)) },
                )
            }
        },
    ) { padding ->
        val top = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
        if (files.isEmpty()) {
            MessageState(Icons.Filled.PermMedia, stringResource(R.string.files_empty), top)
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            state = state,
            modifier = top,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SavedFileType.entries.forEach { option ->
                            FilterChip(
                                selected = option == type,
                                onClick = { onTypeChange(option) },
                                label = {
                                    Text(
                                        stringResource(
                                            when (option) {
                                                SavedFileType.ALL -> R.string.period_all
                                                SavedFileType.PHOTOS -> R.string.files_photos
                                                SavedFileType.VIDEOS -> R.string.files_videos
                                            },
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    Text(
                        filesSummary(visible),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
            days.forEach { (day, dayFiles) ->
                item(key = "day-$day", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        formatDay(dayFiles.first().savedAt.toDouble()),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                items(dayFiles, key = { it.id }) { file ->
                    FileTile(
                        file = file,
                        isSelected = file.id in selectedIds,
                        onClick = {
                            if (selecting) onSelectedChange(selectedIds.toggle(file.id)) else onOpen(file)
                        },
                        onLongClick = { onSelectedChange(selectedIds.toggle(file.id)) },
                    )
                }
            }
        }
    }
}

private fun Set<Long>.toggle(id: Long) = if (id in this) this - id else this + id

/** "12 arquivos · 230 MB". */
@Composable
fun filesSummary(files: List<SavedFile>): String = stringResource(
    R.string.files_summary,
    pluralStringResource(R.plurals.files_count, files.size, files.size),
    Formatter.formatShortFileSize(LocalContext.current, files.sumOf { it.sizeBytes }),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileTile(file: SavedFile, isSelected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val description = stringResource(
        if (file.isVideo) R.string.files_video_at else R.string.files_photo_at,
        formatDateTime(file.savedAt.toDouble()),
    )
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.files_select),
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = description
                selected = isSelected
            },
    ) {
        thumbnail(file)?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isSelected) 10.dp else 0.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        }
        if (file.isVideo) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                if (file.durationMs > 0) {
                    Text(
                        DateUtils.formatElapsedTime(file.durationMs / 1000),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }
        if (isSelected) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.extraLarge),
            )
        }
    }
}

// Poucas por vez: extrair o quadro de um vídeo ocupa o decodificador.
@OptIn(ExperimentalCoroutinesApi::class)
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(3)

/** Miniatura feita (e guardada) pelo próprio Android; null enquanto carrega ou se o arquivo não abre. */
@Composable
private fun thumbnail(file: SavedFile): ImageBitmap? {
    val context = LocalContext.current
    var image by remember(file.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.id) { image = loadThumbnail(context, file) }
    return image
}

private suspend fun loadThumbnail(context: Context, file: SavedFile): ImageBitmap? = withContext(thumbnailDispatcher) {
    try {
        file.uri?.let { context.contentResolver.loadThumbnail(it, Size(320, 320), null).asImageBitmap() }
    } catch (e: IOException) {
        null
    }
}
