package io.github.frigatecompanion.ui.player

import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.DownloadState
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.DownloadClipSheet
import io.github.frigatecompanion.ui.components.DownloadProgress
import io.github.frigatecompanion.ui.components.DownloadResultEffect
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.VideoSource
import io.github.frigatecompanion.ui.components.rememberZoomState
import io.github.frigatecompanion.ui.components.zoomGestures
import io.github.frigatecompanion.ui.components.formatDateTime
import io.github.frigatecompanion.ui.components.formatDuration
import io.github.frigatecompanion.ui.components.formatScore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventPlayerScreen(
    eventId: String,
    onBack: () -> Unit,
    onFindSimilar: (String) -> Unit,
) {
    val api = LocalContext.current.container.api
    var result by remember(eventId) { mutableStateOf<Result<FrigateEvent>?>(null) }
    LaunchedEffect(eventId) {
        result = try {
            Result.success(api.getEvent(eventId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val event = result?.getOrNull()
    // "Buscar parecidos" só aparece se a busca semântica estiver ligada no Frigate.
    var semanticSearch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        semanticSearch = try {
            api.getServerFeatures().semanticSearch
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    val snackbar = remember { SnackbarHostState() }
    DownloadResultEffect(snackbar)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(event?.let { Labels.name(it.label) } ?: stringResource(R.string.event)) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                // Só o topo: o conteúdo rola por trás da barra do sistema e o espaço dela
                // fica no fim (navigationBarsPadding dentro da rolagem).
                .padding(top = padding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            when {
                result == null -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), Alignment.Center) {
                    CircularProgressIndicator()
                }
                event == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        result?.exceptionOrNull()?.friendlyMessage() ?: stringResource(R.string.event_open_failed),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> EventDetails(
                    event = event,
                    onFindSimilar = if (semanticSearch) ({ onFindSimilar(event.id) }) else null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventDetails(event: FrigateEvent, onFindSimilar: (() -> Unit)?) {
    val container = LocalContext.current.container
    val api = container.api
    // Proporção real da câmera (evita faixas pretas em câmeras 4:3).
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val aspect = cameras.firstOrNull { it.name == event.camera }?.aspectRatio ?: (16f / 9f)

    // Mídia principal: o clipe, ou a imagem quando não houver gravação.
    if (event.hasClip) {
        val zoom = rememberZoomState()
        VideoPlayer(
            source = VideoSource.Http(api.eventClipUrl(event.id)),
            useController = true,
            zoom = zoom,
            modifier = Modifier.fillMaxWidth().aspectRatio(aspect).zoomGestures(zoom).background(Color.Black),
        )
    } else if (event.hasSnapshot) {
        AsyncImage(
            model = api.eventSnapshotUrl(event.id),
            contentDescription = stringResource(R.string.event_image),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // Resumo: o que foi detectado, onde e quando.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Labels.color(event.label).copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Labels.icon(event.label), contentDescription = null, tint = Labels.color(event.label))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                event.subLabel ?: event.licensePlate ?: Labels.name(event.label),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "${prettyCameraName(event.camera)} · ${formatDateTime(event.startTime)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // Ações do evento
    val downloads = container.downloads
    val downloadState by downloads.state.collectAsStateWithLifecycle()
    var showDownload by remember { mutableStateOf(false) }
    if (event.hasClip || onFindSimilar != null) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            if (event.hasClip) {
                FilledTonalButton(
                    onClick = { showDownload = true },
                    enabled = downloadState !is DownloadState.Running,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.download_clip))
                }
            }
            if (onFindSimilar != null) {
                FilledTonalButton(
                    onClick = onFindSimilar,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                ) {
                    Icon(Icons.Filled.ImageSearch, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.find_similar))
                }
            }
        }
    }
    DownloadProgress(Modifier.padding(bottom = 8.dp))
    if (showDownload) {
        DownloadClipSheet(
            onDismiss = { showDownload = false },
            onChoose = { reencode ->
                showDownload = false
                downloads.start(
                    url = api.eventClipUrl(event.id),
                    fileName = "${event.camera}_${event.label}_${event.startTime.toLong()}.mp4",
                    reencode = reencode,
                )
            },
        )
    }

    // Zonas como chips (informação curta e repetível).
    if (event.zones.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            event.zones.forEach { zone ->
                SuggestionChip(
                    onClick = {},
                    enabled = false,
                    label = { Text(prettyCameraName(zone)) },
                    icon = { Icon(Icons.Outlined.Place, contentDescription = null, Modifier.size(SuggestionChipDefaults.IconSize)) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        disabledLabelColor = MaterialTheme.colorScheme.onSurface,
                        disabledIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    border = SuggestionChipDefaults.suggestionChipBorder(
                        enabled = false,
                        disabledBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
            }
        }
    }

    SectionHeader(stringResource(R.string.details))
    DetailItem(Icons.Outlined.Videocam, stringResource(R.string.camera), prettyCameraName(event.camera))
    DetailItem(Icons.Outlined.Schedule, stringResource(R.string.start), formatDateTime(event.startTime))
    DetailItem(Icons.Outlined.Timer, stringResource(R.string.duration), formatDuration(event.startTime, event.endTime))
    DetailItem(Labels.icon(event.label), stringResource(R.string.object_label), Labels.name(event.label))
    event.subLabel?.let { DetailItem(Icons.Outlined.Face, stringResource(R.string.identified_as), it) }
    event.licensePlate?.let { DetailItem(Icons.Outlined.Badge, stringResource(R.string.label_license_plate), it) }
    formatScore(event.score)?.let { DetailItem(Icons.Outlined.Verified, stringResource(R.string.confidence), it) }

    if (event.hasClip && event.hasSnapshot) {
        SectionHeader(stringResource(R.string.event_image))
        AsyncImage(
            model = api.eventSnapshotUrl(event.id),
            contentDescription = stringResource(R.string.event_image),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium),
        )
    }
    Spacer(Modifier.height(16.dp))
}

/** Subtítulo de seção no estilo das listas do Material 3. */
@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

/** Linha de detalhe: ícone, valor em destaque e o nome do campo embaixo. */
@Composable
private fun DetailItem(icon: ImageVector, label: String, value: String) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(value) },
        supportingContent = { Text(label) },
    )
}
