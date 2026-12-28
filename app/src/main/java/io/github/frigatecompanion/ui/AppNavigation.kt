package io.github.frigatecompanion.ui

import androidx.annotation.StringRes
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import io.github.frigatecompanion.ui.components.BottomBarScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.frigatecompanion.container
import io.github.frigatecompanion.ui.cameras.CameraOrderScreen
import io.github.frigatecompanion.ui.cameras.CamerasScreen
import io.github.frigatecompanion.ui.review.ReviewScreen
import io.github.frigatecompanion.ui.live.LiveScreen
import io.github.frigatecompanion.ui.live.MultiLiveScreen
import io.github.frigatecompanion.ui.player.EventPlayerScreen
import io.github.frigatecompanion.ui.player.PlaybackScreen
import io.github.frigatecompanion.ui.setup.BackupScreen
import io.github.frigatecompanion.ui.setup.ConnectionScreen
import io.github.frigatecompanion.ui.setup.NotificationSettingsScreen
import io.github.frigatecompanion.ui.setup.ScheduleScreen
import io.github.frigatecompanion.ui.setup.SettingsScreen
import io.github.frigatecompanion.ui.setup.DiagnosticsScreen
import io.github.frigatecompanion.ui.setup.SecurityScreen
import io.github.frigatecompanion.ui.setup.UpdatesScreen
import io.github.frigatecompanion.ui.status.ServerStatusScreen
import io.github.frigatecompanion.ui.search.SearchScreen
import io.github.frigatecompanion.ui.files.SavedFilesScreen
import androidx.navigation.NavType
import androidx.navigation.navArgument

private object Routes {
    const val SETUP = "setup"
    const val CAMERAS = "cameras"
    const val CAMERA_ORDER = "cameras/order"
    const val REVIEW = "review"
    const val SEARCH = "search?similar={similar}"
    const val SETTINGS = "settings"
    const val SETTINGS_CONNECTION = "settings/connection"
    const val SETTINGS_STATUS = "settings/status"
    const val SETTINGS_UPDATES = "settings/updates"
    const val SETTINGS_DIAGNOSTICS = "settings/diagnostics"
    const val SETTINGS_SECURITY = "settings/security"
    const val SETTINGS_BACKUP = "settings/backup"
    const val SETTINGS_NOTIFICATIONS = "settings/notifications"
    const val SETTINGS_SCHEDULE = "settings/notifications/schedule?camera={camera}&away={away}"
    const val SETTINGS_FILES = "settings/files?open={open}"
    const val LIVE = "live/{camera}"
    const val PLAYBACK = "playback/{camera}?time={time}"
    const val EVENT = "event/{id}"
    const val GRID = "grid?from={from}"

    fun files(open: Long? = null) = if (open == null) "settings/files" else "settings/files?open=$open"
    fun live(camera: String) = "live/$camera"
    fun playback(camera: String, time: Long? = null) =
        if (time == null) "playback/$camera" else "playback/$camera?time=$time"
    fun event(id: String) = "event/$id"
    fun schedule(camera: String?) = if (camera == null) "settings/notifications/schedule" else "settings/notifications/schedule?camera=$camera"
    const val AWAY_SCHEDULE = "settings/notifications/schedule?away=true"
    fun grid(from: String) = "grid?from=$from"
    fun search(similarTo: String? = null) = if (similarTo == null) "search" else "search?similar=$similarTo"
}

private const val NO_FILE = -1L

/** Tela que uma notificação pediu para abrir. */
sealed interface OpenRequest {
    /** [reviewId] = revisão da notificação, marcada como revista ao abrir. */
    data class Event(val id: String, val reviewId: String? = null) : OpenRequest
    data object Review : OpenRequest
    data object NotificationSettings : OpenRequest
    data object Updates : OpenRequest
    data object ServerStatus : OpenRequest
    /** Abre o ao vivo da câmera; [record] = já gravando (botão "Gravar" da notificação). */
    data class Live(val camera: String, val record: Boolean = false) : OpenRequest
}

/** [route] = padrão registrado no NavHost; [target] = para onde a aba navega. */
private data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector, val target: String = route)

private val tabs = listOf(
    Tab(Routes.CAMERAS, R.string.tab_cameras, Icons.Filled.Videocam),
    Tab(Routes.REVIEW, R.string.tab_review, Icons.Filled.Inbox),
    Tab(Routes.SEARCH, R.string.tab_search, Icons.Filled.Search, target = Routes.search()),
    Tab(Routes.SETTINGS, R.string.tab_settings, Icons.Filled.Settings),
)

