package io.github.frigatecompanion.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.frigatecompanion.container
import kotlinx.coroutines.launch

/** Botões "Pausar" e "Retomar" das notificações. */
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
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_SNOOZE = "io.github.frigatecompanion.action.SNOOZE"
        private const val ACTION_RESUME = "io.github.frigatecompanion.action.RESUME"
        private const val EXTRA_MINUTES = "minutes"

        fun snooze(context: Context, minutes: Int): PendingIntent = broadcast(
            context,
            minutes,
            Intent(context, NotificationActions::class.java).setAction(ACTION_SNOOZE).putExtra(EXTRA_MINUTES, minutes),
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
