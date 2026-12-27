package io.github.frigatecompanion.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import io.github.frigatecompanion.container
import kotlinx.coroutines.launch

/**
 * Religa o serviço de notificações periodicamente (~5 min) e logo depois que o app é
 * removido dos recentes. O WorkManager de 15 min pega mortes mais longas; este alarme
 * atua mais rápido e, quando exato, coloca o app na allowlist temporária do Android 12+
 * para iniciar o serviço em primeiro plano a partir do segundo plano.
 */
class ServiceReviveReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val app = context.applicationContext
        app.container.scope.launch {
            try {
                // O sync relê os ajustes, inicia o serviço se necessário e já rearma o próximo alarme.
                NotificationController.sync(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ServiceRevive"
        private const val REQUEST_CODE = 42_001
        private const val INTERVAL_MS = 5L * 60_000L
        private const val IMMEDIATE_DELAY_MS = 500L

        fun scheduleNext(context: Context, delayMs: Long = INTERVAL_MS) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, ServiceReviveReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
            val trigger = System.currentTimeMillis() + delayMs
            val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            runCatching {
                if (exactAllowed) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                }
            }.onFailure { e ->
                Log.w(TAG, "Alarme de religação recusado; usando o modo sem horário exato", e)
                runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi) }
            }
        }

        /** Dispara logo depois de o app ser removido dos recentes. */
        fun scheduleImmediate(context: Context) {
            scheduleNext(context, IMMEDIATE_DELAY_MS)
        }

        fun cancel(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, ServiceReviveReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return
            runCatching { am.cancel(pi) }
        }
    }
}
