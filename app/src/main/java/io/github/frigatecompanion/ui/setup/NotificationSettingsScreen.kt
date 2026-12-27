package io.github.frigatecompanion.ui.setup

import java.util.Locale
import java.time.format.TextStyle
import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import io.github.frigatecompanion.data.QUICK_PAUSE_OPTIONS
import io.github.frigatecompanion.data.formatDuration
import androidx.compose.ui.res.stringResource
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
import android.app.AlarmManager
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
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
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
private val AWAY_DELAY_OPTIONS = listOf(0, 1, 3, 5, 10, 15, 30)

private val USAGE_LIMIT_OPTIONS = listOf(70, 80, 85, 90, 95)
private val OFFLINE_DELAY_OPTIONS = listOf(1, 2, 5, 10, 15, 30)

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
    val exactAlarms = remember(resumes) { canScheduleExactAlarms(context) }
    val miuiAutostart = remember { hasMiuiAutostart(context) }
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
    var offlineDelayDialog by remember { mutableStateOf(false) }
    var cpuLimitDialog by remember { mutableStateOf(false) }
    var memLimitDialog by remember { mutableStateOf(false) }
    var cooldownDialog by remember { mutableStateOf(false) }
    var quickPauseDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_notifications)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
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
                    title = stringResource(R.string.notif_receive),
                    subtitle = if (s.enabled) status.text else stringResource(R.string.notif_receive_desc),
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

            // Desligado, nada abaixo tem efeito: esconde tudo (os ajustes continuam salvos).
            if (!s.enabled) return@LazyColumn

            // ---------- Avisos ----------
            if (!canPost) {
                item(key = "warn-permission") {
                    WarningRow(
                        title = stringResource(R.string.notif_blocked),
                        subtitle = stringResource(R.string.notif_blocked_desc),
                        onClick = { openAppNotificationSettings(context) },
                    )
                }
            }
            if (!batteryFree) {
                item(key = "warn-battery") {
                    WarningRow(
                        title = stringResource(R.string.notif_battery),
                        subtitle = stringResource(R.string.notif_battery_desc),
                        icon = Icons.Filled.BatteryAlert,
                        onClick = { requestIgnoreBatteryOptimizations(context) },
                    )
                }
            }
            if (miuiAutostart) {
                item(key = "warn-autostart") {
                    WarningRow(
                        title = stringResource(R.string.notif_autostart),
                        subtitle = stringResource(R.string.notif_autostart_desc),
                        icon = Icons.Filled.RestartAlt,
                        onClick = { openAutoStartSettings(context) },
                    )
                }
            }
            if (!exactAlarms) {
                item(key = "warn-exact-alarms") {
                    WarningRow(
                        title = stringResource(R.string.notif_exact_alarms),
                        subtitle = stringResource(R.string.notif_exact_alarms_desc),
                        icon = Icons.Filled.Timer,
                        onClick = { openExactAlarmSettings(context) },
                    )
                }
            }
            if (status.state == MonitorStatus.State.NOT_CONFIGURED) {
                item(key = "warn-config") {
                    WarningRow(
                        title = stringResource(R.string.notif_no_connection),
                        subtitle = stringResource(R.string.notif_no_connection_desc),
                        onClick = null,
                    )
                }
            }

            // ---------- O que ----------
            item(key = "h-what") { SectionHeader(stringResource(R.string.notif_what)) }
            item(key = "alerts") {
                SwitchRow(
                    title = stringResource(R.string.severity_alerts),
                    subtitle = stringResource(R.string.notif_alerts_desc),
                    icon = Icons.Filled.NotificationImportant,
                    checked = s.alerts,
                    onCheckedChange = { v -> update { it.copy(alerts = v) } },
                )
            }
            item(key = "detections") {
                SwitchRow(
                    title = stringResource(R.string.severity_detections),
                    subtitle = stringResource(R.string.notif_detections_desc),
                    icon = Icons.Filled.Tune,
                    checked = s.detections,
                    onCheckedChange = { v -> update { it.copy(detections = v) } },
                )
            }
            if (!s.alerts && !s.detections && !s.offlineCameras && !s.offlineServer && !s.highUsageAlerts) {
                item(key = "warn-none") {
                    WarningRow(
                        title = stringResource(R.string.notif_nothing),
                        subtitle = stringResource(R.string.notif_nothing_desc),
                        onClick = null,
                    )
                }
            }
            item(key = "cameras") {
                NavRow(
                    title = stringResource(R.string.filter_cameras),
                    subtitle = summary(s.cameras, stringResource(R.string.all_cameras)) { prettyCameraName(it) },
                    icon = Icons.Filled.Videocam,
                    onClick = { sheet = Sheet.CAMERAS },
                )
            }
            item(key = "labels") {
                NavRow(
                    title = stringResource(R.string.filter_objects),
                    subtitle = summary(s.labels, stringResource(R.string.all_objects)) { Labels.name(it) },
                    icon = Icons.Filled.Category,
                    onClick = { sheet = Sheet.LABELS },
                )
            }
            item(key = "zones") {
                val hasZones = cameras.any { it.zones.isNotEmpty() } || s.zones.isNotEmpty()
                NavRow(
                    title = stringResource(R.string.notif_zones),
                    subtitle = if (hasZones) {
                        summary(s.zones, stringResource(R.string.notif_zones_any), ::zoneLabel)
                    } else {
                        stringResource(R.string.notif_zones_none)
                    },
                    icon = Icons.Filled.Crop,
                    enabled = hasZones,
                    onClick = { sheet = Sheet.ZONES },
                )
            }

            // ---------- Câmeras e servidor ----------
            item(key = "h-system") { SectionHeader(stringResource(R.string.notif_system)) }
            item(key = "offline-cameras") {
                SwitchRow(
                    title = stringResource(R.string.notif_offline_cameras),
                    subtitle = stringResource(R.string.notif_offline_cameras_desc),
                    icon = Icons.Filled.VideocamOff,
                    checked = s.offlineCameras,
                    onCheckedChange = { v -> update { it.copy(offlineCameras = v) } },
                )
            }
            item(key = "offline-server") {
                SwitchRow(
                    title = stringResource(R.string.notif_offline_server),
                    subtitle = stringResource(R.string.notif_offline_server_desc),
                    icon = Icons.Filled.CloudOff,
                    checked = s.offlineServer,
                    onCheckedChange = { v -> update { it.copy(offlineServer = v) } },
                )
            }
            if (s.offlineCameras || s.offlineServer) {
                item(key = "offline-delay") {
                    NavRow(
                        title = stringResource(R.string.notif_offline_delay),
                        subtitle = offlineDelayLabel(s.offlineDelayMinutes),
                        icon = Icons.Filled.Timer,
                        onClick = { offlineDelayDialog = true },
                    )
                }
            }
            item(key = "usage") {
                SwitchRow(
                    title = stringResource(R.string.usage_alerts),
                    subtitle = stringResource(R.string.notif_usage_desc),
                    icon = Icons.Filled.Memory,
                    checked = s.highUsageAlerts,
                    onCheckedChange = { v -> update { it.copy(highUsageAlerts = v) } },
                )
            }
            if (s.highUsageAlerts) {
                item(key = "cpu-limit") {
                    NavRow(
                        title = stringResource(R.string.notif_cpu_limit),
                        subtitle = usageLimitLabel(s.cpuLimit),
                        icon = Icons.Filled.Speed,
                        onClick = { cpuLimitDialog = true },
                    )
                }
                item(key = "mem-limit") {
                    NavRow(
                        title = stringResource(R.string.notif_mem_limit),
                        subtitle = usageLimitLabel(s.memLimit),
                        icon = Icons.Filled.Speed,
                        onClick = { memLimitDialog = true },
                    )
                }
            }

            // ---------- Quando ----------
            item(key = "h-when") { SectionHeader(stringResource(R.string.notif_when)) }
            item(key = "schedule") {
                NavRow(
                    title = stringResource(R.string.schedule_default),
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
                    subtitle = own?.let(::describeSchedule) ?: stringResource(R.string.schedule_follows_default_short),
                    icon = if (own != null) Icons.Filled.EditCalendar else Icons.Filled.Videocam,
                    onClick = { onOpenSchedule(camera) },
                )
            }
            item(key = "pause") {
                if (s.isPaused(now)) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.notif_paused_until, Notifier.formatClock(s.pausedUntil))) },
                        supportingContent = { Text(stringResource(R.string.notif_paused_desc)) },
                        leadingContent = { Icon(Icons.Filled.NotificationsPaused, contentDescription = null) },
                        trailingContent = {
                            TextButton(onClick = { update { it.copy(pausedUntil = 0) } }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Text(stringResource(R.string.resume_notifications))
                            }
                        },
                    )
                } else {
                    // Pausa pelo mesmo tempo do botão da notificação e do bloco das Configurações rápidas.
                    NavRow(
                        title = stringResource(R.string.pause_for, formatDuration(s.quickPauseMinutes)),
                        subtitle = stringResource(R.string.notif_pause_desc),
                        icon = Icons.Filled.NotificationsPaused,
                        onClick = {
                            val until = System.currentTimeMillis() + s.quickPauseMinutes * 60_000L
                            update { it.copy(pausedUntil = until) }
                        },
                    )
                }
            }
            item(key = "pause-duration") {
                NavRow(
                    title = stringResource(R.string.notif_quick_pause),
                    subtitle = stringResource(R.string.notif_quick_pause_value, formatDuration(s.quickPauseMinutes)),
                    icon = Icons.Filled.Timer,
                    onClick = { quickPauseDialog = true },
                )
            }

            // ---------- Em casa e fora ----------
            item(key = "h-home") { SectionHeader(stringResource(R.string.notif_home_away)) }
            item(key = "home-networks") {
                NavRow(
                    title = stringResource(R.string.notif_home_wifi),
                    subtitle = if (s.homeAwayEnabled) {
                        s.homeSsids.sorted().joinToString(", ")
                    } else {
                        stringResource(R.string.notif_home_wifi_off)
                    },
                    icon = Icons.Filled.Home,
                    onClick = { homeDialog = true },
                )
            }
            if (s.homeAwayEnabled) {
                when {
                    !hasLocation -> item(key = "warn-location") {
                        WarningRow(
                            title = stringResource(R.string.notif_location),
                            subtitle = stringResource(R.string.notif_location_desc),
                            icon = Icons.Filled.LocationOff,
                            onClick = ::requestLocation,
                        )
                    }
                    !hasBackgroundLocation -> item(key = "warn-bg-location") {
                        WarningRow(
                            title = stringResource(R.string.notif_bg_location),
                            subtitle = stringResource(R.string.notif_bg_location_desc),
                            icon = Icons.Filled.LocationOff,
                            onClick = {
                                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            },
                        )
                    }
                    !locationOn -> item(key = "warn-location-off") {
                        WarningRow(
                            title = stringResource(R.string.notif_location_off),
                            subtitle = stringResource(R.string.notif_location_off_desc),
                            icon = Icons.Filled.LocationOff,
                            onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                        )
                    }
                }
                item(key = "presence-now") {
                    val currentWifi = wifi
                    val atHomeNow = currentWifi is WifiState.Connected && currentWifi.ssid in s.homeSsids
                    // O serviço manda (ele espera alguns minutos antes de considerar a saída);
                    // enquanto ele não informa, vale o Wi-Fi visto pela tela.
                    val presence = presenceStatus?.presence ?: if (atHomeNow) Presence.HOME else Presence.AWAY
                    val leaving = presence == Presence.HOME && currentWifi != null && !atHomeNow && s.awayDelayMinutes > 0
                    ListItem(
                        headlineContent = { Text(stringResource(if (presence == Presence.HOME) R.string.notif_now_home else R.string.notif_now_away)) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    when (currentWifi) {
                                        is WifiState.Connected -> stringResource(R.string.wifi_name, currentWifi.ssid)
                                        WifiState.Unreadable -> stringResource(R.string.wifi_hidden)
                                        WifiState.NotConnected -> stringResource(R.string.wifi_none)
                                        null -> null
                                    },
                                    if (leaving) stringResource(R.string.notif_confirming_leave, durationLabel(s.awayDelayMinutes)) else null,
                                ).joinToString(" · ").ifEmpty { str(R.string.wifi_checking) },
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
                        title = stringResource(R.string.presence_away),
                        subtitle = awayModeLabel(s.awayMode),
                        icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                        onClick = { awayDialog = true },
                    )
                }
                item(key = "away-delay") {
                    NavRow(
                        title = stringResource(R.string.notif_away_delay),
                        subtitle = awayDelayLabel(s.awayDelayMinutes),
                        icon = Icons.Filled.Timer,
                        onClick = { awayDelayDialog = true },
                    )
                }
                if (s.awayMode == AwayMode.SCHEDULE) {
                    item(key = "away-schedule") {
                        NavRow(
                            title = stringResource(R.string.notif_away_schedule),
                            subtitle = describeSchedule(s.awaySchedule),
                            icon = Icons.Filled.EditCalendar,
                            onClick = onOpenAwaySchedule,
                        )
                    }
                }
            }

            // ---------- Como ----------
            item(key = "h-how") { SectionHeader(stringResource(R.string.notif_how)) }
            item(key = "cooldown") {
                NavRow(
                    title = stringResource(R.string.notif_cooldown),
                    subtitle = cooldownLabel(s.cooldownMinutes),
                    icon = Icons.Filled.Timer,
                    onClick = { cooldownDialog = true },
                )
            }
            item(key = "image") {
                SwitchRow(
                    title = stringResource(R.string.notif_show_image),
                    subtitle = stringResource(R.string.notif_show_image_desc),
                    icon = Icons.Filled.Image,
                    checked = s.showImage,
                    onCheckedChange = { v -> update { it.copy(showImage = v) } },
                )
            }
            item(key = "sound-alerts") {
                NavRow(
                    title = stringResource(R.string.notif_sound_alerts),
                    subtitle = stringResource(R.string.notif_channel_settings),
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    onClick = { openChannelSettings(context, Notifier.CHANNEL_ALERTS) },
                )
            }
            item(key = "sound-detections") {
                NavRow(
                    title = stringResource(R.string.notif_sound_detections),
                    subtitle = stringResource(R.string.notif_channel_settings),
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    onClick = { openChannelSettings(context, Notifier.CHANNEL_DETECTIONS) },
                )
            }
            if (s.offlineCameras || s.offlineServer) {
                item(key = "sound-offline") {
                    NavRow(
                        title = stringResource(R.string.notif_sound_offline),
                        subtitle = stringResource(R.string.notif_channel_settings),
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        onClick = { openChannelSettings(context, Notifier.CHANNEL_OFFLINE) },
                    )
                }
            }
            item(key = "test") {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                NavRow(
                    title = stringResource(R.string.notif_test),
                    subtitle = stringResource(R.string.notif_test_desc),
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
                title = stringResource(R.string.filter_cameras),
                options = (cameras.map { it.name } + s.cameras).distinct()
                    .map { SelectOption(it, prettyCameraName(it)) },
                selected = s.cameras,
                onDismiss = { sheet = null },
                onApply = { v -> update { it.copy(cameras = v) }; sheet = null },
            )
            Sheet.LABELS -> MultiSelectSheet(
                title = stringResource(R.string.filter_objects),
                options = (cameras.flatMap { it.trackedObjects } + s.labels).distinct().sorted()
                    .map { SelectOption(it, Labels.name(it), Labels.icon(it)) },
                selected = s.labels,
                onDismiss = { sheet = null },
                onApply = { v -> update { it.copy(labels = v) }; sheet = null },
            )
            Sheet.ZONES -> MultiSelectSheet(
                title = stringResource(R.string.notif_zones),
                options = (cameras.flatMap { c -> c.zones.map { NotificationSettings.zoneKey(c.name, it) } } + s.zones)
                    .distinct()
                    .map { SelectOption(it, zoneLabel(it)) },
                selected = s.zones,
                onDismiss = { sheet = null },
                onApply = { v -> update { it.copy(zones = v) }; sheet = null },
            )
            null -> Unit
        }

        if (quickPauseDialog) {
            ChoiceDialog(
                title = stringResource(R.string.notif_quick_pause),
                text = stringResource(R.string.notif_quick_pause_desc),
                options = QUICK_PAUSE_OPTIONS,
                selected = s.quickPauseMinutes,
                label = ::durationLabel,
                onDismiss = { quickPauseDialog = false },
                onSelect = { v -> update { it.copy(quickPauseMinutes = v) }; quickPauseDialog = false },
            )
        }
        if (cooldownDialog) {
            ChoiceDialog(
                title = stringResource(R.string.notif_cooldown),
                text = stringResource(R.string.notif_cooldown_desc),
                options = COOLDOWN_OPTIONS,
                selected = s.cooldownMinutes,
                label = ::cooldownLabel,
                onDismiss = { cooldownDialog = false },
                onSelect = { v -> update { it.copy(cooldownMinutes = v) }; cooldownDialog = false },
            )
        }
        if (offlineDelayDialog) {
            ChoiceDialog(
                title = stringResource(R.string.notif_offline_delay),
                text = stringResource(R.string.notif_offline_delay_desc),
                options = OFFLINE_DELAY_OPTIONS,
                selected = s.offlineDelayMinutes,
                label = ::offlineDelayLabel,
                onDismiss = { offlineDelayDialog = false },
                onSelect = { v -> update { it.copy(offlineDelayMinutes = v) }; offlineDelayDialog = false },
            )
        }
        if (cpuLimitDialog) {
            ChoiceDialog(
                title = stringResource(R.string.notif_cpu_limit),
                text = null,
                options = USAGE_LIMIT_OPTIONS,
                selected = s.cpuLimit,
                label = ::usageLimitLabel,
                onDismiss = { cpuLimitDialog = false },
                onSelect = { v -> update { it.copy(cpuLimit = v) }; cpuLimitDialog = false },
            )
        }
        if (memLimitDialog) {
            ChoiceDialog(
                title = stringResource(R.string.notif_mem_limit),
                text = null,
                options = USAGE_LIMIT_OPTIONS,
                selected = s.memLimit,
                label = ::usageLimitLabel,
                onDismiss = { memLimitDialog = false },
                onSelect = { v -> update { it.copy(memLimit = v) }; memLimitDialog = false },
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
                title = stringResource(R.string.presence_away),
                text = stringResource(R.string.notif_away_mode_desc),
                options = AwayMode.entries.map { it.ordinal },
                selected = s.awayMode.ordinal,
                label = { awayModeLabel(AwayMode.entries[it]) },
                onDismiss = { awayDialog = false },
                onSelect = { v -> update { it.copy(awayMode = AwayMode.entries[v]) }; awayDialog = false },
            )
        }
        if (awayDelayDialog) {
            ChoiceDialog(
                title = stringResource(R.string.notif_away_delay),
                text = stringResource(R.string.notif_away_delay_desc),
                options = AWAY_DELAY_OPTIONS,
                selected = s.awayDelayMinutes,
                label = ::awayDelayLabel,
                onDismiss = { awayDelayDialog = false },
                onSelect = { v -> update { it.copy(awayDelayMinutes = v) }; awayDelayDialog = false },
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
        title = { Text(stringResource(R.string.notif_home_wifi)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.home_dialog_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                saved.sorted().forEach { ssid ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Wifi, contentDescription = null)
                        Text(ssid, modifier = Modifier.weight(1f).padding(start = 16.dp))
                        IconButton(onClick = { onChange(saved - ssid) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.home_remove, ssid))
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
                        Text(stringResource(R.string.home_add, wifi.ssid), modifier = Modifier.padding(start = 8.dp))
                    }
                    wifi is WifiState.Connected -> Unit
                    !hasLocation -> TextButton(onClick = onRequestLocation) {
                        Text(stringResource(R.string.home_allow_location))
                    }
                    wifi == WifiState.Unreadable -> Text(
                        stringResource(R.string.home_location_off),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    wifi == WifiState.NotConnected -> Text(
                        stringResource(R.string.home_connect_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.home_network_name)) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { add(typed); typed = "" },
                            enabled = typed.isNotBlank(),
                        ) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.home_add_network)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}

private fun awayDelayLabel(minutes: Int) =
    if (minutes == 0) str(R.string.away_delay_now) else str(R.string.away_delay_value, durationLabel(minutes))

private fun usageLimitLabel(percent: Int) = str(R.string.usage_limit_value, percent)

private fun offlineDelayLabel(minutes: Int) = str(R.string.offline_delay_value, durationLabel(minutes))

private fun awayModeLabel(mode: AwayMode) = when (mode) {
    AwayMode.SAME -> str(R.string.away_mode_same)
    AwayMode.ALWAYS -> str(R.string.away_mode_always)
    AwayMode.SCHEDULE -> str(R.string.schedule_own)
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
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------- Textos ----------

private fun summary(values: Set<String>, all: String, name: (String) -> String): String = when {
    values.isEmpty() -> all
    values.size <= 3 -> values.sorted().joinToString(", ", transform = name)
    else -> plural(R.plurals.selected_count, values.size, values.size)
}

/** "jardim/portao" -> "Jardim · Portao". */
private fun zoneLabel(key: String): String =
    prettyCameraName(key.substringBefore('/')) + " · " + prettyCameraName(key.substringAfter('/'))

private fun cooldownLabel(minutes: Int) = if (minutes == 0) str(R.string.cooldown_none) else str(R.string.cooldown_value, durationLabel(minutes))

private fun durationLabel(minutes: Int) = formatDuration(minutes)

/** "Sempre", "Todos os dias, 22h às 6h", "Seg. a sex., 8h às 18h" ou "40 h por semana". */
fun describeSchedule(schedule: NotificationSchedule): String {
    if (schedule.isAlways) return str(R.string.schedule_always)
    if (schedule.isNever) return str(R.string.schedule_never)
    val masks = schedule.hours
    val weekdays = masks.take(5).distinct()
    val days = when {
        masks.distinct().size == 1 -> str(R.string.schedule_every_day) to masks[0]
        weekdays.size == 1 && masks[5] == 0 && masks[6] == 0 -> str(R.string.schedule_weekdays) to weekdays[0]
        else -> null
    }
    val ranges = days?.second?.let(::hourRanges)
    return if (days != null && ranges != null) "${days.first}, $ranges" else str(R.string.schedule_hours_week, schedule.activeHours)
}

/** Máscara de 24 h -> "22h às 6h" (um ou dois trechos), ou null se for picotada demais. */
private fun hourRanges(mask: Int): String? {
    if (mask == NotificationSchedule.ALL_DAY) return str(R.string.schedule_all_day)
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
    return ranges.map { (a, b) -> str(R.string.schedule_hour_range, a, b) }
        .let { if (it.size == 2) str(R.string.list_and, it[0], it[1]) else it[0] }
}

/** Nomes curtos dos dias, de segunda a domingo. */
val DayOfWeek.shortName: String
    get() = getDisplayName(TextStyle.SHORT, Locale.getDefault()).removeSuffix(".").replaceFirstChar { it.uppercase() }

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

private fun canScheduleExactAlarms(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != false

/** Pede a permissão de alarmes exatos, usada pelo alarme que religa o serviço a cada ~5 min. */
private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val direct = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.parse("package:${context.packageName}"),
    )
    runCatching { context.startActivity(direct) }
        .onFailure {
            val details = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(details) }
        }
}

/** Só existe em aparelhos com a MIUI (Mi/HyperOS); em AOSP puro não faz sentido mostrar. */
private fun hasMiuiAutostart(context: Context): Boolean =
    Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) &&
        runCatching { context.packageManager.getPackageInfo("com.miui.securitycenter", 0) }.isSuccess

/**
 * Tela de "Inicialização automática" da MIUI. Não é uma API oficial do Android e pode mudar
 * entre versões/fabricantes; se não abrir, fica nos detalhes do app nas Configurações.
 */
private fun openAutoStartSettings(context: Context) {
    val direct = Intent().setClassName(
        "com.miui.securitycenter",
        "com.miui.permcenter.autostart.AutoStartManagementActivity",
    )
    runCatching { context.startActivity(direct) }
        .onFailure {
            val details = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(details) }
        }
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
    Notifier.showReview(context, review, image, context.container.notificationSettings.current().quickPauseMinutes)
}
