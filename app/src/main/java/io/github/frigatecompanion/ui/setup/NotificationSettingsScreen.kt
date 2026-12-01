package io.github.frigatecompanion.ui.setup

import android.Manifest
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import io.github.frigatecompanion.data.AwayMode
import io.github.frigatecompanion.data.Presence
import io.github.frigatecompanion.data.WifiState
import io.github.frigatecompanion.notify.WifiMonitor
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationImportant
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.NotificationSchedule
import io.github.frigatecompanion.data.NotificationSettings
import io.github.frigatecompanion.data.ReviewMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.notify.MonitorStatus
import io.github.frigatecompanion.notify.NotificationController
import io.github.frigatecompanion.notify.Notifier
import io.github.frigatecompanion.ui.components.Labels
import io.github.frigatecompanion.ui.components.MultiSelectSheet
import io.github.frigatecompanion.ui.components.SelectOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek

private val COOLDOWN_OPTIONS = listOf(0, 1, 2, 5, 10, 15, 30)
private val PAUSE_OPTIONS = listOf(30, 60, 120, 240, 480)
private val AWAY_DELAY_OPTIONS = listOf(0, 1, 3, 5, 10, 15, 30)

private enum class Sheet { CAMERAS, LABELS, ZONES }

/** Ajustes das notificações: o que avisar, quando e como. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    onBack: () -> Unit,
    onOpenSchedule: (camera: String?) -> Unit,
    onOpenAwaySchedule: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val loaded by container.notificationSettings.settings.collectAsStateWithLifecycle(null)
    val status by container.notificationStatus.collectAsStateWithLifecycle()
    val cameras by container.cameras.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { if (container.cameras.state.value.isEmpty()) container.cameras.refresh() }

    // Permissão e bateria mudam fora do app: confere de novo sempre que a tela volta.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    val canPost = remember(resumes) { Notifier.canPost(context) }
    val batteryFree = remember(resumes) { isIgnoringBatteryOptimizations(context) }
    val now = remember(resumes, loaded) { System.currentTimeMillis() }
    val presenceStatus by container.presenceStatus.collectAsStateWithLifecycle()
    // Wi-Fi visto pela tela (para "usar a rede atual"); reabre a cada volta, pois a permissão muda fora.
    val wifi by remember(resumes) { WifiMonitor.states(context) }.collectAsStateWithLifecycle(null)
    val hasLocation = remember(resumes) { WifiMonitor.hasLocationPermission(context) }
    val hasBackgroundLocation = remember(resumes) { WifiMonitor.hasBackgroundLocationPermission(context) }
    val locationOn = remember(resumes) { WifiMonitor.isLocationEnabled(context) }

    fun update(transform: (NotificationSettings) -> NotificationSettings) {
        scope.launch { container.notificationSettings.update(transform) }
    }

    fun setEnabled(enabled: Boolean) {
        scope.launch {
            container.notificationSettings.update { it.copy(enabled = enabled) }
            NotificationController.sync(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Liga mesmo se negar: o aviso abaixo explica como liberar depois.
        setEnabled(true)
    }

    // Depois de mudar a permissão, o serviço volta a ler o Wi-Fi (ver NotificationService.onStartCommand).
    fun afterPermission() {
        resumes++
        scope.launch { NotificationController.sync(context) }
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        afterPermission()
    }
    val backgroundLocationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        afterPermission()
    }
    fun requestLocation() = locationLauncher.launch(
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
    )

    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var homeDialog by remember { mutableStateOf(false) }
    var awayDialog by remember { mutableStateOf(false) }
    var awayDelayDialog by remember { mutableStateOf(false) }
    var cooldownDialog by remember { mutableStateOf(false) }
    var pauseDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notificações") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
            )
        },
    ) { padding ->
        val s = loaded
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            item(key = "master") {
                SwitchRow(
                    title = "Receber notificações",
                    subtitle = if (s.enabled) status.text else "Avisa das detecções mesmo com o app fechado",
                    icon = if (s.enabled) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                    checked = s.enabled,
                    onCheckedChange = { on ->
                        if (on && !canPost && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            setEnabled(on)
                        }
                    },
                )
            }

            // ---------- Avisos ----------
            if (s.enabled && !canPost) {
                item(key = "warn-permission") {
                    WarningRow(
                        title = "Notificações bloqueadas no Android",
                        subtitle = "Toque para permitir nas configurações do sistema",
                        onClick = { openAppNotificationSettings(context) },
                    )
                }
            }
            if (s.enabled && !batteryFree) {
                item(key = "warn-battery") {
                    WarningRow(
                        title = "Liberar uso em segundo plano",
                        subtitle = "Sem isso o Android pode derrubar a conexão com a tela desligada",
                        icon = Icons.Filled.BatteryAlert,
                        onClick = { requestIgnoreBatteryOptimizations(context) },
                    )
                }
            }
            if (s.enabled && status.state == MonitorStatus.State.NOT_CONFIGURED) {
                item(key = "warn-config") {
                    WarningRow(
                        title = "Conexão não configurada",
                        subtitle = "Configure o servidor em Ajustes > Conexão com o servidor",
                        onClick = null,
                    )
                }
            }

            // ---------- O que ----------
            item(key = "h-what") { SectionHeader("O que avisar") }
            item(key = "alerts") {
                SwitchRow(
                    title = "Alertas",
                    subtitle = "Revisões que o Frigate marca como alerta",
                    icon = Icons.Filled.NotificationImportant,
                    checked = s.alerts,
                    onCheckedChange = { v -> update { it.copy(alerts = v) } },
                )
            }
            item(key = "detections") {
                SwitchRow(
                    title = "Detecções",
                    subtitle = "As demais revisões; pode gerar muitos avisos",
                    icon = Icons.Filled.Tune,
                    checked = s.detections,
                    onCheckedChange = { v -> update { it.copy(detections = v) } },
                )
            }
            if (!s.alerts && !s.detections) {
                item(key = "warn-none") {
                    WarningRow(
                        title = "Nada será avisado",
                        subtitle = "Ligue alertas, detecções ou os dois",
                        onClick = null,
                    )
                }
            }
            item(key = "cameras") {
                NavRow(
                    title = "Câmeras",
                    subtitle = summary(s.cameras, "Todas") { prettyCameraName(it) },
                    icon = Icons.Filled.Videocam,
                    onClick = { sheet = Sheet.CAMERAS },
                )
            }
            item(key = "labels") {
                NavRow(
                    title = "Objetos",
                    subtitle = summary(s.labels, "Todos") { Labels.name(it) },
                    icon = Icons.Filled.Category,
                    onClick = { sheet = Sheet.LABELS },
                )
            }
            item(key = "zones") {
                val hasZones = cameras.any { it.zones.isNotEmpty() } || s.zones.isNotEmpty()
                NavRow(
                    title = "Zonas",
                    subtitle = if (hasZones) {
                        summary(s.zones, "Qualquer lugar", ::zoneLabel)
                    } else {
                        "Nenhuma zona configurada no Frigate"
                    },
                    icon = Icons.Filled.Crop,
                    enabled = hasZones,
                    onClick = { sheet = Sheet.ZONES },
                )
            }

            // ---------- Quando ----------
            item(key = "h-when") { SectionHeader("Quando") }
            item(key = "schedule") {
                NavRow(
                    title = "Horário padrão",
                    subtitle = describeSchedule(s.schedule),
                    icon = Icons.Filled.CalendarMonth,
                    onClick = { onOpenSchedule(null) },
                )
            }
            // Câmeras que podem avisar (as do filtro) e as que já têm horário próprio.
            val scheduleCameras = cameras.map { it.name }
                .filter { s.cameras.isEmpty() || it in s.cameras || it in s.cameraSchedules }
                .ifEmpty { s.cameraSchedules.keys.sorted() }
            items(scheduleCameras, key = { "schedule-$it" }) { camera ->
                val own = s.cameraSchedules[camera]
                NavRow(
                    title = prettyCameraName(camera),
                    subtitle = own?.let(::describeSchedule) ?: "Segue o horário padrão",
                    icon = if (own != null) Icons.Filled.EditCalendar else Icons.Filled.Videocam,
                    onClick = { onOpenSchedule(camera) },
                )
            }
            item(key = "pause") {
                if (s.isPaused(now)) {
                    ListItem(
                        headlineContent = { Text("Pausadas até ${Notifier.formatClock(s.pausedUntil)}") },
                        supportingContent = { Text("Nenhum aviso até lá") },
                        leadingContent = { Icon(Icons.Filled.NotificationsPaused, contentDescription = null) },
                        trailingContent = {
                            TextButton(onClick = { update { it.copy(pausedUntil = 0) } }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Text("Retomar")
                            }
                        },
                    )
                } else {
                    NavRow(
                        title = "Pausar por um tempo",
                        subtitle = "Silencia tudo e volta sozinho",
                        icon = Icons.Filled.NotificationsPaused,
                        onClick = { pauseDialog = true },
                    )
                }
            }

            // ---------- Em casa e fora ----------
            item(key = "h-home") { SectionHeader("Em casa e fora") }
            item(key = "home-networks") {
                NavRow(
                    title = "Wi-Fi de casa",
                    subtitle = if (s.homeAwayEnabled) {
                        s.homeSsids.sorted().joinToString(", ")
                    } else {
                        "Desligado: vale sempre o horário acima"
                    },
                    icon = Icons.Filled.Home,
                    onClick = { homeDialog = true },
                )
            }
            if (s.homeAwayEnabled) {
                when {
                    !hasLocation -> item(key = "warn-location") {
                        WarningRow(
                            title = "Permitir acesso à localização",
                            subtitle = "O Android só mostra o nome do Wi-Fi com essa permissão. O app não usa o GPS.",
                            icon = Icons.Filled.LocationOff,
                            onClick = ::requestLocation,
                        )
                    }
                    !hasBackgroundLocation -> item(key = "warn-bg-location") {
                        WarningRow(
                            title = "Permitir localização o tempo todo",
                            subtitle = "Para saber se você está em casa com o app fechado",
                            icon = Icons.Filled.LocationOff,
                            onClick = {
                                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            },
                        )
                    }
                    !locationOn -> item(key = "warn-location-off") {
                        WarningRow(
                            title = "Localização do aparelho desligada",
                            subtitle = "Sem ela o Android esconde o nome do Wi-Fi",
                            icon = Icons.Filled.LocationOff,
                            onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                        )
                    }
                }
                item(key = "presence-now") {
                    val currentWifi = wifi
                    val atHomeNow = currentWifi is WifiState.Connected && currentWifi.ssid in s.homeSsids
                    // O serviço manda (ele espera alguns minutos antes de considerar a saída);
                    // com as notificações desligadas, vale o Wi-Fi visto pela tela.
                    val presence = presenceStatus?.presence ?: if (atHomeNow) Presence.HOME else Presence.AWAY
                    val leaving = presence == Presence.HOME && currentWifi != null && !atHomeNow && s.awayDelayMinutes > 0
                    ListItem(
                        headlineContent = { Text(if (presence == Presence.HOME) "Agora: em casa" else "Agora: fora de casa") },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    when (currentWifi) {
                                        is WifiState.Connected -> "Wi-Fi ${currentWifi.ssid}"
                                        WifiState.Unreadable -> "Wi-Fi com nome escondido pelo Android"
                                        WifiState.NotConnected -> "Sem Wi-Fi"
                                        null -> null
                                    },
                                    if (leaving) "confirmando a saída em até ${durationLabel(s.awayDelayMinutes)}" else null,
                                ).joinToString(" · ").ifEmpty { "Verificando o Wi-Fi…" },
                            )
                        },
                        leadingContent = {
                            Icon(
                                if (presence == Presence.HOME) Icons.Filled.Home else Icons.AutoMirrored.Filled.DirectionsWalk,
                                contentDescription = null,
                            )
                        },
                    )
                }
                item(key = "away-mode") {
                    NavRow(
                        title = "Fora de casa",
                        subtitle = awayModeLabel(s.awayMode),
                        icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                        onClick = { awayDialog = true },
                    )
                }
                item(key = "away-delay") {
                    NavRow(
                        title = "Tempo para contar como fora",
                        subtitle = awayDelayLabel(s.awayDelayMinutes),
                        icon = Icons.Filled.Timer,
                        onClick = { awayDelayDialog = true },
                    )
                }
                if (s.awayMode == AwayMode.SCHEDULE) {
                    item(key = "away-schedule") {
                        NavRow(
                            title = "Horário fora de casa",
                            subtitle = describeSchedule(s.awaySchedule),
                            icon = Icons.Filled.EditCalendar,
                            onClick = onOpenAwaySchedule,
                        )
                    }
                }
            }

            // ---------- Como ----------
            item(key = "h-how") { SectionHeader("Como") }
            item(key = "cooldown") {
                NavRow(
                    title = "Intervalo por câmera",
                    subtitle = cooldownLabel(s.cooldownMinutes),
                    icon = Icons.Filled.Timer,
                    onClick = { cooldownDialog = true },
                )
            }
            item(key = "image") {
                SwitchRow(
                    title = "Mostrar imagem",
                    subtitle = "Quadro da detecção na notificação",
                    icon = Icons.Filled.Image,
                    checked = s.showImage,
                    onCheckedChange = { v -> update { it.copy(showImage = v) } },
                )
            }
            item(key = "sound-alerts") {
                NavRow(
                    title = "Som e vibração dos alertas",
                    subtitle = "Ajustes do canal no Android",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    onClick = { openChannelSettings(context, Notifier.CHANNEL_ALERTS) },
                )
            }
            item(key = "sound-detections") {
                NavRow(
                    title = "Som e vibração das detecções",
                    subtitle = "Ajustes do canal no Android",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    onClick = { openChannelSettings(context, Notifier.CHANNEL_DETECTIONS) },
                )
            }
            item(key = "test") {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                NavRow(
                    title = "Enviar notificação de teste",
                    subtitle = "Mostra como o aviso vai aparecer",
                    icon = Icons.AutoMirrored.Filled.Send,
                    showArrow = false,
                    onClick = {
                        if (!canPost && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            scope.launch { sendTest(context, s.showImage) }
                        }
                    },
                )
            }
        }

        when (sheet) {
            Sheet.CAMERAS -> MultiSelectSheet(
                title = "Câmeras",
                options = (cameras.map { it.name } + s.cameras).distinct()
                    .map { SelectOption(it, prettyCameraName(it)) },
                selected = s.cameras,
                onDismiss = { sheet = null },
                onApply = { v -> update { it.copy(cameras = v) }; sheet = null },
            )
            Sheet.LABELS -> MultiSelectSheet(
                title = "Objetos",
                options = (cameras.flatMap { it.trackedObjects } + s.labels).distinct().sorted()
                    .map { SelectOption(it, Labels.name(it), Labels.icon(it)) },
                selected = s.labels,
                onDismiss = { sheet = null },
                onApply = { v -> update { it.copy(labels = v) }; sheet = null },
            )
            Sheet.ZONES -> MultiSelectSheet(
                title = "Zonas",
                options = (cameras.flatMap { c -> c.zones.map { NotificationSettings.zoneKey(c.name, it) } } + s.zones)
                    .distinct()
                    .map { SelectOption(it, zoneLabel(it)) },
                selected = s.zones,
                onDismiss = { sheet = null },
                onApply = { v -> update { it.copy(zones = v) }; sheet = null },
            )
            null -> Unit
        }

        if (cooldownDialog) {
            ChoiceDialog(
                title = "Intervalo por câmera",
                text = "Depois de um aviso, a mesma câmera fica em silêncio por este tempo.",
                options = COOLDOWN_OPTIONS,
                selected = s.cooldownMinutes,
                label = ::cooldownLabel,
                onDismiss = { cooldownDialog = false },
                onSelect = { v -> update { it.copy(cooldownMinutes = v) }; cooldownDialog = false },
            )
        }
        if (homeDialog) {
            HomeNetworksDialog(
                saved = s.homeSsids,
                wifi = wifi,
                hasLocation = hasLocation,
                onRequestLocation = ::requestLocation,
                onChange = { v -> update { it.copy(homeSsids = v) } },
                onDismiss = { homeDialog = false },
            )
        }
        if (awayDialog) {
            ChoiceDialog(
                title = "Fora de casa",
                text = "Fora do Wi-Fi de casa. Câmeras, objetos, zonas e intervalo continuam valendo.",
                options = AwayMode.entries.map { it.ordinal },
                selected = s.awayMode.ordinal,
                label = { awayModeLabel(AwayMode.entries[it]) },
                onDismiss = { awayDialog = false },
                onSelect = { v -> update { it.copy(awayMode = AwayMode.entries[v]) }; awayDialog = false },
            )
        }
        if (awayDelayDialog) {
            ChoiceDialog(
                title = "Tempo para contar como fora",
                text = "Quanto tempo longe do Wi-Fi de casa até valerem as regras de fora. Evita trocar o modo numa queda rápida do Wi-Fi.",
                options = AWAY_DELAY_OPTIONS,
                selected = s.awayDelayMinutes,
                label = ::awayDelayLabel,
                onDismiss = { awayDelayDialog = false },
                onSelect = { v -> update { it.copy(awayDelayMinutes = v) }; awayDelayDialog = false },
            )
        }
        if (pauseDialog) {
            ChoiceDialog(
                title = "Pausar notificações",
                text = null,
                options = PAUSE_OPTIONS,
                selected = null,
                label = ::durationLabel,
                onDismiss = { pauseDialog = false },
                onSelect = { minutes ->
                    val until = System.currentTimeMillis() + minutes * 60_000L
                    update { it.copy(pausedUntil = until) }
                    pauseDialog = false
                },
            )
        }
    }
}

/**
 * Redes de casa: adicionar a rede atual (precisa da localização) ou digitar o nome, e remover.
 * As mudanças valem na hora.
 */
