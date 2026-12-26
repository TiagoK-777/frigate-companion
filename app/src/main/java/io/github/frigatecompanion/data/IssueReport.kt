package io.github.frigatecompanion.data

import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import io.github.frigatecompanion.update.UpdateManager
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Página "nova issue" do GitHub já preenchida. [fullReport] só vem quando o relatório não coube
 * inteiro no endereço: é o texto completo (também sem dados pessoais) para o usuário colar.
 */
data class IssueDraft(val url: String, val fullReport: String?)

/**
 * Monta a issue com aparelho, versões, [report] (falha ou rastro; null = nenhum) e os últimos
 * encerramentos. A issue é pública: endereços, IPs e e-mails são trocados por marcadores.
 * O texto é em inglês, como o do relatório de falha: vai para o GitHub, não para a interface.
 */
fun buildIssueDraft(
    context: Context,
    settings: ConnectionSettings,
    title: String,
    report: String?,
    exits: List<ExitRecord>,
): IssueDraft {
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    val hosts = listOfNotNull(settings.host, settings.copy(baseUrl = settings.localUrl).host)
    val environment = listOf(
        "App: ${version ?: "?"}",
        "Device: ${Build.MANUFACTURER} ${Build.MODEL}",
        "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    )
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)
    val closures = exits.take(MAX_EXITS).map { exit ->
        listOfNotNull(date.format(Date(exit.time)), exitReasonName(exit.reason), exit.description?.takeIf { it.isNotBlank() })
            .joinToString(" · ").let { redact(it, hosts).take(MAX_EXIT_CHARS) }
    }
    return issueDraft(
        baseUrl = "https://github.com/${UpdateManager.REPOSITORY}/issues/new",
        title = redact(title, hosts),
        environment = environment,
        report = report?.let { redact(it, hosts) },
        closures = closures,
    )
}

private const val MAX_EXITS = 5
private const val MAX_EXIT_CHARS = 120
private const val MAX_TITLE_CHARS = 100

/**
 * Tamanho máximo do endereço. Sem login, o GitHub passa pela tela de entrada e codifica tudo de
 * novo: medido em dez/2026, acima de uns 5.500 caracteres ele começa a responder com erro.
 */
internal const val MAX_ISSUE_URL = 5_000

internal fun issueDraft(
    baseUrl: String,
    title: String,
    environment: List<String>,
    report: String?,
    closures: List<String>,
): IssueDraft {
    val shortTitle = title.lineSequence().firstOrNull().orEmpty().take(MAX_TITLE_CHARS)
    fun url(text: String?, shortened: Boolean): String {
        val body = buildString {
            appendLine("**What happened?**")
            appendLine("<!-- What were you doing? English, español or português. -->")
            appendLine()
            appendLine()
            appendLine("**Environment**")
            environment.forEach { appendLine("- $it") }
            if (text != null) {
                appendLine()
                appendLine(if (shortened) "**Report** (shortened)" else "**Report**")
                appendLine("```")
                appendLine(text)
                appendLine("```")
            }
            if (closures.isNotEmpty()) {
                appendLine()
                appendLine("**Recent app closures (Android)**")
                closures.forEach { appendLine("- $it") }
            }
        }
        return "$baseUrl?title=${encode(shortTitle)}&body=${encode(body)}"
    }

    val full = report?.trim()?.takeIf { it.isNotEmpty() }
    url(full, false).let { if (full == null || it.length <= MAX_ISSUE_URL) return IssueDraft(it, null) }
    checkNotNull(full)
    // Primeiro menos linhas por bloco, para as "Caused by" do fim continuarem; só depois corta o fim.
    val main = mainThread(full)
    for (frames in listOf(40, 20, 10, 5)) {
        url(limitFrames(main, frames), true).let { if (it.length <= MAX_ISSUE_URL) return IssueDraft(it, full) }
    }
    var text = limitFrames(main, 5)
    while (text.isNotEmpty() && url(text, true).length > MAX_ISSUE_URL) text = text.dropLast(maxOf(1, text.length / 20))
    // O corte não pode deixar metade de um par substituto (emoji) no fim.
    return IssueDraft(url(text.trimEnd { it.isHighSurrogate() }, true), full)
}

private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

/** Rastro de ANR traz todas as threads: ficam o cabeçalho e a principal, que é a que travou. */
internal fun mainThread(report: String): String {
    val start = report.indexOf("\"main\" ")
    if (start < 0) return report
    val header = report.substring(0, start).lineSequence().filter { it.isNotBlank() }.take(3).joinToString("\n")
    return "$header\n\n${report.substring(start).substringBefore("\n\n")}".trim()
}

/** No máximo [max] linhas de pilha seguidas; o resto de cada bloco vira "... N more lines". */
internal fun limitFrames(report: String, max: Int): String = buildString {
    var run = 0
    fun close() {
        if (run > max) appendLine("\t... ${run - max} more lines")
        run = 0
    }
    report.lineSequence().forEach { line ->
        val text = line.trimStart()
        if (line != text && (text.startsWith("at ") || text.startsWith("native: "))) {
            if (++run <= max) appendLine(line)
        } else {
            close()
            appendLine(line)
        }
    }
    close()
}.trimEnd()

private val URL_PATTERN = Regex("""\b[a-z][a-z0-9+.-]*://[^\s"'<>)]+""", RegexOption.IGNORE_CASE)
private val RESOLVE_PATTERN = Regex("""(resolve host:? )"[^"]*"""")
private val EMAIL_PATTERN = Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""")
private val IPV4_PATTERN = Regex("""\b\d{1,3}(\.\d{1,3}){3}\b""")
private val IPV6_PATTERN = Regex("""(?<![\w:])(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{0,4}(?![\w:])""", RegexOption.IGNORE_CASE)

/** Tira do texto o que identifica o servidor ou a pessoa, e os bytes que não são texto. */
internal fun redact(text: String, hosts: List<String>): String {
    var result = text.filter { it == '\n' || it == '\t' || (!it.isISOControl() && it != '\uFFFD') }
        .replace(URL_PATTERN, "<url>")
        .replace(RESOLVE_PATTERN, "$1<server>")
        .replace(EMAIL_PATTERN, "<email>")
    hosts.filter { it.isNotBlank() }.forEach { result = result.replace(it, "<server>", ignoreCase = true) }
    return result.replace(IPV4_PATTERN, "<ip>").replace(IPV6_PATTERN, "<ip>")
}

private fun exitReasonName(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_ANR -> "ANR"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource usage"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "user requested"
    ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
    ApplicationExitInfo.REASON_EXIT_SELF -> "exit self"
    ApplicationExitInfo.REASON_SIGNALED -> "signaled"
    else -> "other ($reason)"
}
