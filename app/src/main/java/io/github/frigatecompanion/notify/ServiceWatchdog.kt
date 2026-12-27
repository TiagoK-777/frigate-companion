package io.github.frigatecompanion.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Confere de tempos em tempos se o serviço de notificações deveria estar rodando e o religa.
 * O Android pode matar o serviço e não recriá-lo (alguns fabricantes adiam o START_STICKY);
 * sem isto ele só voltaria no boot, numa atualização ou ao abrir o app.
 * Em Doze o trabalho pode atrasar; com a bateria liberada ele roda mesmo com a tela desligada.
 */
class ServiceWatchdogWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        NotificationController.sync(applicationContext)
        return Result.success()
    }
}

object ServiceWatchdog {
    private const val WORK_NAME = "notifications-watchdog"

    /** Agenda o vigia uma vez; chamadas seguintes mantêm o já agendado (KEEP). */
    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<ServiceWatchdogWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** As notificações foram desligadas: não há por que acordar o app a cada 15 min. */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
