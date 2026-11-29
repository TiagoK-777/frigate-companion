package io.github.frigatecompanion.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material3.CircularProgressIndicator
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
import coil.compose.AsyncImage
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.VideoPlayer
import io.github.frigatecompanion.ui.components.VideoSource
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

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                title = { Text(event?.let { Labels.name(it.label) } ?: "Evento") },
                actions = {
                    if (event != null) {
                        IconButton(onClick = { onFindSimilar(event.id) }) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = "Buscar eventos parecidos")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            when {
                result == null -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), Alignment.Center) {
                    CircularProgressIndicator()
                }
                event == null -> Text(
                    result?.exceptionOrNull()?.friendlyMessage() ?: "Erro",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp),
                )
                else -> {
                    if (event.hasClip) {
                        VideoPlayer(
                            source = VideoSource.Http(api.eventClipUrl(event.id)),
                            useController = true,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        )
                    } else if (event.hasSnapshot) {
                        AsyncImage(
                            model = api.eventSnapshotUrl(event.id),
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    ListItem(
                        headlineContent = { Text(prettyCameraName(event.camera)) },
                        overlineContent = { Text("Câmera") },
                    )
                    ListItem(
                        headlineContent = { Text(formatDateTime(event.startTime)) },
                        overlineContent = { Text("Início") },
                    )
                    ListItem(
                        headlineContent = { Text(formatDuration(event.startTime, event.endTime)) },
                        overlineContent = { Text("Duração") },
                    )
                    event.licensePlate?.let {
                        ListItem(
                            headlineContent = { Text(it) },
                            overlineContent = { Text("Placa") },
                        )
                    }
                    event.subLabel?.let {
                        ListItem(
                            headlineContent = { Text(it) },
                            overlineContent = { Text("Identificado como") },
                        )
                    }
                    formatScore(event.score)?.let {
                        ListItem(
                            headlineContent = { Text(it) },
                            overlineContent = { Text("Confiança") },
                        )
                    }
                    if (event.zones.isNotEmpty()) {
                        ListItem(
                            headlineContent = { Text(event.zones.joinToString { prettyCameraName(it) }) },
                            overlineContent = { Text("Zonas") },
                        )
                    }
                    if (event.hasClip && event.hasSnapshot) {
                        Text(
                            "Imagem do evento",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(16.dp),
                        )
                        AsyncImage(
                            model = api.eventSnapshotUrl(event.id),
                            contentDescription = null,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
        }
    }
}