@Composable
private fun HomeNetworksDialog(
    saved: Set<String>,
    wifi: WifiState?,
    hasLocation: Boolean,
    onRequestLocation: () -> Unit,
    onChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    fun add(ssid: String) {
        val name = ssid.trim()
        if (name.isNotEmpty()) onChange(saved + name)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wi-Fi de casa") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Conectado a uma destas redes, vale o horário normal. Fora delas, valem as regras de fora de casa.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                saved.sorted().forEach { ssid ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Wifi, contentDescription = null)
                        Text(ssid, modifier = Modifier.weight(1f).padding(start = 16.dp))
                        IconButton(onClick = { onChange(saved - ssid) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remover $ssid")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    wifi is WifiState.Connected && wifi.ssid !in saved -> OutlinedButton(
                        onClick = { add(wifi.ssid) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("Adicionar ${wifi.ssid}", modifier = Modifier.padding(start = 8.dp))
                    }
                    wifi is WifiState.Connected -> Unit
                    !hasLocation -> TextButton(onClick = onRequestLocation) {
                        Text("Permitir localização para usar a rede atual")
                    }
                    wifi == WifiState.Unreadable -> Text(
                        "Ligue a localização do aparelho para ver o nome da rede atual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    wifi == WifiState.NotConnected -> Text(
                        "Conecte-se ao Wi-Fi de casa para adicioná-lo, ou digite o nome abaixo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("Nome da rede") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { add(typed); typed = "" },
                            enabled = typed.isNotBlank(),
                        ) { Icon(Icons.Filled.Add, contentDescription = "Adicionar rede") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Concluir") } },
    )
}

private fun awayDelayLabel(minutes: Int) =
    if (minutes == 0) "Na hora, ao sair do Wi-Fi" else "${durationLabel(minutes)} longe do Wi-Fi"

private fun awayModeLabel(mode: AwayMode) = when (mode) {
    AwayMode.SAME -> "Mesmo horário de casa"
    AwayMode.ALWAYS -> "Avisar a qualquer hora"
    AwayMode.SCHEDULE -> "Horário próprio"
}

// ---------- Linhas ----------

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    )
}

@Composable
private fun NavRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    showArrow: Boolean = true,
) {
    val colors = if (enabled) {
        ListItemDefaults.colors()
    } else {
        val disabled = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        ListItemDefaults.colors(
            headlineColor = disabled,
            supportingColor = disabled,
            leadingIconColor = disabled,
            trailingIconColor = disabled,
        )
    }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = if (showArrow) {
            { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) }
        } else {
            null
        },
        colors = colors,
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun WarningRow(
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    icon: ImageVector = Icons.Filled.WarningAmber,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            headlineColor = MaterialTheme.colorScheme.onErrorContainer,
            supportingColor = MaterialTheme.colorScheme.onErrorContainer,
            leadingIconColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    )
}

