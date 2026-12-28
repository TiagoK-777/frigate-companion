package io.github.frigatecompanion.data

import android.content.Context
import io.github.frigatecompanion.Languages
import io.github.frigatecompanion.notify.NotificationController
import io.github.frigatecompanion.update.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

/** Reúne os repositórios para exportar e aplicar um backup de ajustes completo. */
class SettingsBackupManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val notifications: NotificationSettingsRepository,
    private val updates: UpdateManager,
) {

    suspend fun exportJson(): String = withContext(Dispatchers.IO) {
        val general = settings.exportGeneral().let { g ->
            val u = updates.currentPrefs()
            g.copy(
                updateAutoCheck = u.autoCheck,
                updateChannel = u.channel,
                language = Languages.current(context).tag,
            )
        }
        SettingsBackupCodec.encode(
            SettingsBackup(
                createdAt = System.currentTimeMillis(),
                connection = settings.current,
                notifications = notifications.current(),
                general = general,
            ),
        )
    }

    suspend fun decode(input: InputStream): SettingsBackup =
        withContext(Dispatchers.IO) { SettingsBackupCodec.decode(input) }

    /**
     * Aplica tudo o que veio no backup. Senhas e bloqueio do app continuam os deste aparelho.
     * Quem chama deve aplicar o idioma depois, numa Activity (pode recriar a tela).
     */
    suspend fun apply(backup: SettingsBackup) {
        val sanitized = backup.sanitized()
        // save() atualiza a memória e o DataStore (endereço local e FrigateApi reagem a settings.state).
        settings.save(sanitized.mergedConnection(settings.current))
        settings.importGeneral(sanitized.general)
        notifications.update { sanitized.notifications.copy(pausedUntil = 0L) }
        updates.importPrefs(sanitized.general.updateAutoCheck, sanitized.general.updateChannel)
        // Sobe ou para o serviço de notificações conforme o enabled importado.
        NotificationController.sync(context)
    }
}
