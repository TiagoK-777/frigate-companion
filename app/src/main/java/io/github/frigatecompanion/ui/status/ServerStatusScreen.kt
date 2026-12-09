package io.github.frigatecompanion.ui.status

import androidx.compose.ui.res.pluralStringResource
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.CameraStats
import io.github.frigatecompanion.data.CameraStorage
import io.github.frigatecompanion.data.ServerStats
import io.github.frigatecompanion.data.StorageStats
import io.github.frigatecompanion.data.formatMegabytes
import io.github.frigatecompanion.data.formatUptime
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.MessageState
import io.github.frigatecompanion.ui.components.formatTime
import kotlinx.coroutines.delay
import java.util.Locale

/** Status do servidor: versão, uso de CPU/GPU, detectores, armazenamento e câmeras. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerStatusScreen(onBack: () -> Unit) {
    val container = LocalContext.current.container
    val vm: ServerStatusViewModel = viewModel { ServerStatusViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Atualiza só enquanto a tela está visível.
    LaunchedEffect(vm, lifecycle) {
        if (container.cameras.state.value.isEmpty()) container.cameras.refresh()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.poll()
                delay(ServerStatusViewModel.POLL_INTERVAL_MS)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(R.string.settings_status)) },
            )
        },
    ) { padding ->
        val stats = state.stats
        val modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
        when {
            stats == null && state.error != null -> MessageState(
                icon = Icons.Filled.CloudOff,
                message = state.error.orEmpty(),
                modifier = modifier,
            )
            stats == null -> Box(modifier, Alignment.Center) { CircularProgressIndicator() }
            else -> LazyColumn(modifier, contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                state.error?.let { error ->
                    item(key = "error") {
                        ListItem(
                            leadingContent = { Icon(Icons.Filled.CloudOff, contentDescription = null) },
                            headlineContent = { Text(stringResource(R.string.status_not_updating)) },
                            supportingContent = { Text(error) },
                            colors = ListItemDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                headlineColor = MaterialTheme.colorScheme.onErrorContainer,
                                supportingColor = MaterialTheme.colorScheme.onErrorContainer,
                                leadingIconColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        )
                    }
                }
                frigateSection(stats)
                systemSection(stats, state.cpuHistory)
                detectorSection(stats, state.inferenceHistory)
                storageSection(stats.storage)
                val order = cameras.withIndex().associate { it.value.name to it.index } // ordem do início
                cameraSection(
                    stats.cameras.sortedWith(compareBy({ order[it.name] ?: Int.MAX_VALUE }, { it.name })),
                    state.cameraStorage,
                )
                enrichmentSection(stats.enrichments)
            }
        }
    }
}

private fun LazyListScope.frigateSection(stats: ServerStats) {
    item(key = "h-frigate") { SectionHeader("Frigate") }
    item(key = "version") {
        ListItem(
            leadingContent = {
                Icon(if (stats.updateAvailable) Icons.Filled.NewReleases else Icons.Filled.Verified, contentDescription = null)
            },
            headlineContent = { Text(stringResource(R.string.status_version, stats.version?.substringBefore('-') ?: stringResource(R.string.unknown))) },
            supportingContent = {
                when {
                    stats.updateAvailable -> Text(
                        stringResource(R.string.update_available, stats.latestVersion.orEmpty()),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    stats.latestVersion != null && stats.latestVersion != "disabled" -> Text(stringResource(R.string.status_up_to_date))
                    else -> Unit
                }
            },
        )
    }
    item(key = "uptime") {
        ListItem(
            leadingContent = { Icon(Icons.Filled.Schedule, contentDescription = null) },
            headlineContent = { Text(stats.uptimeSeconds?.let { stringResource(R.string.status_uptime, formatUptime(it)) } ?: stringResource(R.string.status_uptime_unknown)) },
            supportingContent = stats.lastUpdated?.let { { Text(stringResource(R.string.status_metrics_at, formatTime(it.toDouble()))) } },
        )
    }
}

private fun LazyListScope.systemSection(stats: ServerStats, cpuHistory: List<Double>) {
    if (stats.cpuPercent == null && stats.memPercent == null && stats.gpus.isEmpty()) return
    item(key = "h-system") { SectionHeader(stringResource(R.string.status_system)) }
    stats.cpuPercent?.let { cpu ->
        item(key = "cpu") { Metric("CPU", percent(cpu), fraction = cpu / 100, history = cpuHistory, historyMax = 100.0) }
    }
    stats.memPercent?.let { mem ->
        item(key = "mem") { Metric(stringResource(R.string.status_memory), percent(mem), fraction = mem / 100) }
    }
    stats.gpus.forEach { gpu ->
        item(key = "gpu-${gpu.name}") {
            Metric(
                title = "GPU (${gpu.name})",
                value = gpu.gpuPercent?.let(::percent) ?: "—",
                fraction = gpu.gpuPercent?.div(100),
                supporting = gpu.memPercent?.let { stringResource(R.string.status_memory_value, percent(it)) },
            )
        }
    }
}

private fun LazyListScope.detectorSection(stats: ServerStats, history: Map<String, List<Double>>) {
    if (stats.detectors.isEmpty()) return
    item(key = "h-detectors") { SectionHeader(stringResource(R.string.status_detectors)) }
    stats.detectors.forEach { d ->
        item(key = "det-${d.name}") {
            Metric(
                title = d.name,
                value = d.inferenceMs?.let { "${number(it)} ms" } ?: "—",
                supporting = listOfNotNull(
                    d.temperature?.let { "${number(it)} °C" },
                    d.cpuPercent?.let { "CPU ${percent(it)}" },
                ).joinToString(" · ").ifEmpty { null },
                history = history[d.name].orEmpty(),
            )
        }
    }
    stats.detectionFps?.let { fps ->
        item(key = "det-fps") { Metric(stringResource(R.string.status_detection_fps), number(fps)) }
    }
}

private fun LazyListScope.storageSection(storage: List<StorageStats>) {
    if (storage.isEmpty()) return
    // Gravações e clipes costumam estar no mesmo disco: mostra uma linha só.
    val recordings = storage.firstOrNull { it.path.endsWith("/recordings") }
    val clips = storage.firstOrNull { it.path.endsWith("/clips") }
    val sameDisk = recordings != null && clips != null &&
        recordings.totalMb == clips.totalMb && recordings.usedMb == clips.usedMb
    val rows = storage.filterNot { sameDisk && it === clips }
    item(key = "h-storage") { SectionHeader(stringResource(R.string.status_storage)) }
    rows.forEach { s ->
        item(key = "st-${s.path}") {
            Metric(
                title = when {
                    s === recordings && sameDisk -> stringResource(R.string.storage_recordings_clips)
                    else -> storageName(s.path)
                },
                value = stringResource(R.string.storage_used_of, formatMegabytes(s.usedMb), formatMegabytes(s.totalMb)),
                fraction = s.fraction.toDouble(),
                supporting = stringResource(R.string.storage_free, formatMegabytes((s.totalMb - s.usedMb).coerceAtLeast(0.0))),
            )
        }
    }
}

private fun LazyListScope.cameraSection(cameras: List<CameraStats>, storage: Map<String, CameraStorage>) {
    if (cameras.isEmpty()) return
    item(key = "h-cameras") { SectionHeader(stringResource(R.string.tab_cameras)) }
    cameras.forEach { c ->
        item(key = "cam-${c.name}") {
            val rec = storage[c.name]
            val problem = c.offline || c.connectionQuality == "poor" || (c.reconnectsLastHour ?: 0) > 0
            ListItem(
                headlineContent = { Text(prettyCameraName(c.name)) },
                supportingContent = {
                    Column {
                        Text(
                            if (c.offline) {
                                stringResource(R.string.no_image)
                            } else {
                                listOfNotNull(
                                    "${number(c.cameraFps)} fps",
                                    if (c.detectionEnabled) stringResource(R.string.status_detection_fps_value, number(c.detectionFps)) else stringResource(R.string.status_detection_off),
                                    c.skippedFps.takeIf { it > 0 }?.let { stringResource(R.string.status_skipped_fps, number(it)) },
                                ).joinToString(" · ")
                            },
                            color = if (c.offline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        c.reconnectsLastHour?.takeIf { it > 0 }?.let {
                            Text(
                                pluralStringResource(R.plurals.status_reconnects, it, it),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        rec?.let {
                            Text(
                                listOfNotNull(
                                    stringResource(R.string.status_recordings_value, formatMegabytes(it.usageMb)),
                                    it.bandwidthMbPerHour?.let { b -> "${formatMegabytes(b)}/h" },
                                ).joinToString(" · "),
                            )
                        }
                    }
                },
                trailingContent = c.connectionQuality?.takeIf { !c.offline }?.let { q ->
                    {
                        Text(
                            qualityName(q),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
        }
    }
}

private fun LazyListScope.enrichmentSection(enrichments: Map<String, Double>) {
    if (enrichments.isEmpty()) return
    item(key = "h-enrich") { SectionHeader(stringResource(R.string.status_enrichments)) }
    enrichments.forEach { (name, ms) ->
        item(key = "en-$name") { Metric(enrichmentName(name), "${number(ms)} ms") }
    }
}

/** Métrica: nome e valor na mesma linha, barra de uso opcional e gráfico do histórico. */
@Composable
private fun Metric(
    title: String,
    value: String,
    fraction: Double? = null,
    supporting: String? = null,
    history: List<Double> = emptyList(),
    historyMax: Double? = null,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
        fraction?.let { f ->
            LinearProgressIndicator(
                progress = { f.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = if (f >= 0.9) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        supporting?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (history.size >= 3) Sparkline(history, historyMax, Modifier.fillMaxWidth().height(40.dp))
    }
}

/**
 * Linha simples do histórico recente. O eixo começa no zero (variações pequenas não parecem
 * picos) e vai até [ceiling] ou, sem ele, até um pouco acima do maior valor da janela.
 */
@Composable
private fun Sparkline(values: List<Double>, ceiling: Double?, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.clearAndSetSemantics { }) {
        val min = 0.0
        val range = (ceiling ?: (values.max() * 1.25)).takeIf { it > 1e-6 } ?: 1.0
        val stroke = 2.dp.toPx()
        val h = size.height - stroke
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(
                x = size.width * i / (values.size - 1),
                y = stroke / 2 + (h * (1 - ((v - min) / range).coerceIn(0.0, 1.0))).toFloat(),
            )
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

private fun number(v: Double) = String.format(Locale.getDefault(), "%.1f", v)

private fun percent(v: Double) = "${number(v)}%"

private fun storageName(path: String) = when {
    path.endsWith("/recordings") -> str(R.string.storage_recordings)
    path.endsWith("/clips") -> str(R.string.storage_clips)
    path.endsWith("/exports") -> str(R.string.storage_exports)
    path == "/tmp/cache" -> str(R.string.storage_cache)
    path == "/dev/shm" -> str(R.string.storage_shm)
    else -> path
}

private fun qualityName(q: String) = when (q) {
    "excellent" -> str(R.string.quality_excellent)
    "good" -> str(R.string.quality_good)
    "fair" -> str(R.string.quality_fair)
    "poor" -> str(R.string.quality_poor)
    else -> q.replaceFirstChar { it.uppercase() }
}

private fun enrichmentName(name: String) = when (name) {
    "image_embedding" -> str(R.string.enrich_image)
    "text_embedding" -> str(R.string.enrich_text)
    "face_recognition", "face_embedding" -> str(R.string.enrich_face)
    "plate_recognition" -> str(R.string.enrich_plate)
    "bird_classification" -> str(R.string.enrich_bird)
    else -> name.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