@Composable
private fun ChoiceDialog(
    title: String,
    text: String?,
    options: List<Int>,
    selected: Int?,
    label: (Int) -> String,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                text?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                }
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .selectable(selected = option == selected, role = Role.RadioButton) { onSelect(option) },
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ---------- Textos ----------

private fun summary(values: Set<String>, all: String, name: (String) -> String): String = when {
    values.isEmpty() -> all
    values.size <= 3 -> values.sorted().joinToString(", ", transform = name)
    else -> "${values.size} selecionados"
}

/** "jardim/portao" -> "Jardim · Portao". */
private fun zoneLabel(key: String): String =
    prettyCameraName(key.substringBefore('/')) + " · " + prettyCameraName(key.substringAfter('/'))

private fun cooldownLabel(minutes: Int) = if (minutes == 0) "Sem intervalo" else "${durationLabel(minutes)} entre avisos"

private fun durationLabel(minutes: Int) = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** "Sempre", "Todos os dias, 22h às 6h", "Seg. a sex., 8h às 18h" ou "40 h por semana". */
fun describeSchedule(schedule: NotificationSchedule): String {
    if (schedule.isAlways) return "Sempre"
    if (schedule.isNever) return "Nenhum horário marcado: nada será avisado"
    val masks = schedule.hours
    val weekdays = masks.take(5).distinct()
    val days = when {
        masks.distinct().size == 1 -> "Todos os dias" to masks[0]
        weekdays.size == 1 && masks[5] == 0 && masks[6] == 0 -> "Seg. a sex." to weekdays[0]
        else -> null
    }
    val ranges = days?.second?.let(::hourRanges)
    return if (days != null && ranges != null) "${days.first}, $ranges" else "${schedule.activeHours} h por semana"
}

