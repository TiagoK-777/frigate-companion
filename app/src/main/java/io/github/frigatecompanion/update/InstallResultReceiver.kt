package io.github.frigatecompanion.update

import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import io.github.frigatecompanion.MainActivity
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.AppRelease
import io.github.frigatecompanion.notify.Notifier

/** Recebe o resultado da sessão do instalador do Android. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = context.container.updates
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Tela de confirmação do sistema ("Atualizar este app?").
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    updates.onInstallFinished(str(R.string.install_no_confirmation))
                }
            }
            // Com sucesso o processo é substituído pela versão nova; nada a fazer.
            PackageInstaller.STATUS_SUCCESS -> updates.onInstallFinished(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> updates.onInstallFinished(null)
            else -> updates.onInstallFinished(installError(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)))
        }
    }

    private fun installError(status: Int, message: String?): String = when (status) {
        PackageInstaller.STATUS_FAILURE_CONFLICT ->
            if (message?.contains("signatures", ignoreCase = true) == true) {
                str(R.string.update_signature_mismatch)
            } else {
                str(R.string.install_conflict)
            }
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> str(R.string.install_incompatible)
        PackageInstaller.STATUS_FAILURE_STORAGE -> str(R.string.install_storage)
        PackageInstaller.STATUS_FAILURE_BLOCKED -> str(R.string.install_blocked)
        PackageInstaller.STATUS_FAILURE_INVALID -> str(R.string.install_invalid)
        else -> message?.let { str(R.string.install_failed_detail, it) } ?: str(R.string.install_failed)
    }
}

/** Notificação "versão nova disponível". */
object UpdateNotifier {
    private const val CHANNEL = "updates"
    private const val ID = 2

    fun show(context: Context, release: AppRelease) {
        if (!Notifier.canPost(context)) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, str(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = str(R.string.channel_updates_desc)
            },
        )
        val open = PendingIntent.getActivity(
            context,
            ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_UPDATES),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(str(R.string.update_available, release.version.toString()))
            .setContentText(str(if (release.preRelease) R.string.update_tap_beta else R.string.update_tap))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
        } catch (e: SecurityException) {
            // Permissão retirada: o aviso continua em Ajustes > Atualizações.
        }
    }
}
