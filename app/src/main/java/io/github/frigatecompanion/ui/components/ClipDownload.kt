package io.github.frigatecompanion.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.DownloadState
import kotlin.math.roundToInt

/** Escolha do formato do download: recodificado (compatível) ou o arquivo original. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadClipSheet(
    onDismiss: () -> Unit,
    onChoose: (reencode: Boolean) -> Unit,
    title: String = "Baixar clipe",
    header: (@Composable ColumnScope.() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            header?.invoke(this)
            DownloadOption(
                icon = Icons.Outlined.AutoFixHigh,
                title = "Compatível (recomendado)",
                description = "Codifica o vídeo de novo em H.264. Corrige quadros corrompidos e saltos " +
                    "de tempo, para tocar em qualquer app, como o WhatsApp. Demora um pouco mais.",
                onClick = { onChoose(true) },
            )
            DownloadOption(
                icon = Icons.Outlined.FileDownload,
                title = "Original",
                description = "O arquivo exatamente como está no Frigate. Mais rápido, mas pode travar " +
                    "em alguns players se a câmera tiver falhado na gravação.",
                onClick = { onChoose(false) },
            )
        }
    }
}

@Composable
private fun DownloadOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

/** Barra de progresso do download em andamento (some quando não há nenhum). */
@Composable
fun DownloadProgress(modifier: Modifier = Modifier) {
    val downloader = LocalContext.current.container.downloads
    val state by downloader.state.collectAsStateWithLifecycle()
    val running = state as? DownloadState.Running ?: return
    val label = when (running.phase) {
        DownloadState.Phase.DOWNLOADING -> "Baixando do Frigate"
        DownloadState.Phase.REENCODING -> "Recodificando"
        DownloadState.Phase.SAVING -> "Salvando"
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                running.progress?.let { "$label… ${(it * 100).roundToInt()}%" } ?: "$label…",
                style = MaterialTheme.typography.labelLarge,
            )
            val progress = running.progress
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        IconButton(onClick = downloader::cancel) {
            Icon(Icons.Filled.Close, contentDescription = "Cancelar download")
        }
    }
}

/** Mostra o resultado do download num snackbar, com atalho para compartilhar o vídeo. */
@Composable
fun DownloadResultEffect(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val downloader = context.container.downloads
    val state by downloader.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        when (val s = state) {
            is DownloadState.Done -> {
                downloader.consume()
                val message = when {
                    s.reencodeFailed -> "Não deu para recodificar; o original foi salvo em Filmes"
                    else -> "Vídeo salvo em Filmes/Frigate Companion"
                }
                val result = snackbar.showSnackbar(message, actionLabel = "Compartilhar", duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) shareVideo(context, s.uri)
            }
            is DownloadState.Failed -> {
                downloader.consume()
                snackbar.showSnackbar("Falha no download: ${s.message}", duration = SnackbarDuration.Long)
            }
            else -> Unit
        }
    }
}

private fun shareVideo(context: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("video/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(
        Intent.createChooser(send, "Compartilhar vídeo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
