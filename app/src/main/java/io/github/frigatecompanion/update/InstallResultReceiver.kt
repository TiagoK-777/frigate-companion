package io.github.frigatecompanion.update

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
                    updates.onInstallFinished("O Android não abriu a confirmação da instalação")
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
                UpdateManager.SIGNATURE_MISMATCH
            } else {
                "Conflito com a versão instalada (assinatura diferente ou versão mais antiga)"
            }
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Versão incompatível com este aparelho"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Sem espaço para instalar"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Instalação bloqueada pelo sistema"
        PackageInstaller.STATUS_FAILURE_INVALID -> "Arquivo de instalação inválido"
        else -> "A instalação falhou" + (message?.let { " ($it)" } ?: "")
    }
}

/** Notificação "versão nova disponível". */
object UpdateNotifier {
    private const val CHANNEL = "updates"
    private const val ID = 2

    fun show(context: Context, release: AppRelease) {
        if (!Notifier.canPost(context)) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Atualizações do app", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Aviso de versão nova do Frigate Companion no GitHub"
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
            .setContentTitle("Versão ${release.version} disponível")
            .setContentText(if (release.preRelease) "Versão beta · toque para atualizar" else "Toque para atualizar")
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
