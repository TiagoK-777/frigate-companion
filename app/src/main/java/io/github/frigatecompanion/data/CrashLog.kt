package io.github.frigatecompanion.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Uma falha gravada pelo [CrashLog]. */
data class CrashEntry(val file: File, val time: Long, val title: String)

/** Um encerramento do processo segundo o Android (`ApplicationExitInfo`, Android 11+). */
data class ExitRecord(
    val time: Long,
    val reason: Int,
    val description: String?,
    val importance: Int,
    val hasTrace: Boolean,
    internal val info: Any? = null,
)

/**
 * Registro local de falhas: guarda a pilha de cada exceção não tratada num arquivo dentro do app,
 * sem enviar nada para lugar nenhum. O usuário vê e compartilha pela tela de diagnóstico.
 * O release é ofuscado pelo R8: a versão no cabeçalho diz qual `mapping.txt` usar no retrace.
 */
object CrashLog {
    private const val DIR = "crashes"
    private const val PREFIX = "crash-"
    private const val SUFFIX = ".txt"

    /** Quantas falhas manter; as mais antigas são apagadas. */
    const val KEEP = 10

    /** Limite ao ler o rastro de um ANR ou falha nativa, que pode ser enorme. */
    private const val MAX_TRACE_CHARS = 256 * 1024

    private fun dir(context: Context) = File(context.filesDir, DIR)

    /** Instala o handler de exceções; o anterior (o do sistema) continua sendo chamado depois. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread.name, error) }
            if (previous != null) previous.uncaughtException(thread, error) else Runtime.getRuntime().halt(10)
        }
    }

    private fun write(context: Context, thread: String, error: Throwable) {
        val now = System.currentTimeMillis()
        val (versionName, versionCode) = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            (info.versionName ?: "?") to info.longVersionCode
        }.getOrDefault("?" to 0L)
        val report = buildCrashReport(
            time = now,
            versionName = versionName,
            versionCode = versionCode,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            android = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            thread = thread,
            stackTrace = stackTraceOf(error),
        )
        val dir = dir(context).apply { mkdirs() }
        File(dir, "$PREFIX$now$SUFFIX").writeText(report)
        filesToPrune(dir.list()?.toList().orEmpty(), KEEP).forEach { File(dir, it).delete() }
    }

    /** Falhas gravadas, da mais recente para a mais antiga. Lê arquivos: chamar fora da thread principal. */
    fun list(context: Context): List<CrashEntry> =
        dir(context).listFiles().orEmpty()
            .mapNotNull { file -> timeFromName(file.name)?.let { file to it } }
            .sortedByDescending { it.second }
            .map { (file, time) -> CrashEntry(file, time, crashTitle(runCatching { file.readText() }.getOrDefault(""))) }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }

    /** Histórico de encerramentos do processo guardado pelo Android; vazio antes do Android 11. */
    fun exitHistory(context: Context, max: Int = 20): List<ExitRecord> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val manager = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, max) }
            .getOrDefault(emptyList())
            .map { info ->
                ExitRecord(
                    time = info.timestamp,
                    reason = info.reason,
                    description = info.description,
                    importance = info.importance,
                    hasTrace = info.reason == ApplicationExitInfo.REASON_ANR ||
                        info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE,
                    info = info,
                )
            }
    }

    /** Rastro do ANR ou da falha nativa, quando o Android guardou; lê arquivo, fora da thread principal. */
    fun exitTrace(record: ExitRecord): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val info = record.info as? ApplicationExitInfo ?: return null
        return runCatching {
            info.traceInputStream?.bufferedReader()?.use { reader ->
                val buffer = CharArray(MAX_TRACE_CHARS)
                val read = reader.read(buffer)
                if (read <= 0) null else String(buffer, 0, read)
            }
        }.getOrNull()
    }

    private fun stackTraceOf(error: Throwable): String {
        val writer = StringWriter()
        PrintWriter(writer).use { error.printStackTrace(it) }
        return writer.toString()
    }

    internal fun timeFromName(name: String): Long? =
        name.takeIf { it.startsWith(PREFIX) && it.endsWith(SUFFIX) }
            ?.removePrefix(PREFIX)?.removeSuffix(SUFFIX)?.toLongOrNull()

    /** Arquivos a apagar para sobrarem só os [keep] mais recentes (ignora o que não for falha). */
    internal fun filesToPrune(names: List<String>, keep: Int): List<String> =
        names.mapNotNull { name -> timeFromName(name)?.let { name to it } }
            .sortedByDescending { it.second }
            .drop(keep)
            .map { it.first }
}

/**
 * Texto do relatório. O cabeçalho fica em inglês de propósito: é feito para colar numa issue
 * do GitHub, não é texto da interface.
 */
internal fun buildCrashReport(
    time: Long,
    versionName: String,
    versionCode: Long,
    device: String,
    android: String,
    thread: String,
    stackTrace: String,
): String {
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date(time))
    return buildString {
        appendLine("Frigate Companion $versionName ($versionCode)")
        appendLine("Time: $date")
        appendLine("Device: $device")
        appendLine("Android: $android")
        appendLine("Thread: $thread")
        appendLine()
        append(stackTrace.trimEnd())
        appendLine()
    }
}

/** Primeira linha da pilha (ex.: `IllegalStateException: mensagem`), sem o pacote da classe. */
internal fun crashTitle(report: String): String {
    val line = report.substringAfter("\n\n", "").lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        ?: return ""
    val type = line.substringBefore(':')
    val message = line.substringAfter(':', "").trim()
    val simple = type.substringAfterLast('.')
    return if (message.isEmpty()) simple else "$simple: $message"
}