@Composable
fun AppNavigation(openRequest: OpenRequest? = null, onOpenRequestHandled: () -> Unit = {}) {
    val container = LocalContext.current.container
    val settings by container.settings.state.collectAsStateWithLifecycle()

    val loaded = settings
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val startDestination = remember { if (loaded.isConfigured) Routes.CAMERAS else Routes.SETUP }
    val navController = rememberNavController()
    // Compartilhado entre as telas de reprodução: ao pular de uma câmera para outra a faixa continua aberta.
    var showOtherCameras by rememberSaveable { mutableStateOf(false) }
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val bottomBar = remember { BottomBarScrollState() }
    // Ao trocar de tela a barra sempre reaparece.
    LaunchedEffect(currentRoute) { bottomBar.visible = true }

    val scope = rememberCoroutineScope()
    val reviewSummary by container.reviews.summary.collectAsStateWithLifecycle()
    // Contador de alertas não revistos na aba: atualiza sempre que o app volta à frente.
    LifecycleResumeEffect(loaded.isConfigured) {
        val job = if (loaded.isConfigured) scope.launch { container.reviews.refresh() } else null
        onPauseOrDispose { job?.cancel() }
    }

    // Toque numa notificação: abre a tela pedida por cima da atual (sem conexão, fica na configuração).
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        if (startDestination != Routes.SETUP) {
            when (request) {
                is OpenRequest.Event -> {
                    navController.navigate(Routes.event(request.id))
                    request.reviewId?.let { id ->
                        scope.launch {
                            runCatching { container.api.markReviewed(listOf(id)) }
                            container.reviews.refresh()
                        }
                    }
                }
                OpenRequest.Review -> navController.navigate(Routes.REVIEW) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                OpenRequest.NotificationSettings -> navController.navigate(Routes.SETTINGS_NOTIFICATIONS) {
                    launchSingleTop = true
                }
                OpenRequest.Updates -> navController.navigate(Routes.SETTINGS_UPDATES) {
                    launchSingleTop = true
                }
                OpenRequest.ServerStatus -> navController.navigate(Routes.SETTINGS_STATUS) {
                    launchSingleTop = true
                }
                is OpenRequest.Live -> {
                    if (request.record) container.liveRecorder.request(request.camera)
                    // Já na tela: navegar de novo a recriaria, e a saída da antiga encerraria a gravação.
                    val current = navController.currentBackStackEntry
                    val alreadyOpen = current?.destination?.route == Routes.LIVE &&
                        current.arguments?.getString("camera") == request.camera
                    if (!alreadyOpen) {
                        navController.navigate(Routes.live(request.camera)) { launchSingleTop = true }
                    }
                }
            }
        }
        onOpenRequestHandled()
    }

    Scaffold(
        // Cada tela cuida dos próprios insets; aqui só reservamos espaço para a barra inferior.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            AnimatedVisibility(
                visible = bottomBar.visible && tabs.any { it.route == currentRoute },
                enter = slideInVertically { it } + expandVertically(expandFrom = Alignment.Top),
                exit = slideOutVertically { it } + shrinkVertically(shrinkTowards = Alignment.Top),
            ) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.target) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                val badge = if (tab.route == Routes.REVIEW) reviewSummary?.unreviewedAlerts ?: 0 else 0
                                BadgedBox(badge = {
                                    if (badge > 0) Badge { Text(if (badge > 99) "99+" else badge.toString()) }
                                }) {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                // Em paisagem a barra do sistema (e o recorte da câmera) ficam nas laterais:
                // nenhuma tela desenha por baixo delas. Em tela cheia as barras somem e isto vale 0.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                // Recebe a rolagem de qualquer lista das telas para esconder/mostrar a barra.
                .nestedScroll(bottomBar.connection),
        ) {
            composable(Routes.SETUP) {
                ConnectionScreen(onDone = {
                    navController.navigate(Routes.CAMERAS) {
                        popUpTo(Routes.SETUP) { inclusive = true }
                    }
                })
            }
            composable(Routes.CAMERAS) {
                CamerasScreen(
                    onOpenLive = { navController.navigate(Routes.live(it)) },
                    onOpenPlayback = { navController.navigate(Routes.playback(it)) },
                    onOpenEvent = { navController.navigate(Routes.event(it)) },
                    onReorder = { navController.navigate(Routes.CAMERA_ORDER) },
                )
            }
            composable(Routes.CAMERA_ORDER) {
                CameraOrderScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.REVIEW) {
                ReviewScreen(
                    onOpenEvent = { navController.navigate(Routes.event(it)) },
                    onOpenPlayback = { navController.navigate(Routes.playback(it)) },
                )
            }
            composable(
                Routes.SEARCH,
                arguments = listOf(navArgument("similar") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { entry ->
                SearchScreen(
                    similarToEventId = entry.arguments?.getString("similar"),
                    onOpenEvent = { navController.navigate(Routes.event(it)) },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenConnection = { navController.navigate(Routes.SETTINGS_CONNECTION) },
                    onOpenNotifications = { navController.navigate(Routes.SETTINGS_NOTIFICATIONS) },
                    onOpenStatus = { navController.navigate(Routes.SETTINGS_STATUS) },
                    onOpenUpdates = { navController.navigate(Routes.SETTINGS_UPDATES) },
                    onOpenDiagnostics = { navController.navigate(Routes.SETTINGS_DIAGNOSTICS) },
                    onOpenSecurity = { navController.navigate(Routes.SETTINGS_SECURITY) },
                    onOpenFiles = { navController.navigate(Routes.files()) },
                    onOpenBackup = { navController.navigate(Routes.SETTINGS_BACKUP) },
                )
            }
            composable(Routes.SETTINGS_BACKUP) {
                BackupScreen(onBack = { navController.popBackStack() })
            }
            composable(
                Routes.SETTINGS_FILES,
                arguments = listOf(navArgument("open") { type = NavType.LongType; defaultValue = NO_FILE }),
            ) { entry ->
                SavedFilesScreen(
                    openId = entry.arguments?.getLong("open")?.takeIf { it != NO_FILE },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.SETTINGS_SECURITY) {
                SecurityScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS_DIAGNOSTICS) {
                DiagnosticsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS_UPDATES) {
                UpdatesScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS_STATUS) {
                ServerStatusScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS_NOTIFICATIONS) {
                NotificationSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSchedule = { navController.navigate(Routes.schedule(it)) },
                    onOpenAwaySchedule = { navController.navigate(Routes.AWAY_SCHEDULE) },
                )
            }
            composable(
                Routes.SETTINGS_SCHEDULE,
                arguments = listOf(
                    navArgument("camera") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("away") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                ScheduleScreen(
                    camera = entry.arguments?.getString("camera"),
                    away = entry.arguments?.getBoolean("away") == true,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.SETTINGS_CONNECTION) {
                ConnectionScreen(
                    onDone = { navController.popBackStack() },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.LIVE) { entry ->
                val camera = entry.arguments?.getString("camera").orEmpty()
                LiveScreen(
                    cameraName = camera,
                    onBack = { navController.popBackStack() },
                    onOpenPlayback = { navController.navigate(Routes.playback(camera)) },
                    onOpenEvent = { navController.navigate(Routes.event(it)) },
                    onOpenFile = { navController.navigate(Routes.files(it)) },
                    // Grade e ao vivo se substituem: voltar sempre leva às câmeras.
                    onOpenGrid = {
                        navController.navigate(Routes.grid(camera)) {
                            popUpTo(Routes.LIVE) { inclusive = true }
                        }
                    },
                )
            }
            composable(
                Routes.GRID,
                arguments = listOf(navArgument("from") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { entry ->
                MultiLiveScreen(
                    initialCamera = entry.arguments?.getString("from"),
                    onBack = { navController.popBackStack() },
                    onOpenLive = {
                        navController.navigate(Routes.live(it)) {
                            popUpTo(Routes.GRID) { inclusive = true }
                        }
                    },
                )
            }
            composable(
                Routes.PLAYBACK,
                arguments = listOf(navArgument("time") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                PlaybackScreen(
                    cameraName = entry.arguments?.getString("camera").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenFile = { navController.navigate(Routes.files(it)) },
                    initialTime = entry.arguments?.getLong("time")?.takeIf { it > 0 },
                    onOpenCameraPlayback = { camera, time ->
                        navController.navigate(Routes.playback(camera, time))
                    },
                    showOtherCameras = showOtherCameras,
                    onShowOtherCamerasChange = { showOtherCameras = it },
                )
            }
            composable(Routes.EVENT) { entry ->
                EventPlayerScreen(
                    eventId = entry.arguments?.getString("id").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onFindSimilar = { navController.navigate(Routes.search(similarTo = it)) },
                    onOpenFile = { navController.navigate(Routes.files(it)) },
                )
            }
        }
    }
}
