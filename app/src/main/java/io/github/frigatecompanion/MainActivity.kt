package io.github.frigatecompanion

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.frigatecompanion.ui.lock.PausableLifecycle
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.frigatecompanion.ui.lock.AppLockScreen
import io.github.frigatecompanion.widget.CameraWidgetProvider
import io.github.frigatecompanion.notify.NotificationController
import io.github.frigatecompanion.ui.AppNavigation
import io.github.frigatecompanion.ui.OpenRequest
import io.github.frigatecompanion.ui.theme.CompanionTheme
import kotlinx.coroutines.launch

// FragmentActivity (e não ComponentActivity) porque o BiometricPrompt precisa dela.
class MainActivity : FragmentActivity() {

    /** Tela pedida por uma notificação; a navegação consome e zera. */
    private val openRequest = mutableStateOf<OpenRequest?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Languages.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openRequest.value = intent.toOpenRequest()
        // Com o bloqueio ligado, a miniatura em "apps recentes" não mostra as câmeras (Android 13+).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                container.appLock.prefs.collect { setRecentsScreenshotEnabled(it?.enabled != true) }
            }
        }
        setContent {
            CompanionTheme {
                val locked by container.appLock.locked.collectAsStateWithLifecycle()
                // A tela de bloqueio cobre a navegação em vez de trocá-la: ao desbloquear o usuário
                // volta exatamente para onde estava. Por trás, o ciclo de vida fica em CREATED,
                // então nenhum vídeo toca e o botão voltar não mexe na navegação.
                val isLocked = locked != false
                Box(Modifier.fillMaxSize()) {
                    if (locked != null) {
                        PausableLifecycle(
                            isPaused = { container.appLock.locked.value != false },
                            pausedFlow = container.appLock.locked,
                        ) {
                            Box(if (isLocked) Modifier.clearAndSetSemantics {} else Modifier) {
                                AppNavigation(
                                    openRequest = openRequest.value,
                                    onOpenRequestHandled = { openRequest.value = null },
                                )
                            }
                        }
                    }
                    if (locked == true) AppLockScreen()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.toOpenRequest()?.let { openRequest.value = it }
    }

    override fun onStart() {
        super.onStart()
        container.appLock.onForeground()
        // A rede pode ter mudado com o app fechado: confere se o endereço local responde.
        container.addresses.refresh()
        // Aproveita que o app abriu para atualizar a imagem dos widgets.
        CameraWidgetProvider.updateAll(this)
        // Com o app aberto o Android sempre deixa iniciar o serviço: religa se ele tiver sido parado.
        container.scope.launch { NotificationController.sync(this@MainActivity) }
        container.scope.launch { container.updates.checkIfDue() }
    }

    override fun onStop() {
        super.onStop()
        // Girar a tela ou trocar o idioma recria a activity: isso não conta como sair do app.
        if (!isChangingConfigurations) container.appLock.onBackground()
    }

    private fun Intent.toOpenRequest(): OpenRequest? = if (action == TileService.ACTION_QS_TILE_PREFERENCES) {
        OpenRequest.NotificationSettings
    } else when (getStringExtra(EXTRA_OPEN)) {
        OPEN_LIVE -> getStringExtra(EXTRA_CAMERA)?.let { OpenRequest.Live(it) }
        OPEN_RECORD -> getStringExtra(EXTRA_CAMERA)?.let {
            // Reabrir o app pelos recentes reenvia o mesmo intent: aí só abre o ao vivo, sem gravar de novo.
            OpenRequest.Live(it, record = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0)
        }
        OPEN_EVENT -> getStringExtra(EXTRA_EVENT_ID)?.let { OpenRequest.Event(it, getStringExtra(EXTRA_REVIEW_ID)) }
            ?: OpenRequest.Review
        OPEN_REVIEW -> OpenRequest.Review
        OPEN_NOTIFICATION_SETTINGS -> OpenRequest.NotificationSettings
        OPEN_UPDATES -> OpenRequest.Updates
        OPEN_STATUS -> OpenRequest.ServerStatus
        else -> null
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val EXTRA_EVENT_ID = "event_id"
        const val OPEN_EVENT = "event"
        const val EXTRA_REVIEW_ID = "review_id"
        const val OPEN_REVIEW = "review"
        const val OPEN_NOTIFICATION_SETTINGS = "notification_settings"
        const val OPEN_UPDATES = "updates"
        const val OPEN_STATUS = "status"
        const val OPEN_LIVE = "live"
        const val OPEN_RECORD = "record"
        const val EXTRA_CAMERA = "camera"
    }
}