/** Máscara de 24 h -> "22h às 6h" (um ou dois trechos), ou null se for picotada demais. */
private fun hourRanges(mask: Int): String? {
    if (mask == NotificationSchedule.ALL_DAY) return "o dia todo"
    val on = (0 until 24).map { mask and (1 shl it) != 0 }
    // Começa a contar de uma hora desligada, para juntar trechos que atravessam a meia-noite.
    val first = on.indexOfFirst { !it }.takeIf { it >= 0 } ?: return null
    val ranges = mutableListOf<Pair<Int, Int>>()
    var start = -1
    for (i in 1..24) {
        val h = (first + i) % 24
        if (on[h] && start < 0) start = h
        if (!on[h] && start >= 0) {
            ranges += start to h
            start = -1
        }
    }
    if (ranges.isEmpty() || ranges.size > 2) return null
    return ranges.joinToString(" e ") { (a, b) -> "${a}h às ${b}h" }
}

/** Nomes curtos dos dias, de segunda a domingo. */
val DayOfWeek.shortName: String
    get() = when (this) {
        DayOfWeek.MONDAY -> "Seg"
        DayOfWeek.TUESDAY -> "Ter"
        DayOfWeek.WEDNESDAY -> "Qua"
        DayOfWeek.THURSDAY -> "Qui"
        DayOfWeek.FRIDAY -> "Sex"
        DayOfWeek.SATURDAY -> "Sáb"
        DayOfWeek.SUNDAY -> "Dom"
    }

