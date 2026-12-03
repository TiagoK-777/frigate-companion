package io.github.frigatecompanion

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import io.github.frigatecompanion.notify.NotificationController
import io.github.frigatecompanion.ui.AppNavigation
import io.github.frigatecompanion.ui.OpenRequest
import io.github.frigatecompanion.ui.theme.CompanionTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Tela pedida por uma notificação; a navegação consome e zera. */
    private val openRequest = mutableStateOf<OpenRequest?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Languages.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openRequest.value = intent.toOpenRequest()
        setContent {
            CompanionTheme {
                AppNavigation(
                    openRequest = openRequest.value,
                    onOpenRequestHandled = { openRequest.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.toOpenRequest()?.let { openRequest.value = it }
    }

    override fun onStart() {
        super.onStart()
        // Com o app aberto o Android sempre deixa iniciar o serviço: religa se ele tiver sido parado.
        container.scope.launch { NotificationController.sync(this@MainActivity) }
        container.scope.launch { container.updates.checkIfDue() }
    }

    private fun Intent.toOpenRequest(): OpenRequest? = when (getStringExtra(EXTRA_OPEN)) {
        OPEN_EVENT -> getStringExtra(EXTRA_EVENT_ID)?.let { OpenRequest.Event(it, getStringExtra(EXTRA_REVIEW_ID)) }
            ?: OpenRequest.Review
        OPEN_REVIEW -> OpenRequest.Review
        OPEN_NOTIFICATION_SETTINGS -> OpenRequest.NotificationSettings
        OPEN_UPDATES -> OpenRequest.Updates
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
    }
}
