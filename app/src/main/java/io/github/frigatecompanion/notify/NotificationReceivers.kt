package io.github.frigatecompanion.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import io.github.frigatecompanion.container
import kotlinx.coroutines.launch

/** Botões "Pausar", "Retomar" e "Marcar como revisto" das notificações. */
class NotificationActions : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = context.container
        container.scope.launch {
            try {
                when (intent.action) {
                    ACTION_SNOOZE -> {
                        val minutes = intent.getIntExtra(EXTRA_MINUTES, 60)
                        val until = System.currentTimeMillis() + minutes * 60_000L
                        container.notificationSettings.update { it.copy(pausedUntil = until) }
                    }
                    ACTION_RESUME -> container.notificationSettings.update { it.copy(pausedUntil = 0) }
                    ACTION_MARK_REVIEWED -> {
                        // Some na hora; se o servidor falhar, o item continua não revisto no app.
                        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
                        intent.getStringExtra(EXTRA_REVIEW_ID)?.let { id ->
                            runCatching { container.api.markReviewed(listOf(id)) }
                            container.reviews.refresh()
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_SNOOZE = "io.github.frigatecompanion.action.SNOOZE"
        private const val ACTION_RESUME = "io.github.frigatecompanion.action.RESUME"
        private const val ACTION_MARK_REVIEWED = "io.github.frigatecompanion.action.MARK_REVIEWED"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_REVIEW_ID = "review_id"
        private const val EXTRA_NOTIFICATION_ID = "notification_id"

        fun snooze(context: Context, minutes: Int): PendingIntent = broadcast(
            context,
            minutes,
            Intent(context, NotificationActions::class.java).setAction(ACTION_SNOOZE).putExtra(EXTRA_MINUTES, minutes),
        )

        /** O código do PendingIntent é o id da notificação: cada aviso tem o seu botão. */
        fun markReviewed(context: Context, reviewId: String, notificationId: Int): PendingIntent = broadcast(
            context,
            notificationId,
            Intent(context, NotificationActions::class.java)
                .setAction(ACTION_MARK_REVIEWED)
                .putExtra(EXTRA_REVIEW_ID, reviewId)
                .putExtra(EXTRA_NOTIFICATION_ID, notificationId),
        )

        fun resume(context: Context): PendingIntent =
            broadcast(context, 0, Intent(context, NotificationActions::class.java).setAction(ACTION_RESUME))

        private fun broadcast(context: Context, code: Int, intent: Intent) = PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Religa o monitor depois de reiniciar o aparelho ou atualizar o app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        val app = context.applicationContext
        app.container.scope.launch {
            try {
                NotificationController.sync(app)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Recoloca a notificação fixa do serviço quando ela é descartada. No Android 14+ o usuário
 * pode deslizá-la fora mesmo com `setOngoing(true)`; o serviço continua rodando, só some o aviso.
 */
class StatusNotificationReviveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_REVIVE) return
        val pending = goAsync()
        val app = context.applicationContext
        app.container.scope.launch {
            try {
                NotificationController.sync(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_REVIVE = "io.github.frigatecompanion.action.REVIVE_STATUS_NOTIFICATION"
        private const val REQUEST_CODE = 902

        fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, StatusNotificationReviveReceiver::class.java).setAction(ACTION_REVIVE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
