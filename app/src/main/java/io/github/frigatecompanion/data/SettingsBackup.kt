package io.github.frigatecompanion.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Arquivo de backup das configurações do app (JSON). Não contém senhas nem o estado de
 * pausa das notificações: elas ficam de fora por segurança e por serem temporárias.
 */
@Serializable
data class SettingsBackup(
    /** Marca para reconhecer que o arquivo é um backup do app (obrigatório na validação). */
    val format: String = "",
    /** Versão do formato do backup, para saber abrir arquivos de versões futuras. */
    val version: Int = 0,
    /** Quando foi exportado (milissegundos Unix); só informativo. */
    val createdAt: Long = 0L,
    val connection: ConnectionSettings = ConnectionSettings(),
    val notifications: NotificationSettings = NotificationSettings(),
    val general: GeneralSettings = GeneralSettings(),
) {

    /** Aplica a conexão do backup mantendo as senhas já salvas aqui quando o servidor é o mesmo. */
    fun mergedConnection(current: ConnectionSettings): ConnectionSettings {
        val incoming = connection
        val sameServer = incoming.baseUrl.trimEnd('/') == current.baseUrl.trimEnd('/')
        return incoming.copy(
            baseUrl = incoming.baseUrl.trim(),
            localUrl = incoming.localUrl.trim(),
            password = if (sameServer) current.password else "",
            rtspPassword = if (sameServer) current.rtspPassword else "",
            usingLocal = false,
        )
    }

    /** Corrige valores fora da faixa (ex.: arquivo editado à mão) para não quebrar as telas. */
    fun sanitized(): SettingsBackup = copy(
        connection = connection.copy(
            baseUrl = connection.baseUrl.trim(),
            localUrl = connection.localUrl.trim(),
            rtspPort = connection.rtspPort.takeIf { it in 1..65535 } ?: ConnectionSettings.DEFAULT_RTSP_PORT,
        ),
        notifications = notifications.copy(
            quickPauseMinutes = notifications.quickPauseMinutes.coerceIn(1, 1440),
            cooldownMinutes = notifications.cooldownMinutes.coerceIn(0, 1440),
            offlineDelayMinutes = notifications.offlineDelayMinutes.coerceIn(1, 1440),
            awayDelayMinutes = notifications.awayDelayMinutes.coerceIn(0, 1440),
            cpuLimit = notifications.cpuLimit.coerceIn(1, 100),
            memLimit = notifications.memLimit.coerceIn(1, 100),
        ),
        general = general.copy(
            gridColumns = general.gridColumns.coerceIn(1, 2),
            cameraOrder = general.cameraOrder.filter { it.isNotBlank() }.distinct(),
        ),
    )
}

@Serializable
data class GeneralSettings(
    val gridColumns: Int = 1,
    val gridLayout: GridLayout = GridLayout.FOUR,
    val gridFill: Boolean = false,
    val cameraOrder: List<String> = emptyList(),
    val updateAutoCheck: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    /** tag de [io.github.frigatecompanion.AppLanguage] ("pt-BR", "en", "es") ou null = idioma do sistema. */
    val language: String? = null,
)

/** Motivo pelo qual o arquivo escolhido não pode ser importado. */
enum class BackupErrorReason { TOO_LARGE, NOT_JSON, WRONG_FORMAT, UNSUPPORTED_VERSION, IO }

class BackupException(val reason: BackupErrorReason, cause: Throwable? = null) : Exception(reason.name, cause)

/** Codifica e valida o JSON do backup sem depender do Android (testável na JVM). */
object SettingsBackupCodec {
    const val FORMAT = "io.github.frigatecompanion.settings"
    const val VERSION = 1
    /** Um backup real tem poucos KB; 1 MB já é de longe suficiente e evita estourar a memória. */
    const val MAX_BYTES = 1024 * 1024

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        // Um enum novo (ex.: modo de ao vivo criado depois) não invalida o backup inteiro: cai no padrão.
        coerceInputValues = true
    }

    fun encode(backup: SettingsBackup): String =
        json.encodeToString(SettingsBackup.serializer(), backup.sanitized().withMarker())

    fun decode(text: String): SettingsBackup {
        val parsed = try {
            json.decodeFromString(SettingsBackup.serializer(), text)
        } catch (e: IllegalArgumentException) {
            // SerializationException e require() de modelos inválidos chegam aqui.
            throw BackupException(BackupErrorReason.NOT_JSON, e)
        }
        if (parsed.format != FORMAT) throw BackupException(BackupErrorReason.WRONG_FORMAT)
        if (parsed.version !in 1..VERSION) throw BackupException(BackupErrorReason.UNSUPPORTED_VERSION)
        return parsed.sanitized()
    }

    /** Lê do arquivo escolhido no SAF sem carregar mais de [MAX_BYTES] na memória. */
    fun decode(input: InputStream): SettingsBackup {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        try {
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_BYTES) throw BackupException(BackupErrorReason.TOO_LARGE)
                out.write(buffer, 0, read)
            }
        } catch (e: IOException) {
            throw BackupException(BackupErrorReason.IO, e)
        }
        return decode(String(out.toByteArray(), StandardCharsets.UTF_8))
    }

    fun fileName(date: LocalDate = LocalDate.now()): String =
        "frigate-companion-settings-${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}.json"

    private fun SettingsBackup.withMarker(): SettingsBackup = copy(format = FORMAT, version = VERSION)
}
