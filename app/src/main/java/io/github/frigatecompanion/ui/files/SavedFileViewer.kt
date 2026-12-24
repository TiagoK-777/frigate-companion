package io.github.frigatecompanion.ui.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.size.Size
import io.github.frigatecompanion.R
import io.github.frigatecompanion.data.SavedFile
import io.github.frigatecompanion.data.SavedFiles
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.VideoSource
import io.github.frigatecompanion.ui.components.formatDateTime
import io.github.frigatecompanion.ui.components.rememberZoomState
import io.github.frigatecompanion.ui.components.zoomGestures
import io.github.frigatecompanion.ui.components.zoomed

/** Um arquivo salvo em tela inteira: foto com zoom ou vídeo com os controles do player. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavedFileViewer(file: SavedFile, onBack: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val zoom = rememberZoomState()
    var menuOpen by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = {
                    Text(formatDateTime(file.savedAt.toDouble()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    IconButton(onClick = { shareFiles(context, listOf(file)) }) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.files_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.files_details)) },
                                onClick = { menuOpen = false; showDetails = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.files_open_with)) },
                                onClick = { menuOpen = false; openWithOtherApp(context, file) },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .background(Color.Black)
                .navigationBarsPadding(),
        ) {
            val uri = file.uri ?: return@Box
            if (file.isVideo) {
                VideoPlayer(
                    source = remember(uri) { VideoSource.Local(uri) },
                    useController = true,
                    zoom = zoom,
                    modifier = Modifier.fillMaxSize().zoomGestures(zoom),
                )
            } else {
                AsyncImage(
                    // Tamanho original: ao ampliar, os detalhes aparecem.
                    model = remember(uri) {
                        ImageRequest.Builder(context).data(uri).size(Size.ORIGINAL).allowRgb565(true).build()
                    },
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().clipToBounds().zoomGestures(zoom).zoomed(zoom),
                )
            }
        }
    }

    if (showDetails) DetailsDialog(file, onDismiss = { showDetails = false })
}

@Composable
private fun DetailsDialog(file: SavedFile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val rows = buildList {
        add(R.string.files_detail_name to file.name)
        add(R.string.files_detail_date to formatDateTime(file.savedAt.toDouble()))
        add(R.string.files_detail_size to Formatter.formatFileSize(context, file.sizeBytes))
        if (file.durationMs > 0) add(R.string.files_detail_duration to DateUtils.formatElapsedTime(file.durationMs / 1000))
        if (file.width > 0 && file.height > 0) add(R.string.files_detail_resolution to "${file.width} × ${file.height}")
        add(R.string.files_detail_folder to if (file.isVideo) SavedFiles.VIDEOS_PATH else SavedFiles.PHOTOS_PATH)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_details)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { (label, value) ->
                    Column {
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}

internal fun shareFiles(context: Context, files: List<SavedFile>) {
    val uris = files.mapNotNull { it.uri }
    if (uris.isEmpty()) return
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
    }
    send.type = when {
        files.size == 1 -> files.first().mimeType
        files.all { it.isVideo } -> "video/*"
        files.none { it.isVideo } -> "image/*"
        else -> "*/*"
    }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share)))
}

private fun openWithOtherApp(context: Context, file: SavedFile) {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, file.mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.files_no_app), Toast.LENGTH_SHORT).show()
    }
}