// ---------- Sistema ----------

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

/**
 * Pede para tirar o app da otimização de bateria. É o caso de uso previsto pelo Android para
 * apps que mantêm uma conexão própria em vez de usar o push do Google.
 */
@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    runCatching { context.startActivity(direct) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}

private fun openChannelSettings(context: Context, channel: String) {
    Notifier.ensureChannels(context)
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
    runCatching { context.startActivity(intent) }
}

/** Notificação de exemplo com a primeira câmera (e a imagem atual dela). */
private suspend fun sendTest(context: Context, withImage: Boolean) {
    val container = context.container
    Notifier.ensureChannels(context)
    val camera = container.cameras.state.value.firstOrNull()
    val review = ReviewMessage(
        type = "new",
        id = "teste-${System.currentTimeMillis()}",
        camera = camera?.name ?: "camera",
        severity = ReviewMessage.ALERT,
        startTime = System.currentTimeMillis() / 1000.0,
        objects = listOf("person"),
        subLabels = emptyList(),
        zones = emptyList(),
        detections = emptyList(),
        thumbPath = null,
    )
    val image = if (withImage && camera != null) {
        container.api.fetchBytes(container.api.latestImageUrl(camera.name, height = 360))?.let { bytes ->
            withContext(Dispatchers.Default) {
                android.graphics.BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    android.graphics.BitmapFactory.Options().apply {
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    },
                )
            }
        }
    } else {
        null
    }
    Notifier.showReview(context, review, image)
}
