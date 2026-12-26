package io.github.frigatecompanion.ui.setup

import android.app.ApplicationExitInfo
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.CrashEntry
import io.github.frigatecompanion.data.CrashLog
import io.github.frigatecompanion.data.ExitRecord
import io.github.frigatecompanion.data.IssueDraft
import io.github.frigatecompanion.data.buildIssueDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Texto aberto no visualizador: título e conteúdo (relatório ou rastro). */
private data class Report(val title: String, val text: String, val issueTitle: String)

/**
 * Diagnóstico: falhas gravadas pelo próprio app (com a pilha completa) e o histórico de
 * encerramentos que o Android guarda (falha, ANR, falta de memória, parada forçada...).
 * Nada sai do aparelho sem o usuário compartilhar ou abrir uma issue (que ele revisa no GitHub).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var crashes by remember { mutableStateOf<List<CrashEntry>?>(null) }
    var exits by remember { mutableStateOf<List<ExitRecord>>(emptyList()) }
    var open by remember { mutableStateOf<Report?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        val (list, history) = withContext(Dispatchers.IO) { CrashLog.list(context) to CrashLog.exitHistory(context) }
        // O estado só muda na thread principal: gravado na de IO, a lista podia mudar no meio da
        // medição e derrubar o app (IndexOutOfBoundsException na LazyColumn).
        crashes = list
        exits = history
    }

    // A falha gravada mais recente vai junto quando a issue não é sobre uma específica.
    fun reportIssue(report: Report?) {
        scope.launch {
            val draft = withContext(Dispatchers.IO) {
                val text = report?.text ?: crashes?.firstOrNull()?.let { runCatching { it.file.readText() }.getOrNull() }
                buildIssueDraft(context, context.container.settings.current, report?.issueTitle.orEmpty(), text, exits)
            }
            openIssue(context, draft)
        }
    }

    open?.let { report ->
        ReportDialog(report, onReportIssue = { reportIssue(report) }, onDismiss = { open = null })
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.diagnostics_clear_title)) },
            text = { Text(stringResource(R.string.diagnostics_clear_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch {
                        withContext(Dispatchers.IO) { CrashLog.clear(context) }
                        reload++
                    }
                }) { Text(stringResource(R.string.diagnostics_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(R.string.settings_diagnostics)) },
                actions = {
                    if (!crashes.isNullOrEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.diagnostics_clear))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            item(key = "report_issue") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.diagnostics_issue)) },
                    supportingContent = { Text(stringResource(R.string.diagnostics_issue_desc)) },
                    leadingContent = { Icon(Icons.Filled.Feedback, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    modifier = Modifier.clickable(role = Role.Button) { reportIssue(null) },
                )
            }
            item(key = "crashes_header") { SectionHeader(stringResource(R.string.diagnostics_crashes)) }
            val list = crashes
            if (list != null && list.isEmpty()) {
                item(key = "crashes_empty") { Hint(stringResource(R.string.diagnostics_no_crashes)) }
            }
            items(list.orEmpty(), key = { it.file.name }) { crash ->
                ListItem(
                    headlineContent = { Text(formatDateTime(crash.time)) },
                    supportingContent = {
                        Text(crash.title.ifEmpty { stringResource(R.string.unknown) }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    leadingContent = { Icon(Icons.Filled.BugReport, contentDescription = null) },
                    modifier = Modifier.clickable {
                        scope.launch {
                            val text = withContext(Dispatchers.IO) { runCatching { crash.file.readText() }.getOrDefault("") }
                            open = Report(formatDateTime(crash.time), text, issueTitle = "Crash: ${crash.title}")
                        }
                    },
                )
            }

            item(key = "exits_header") { SectionHeader(stringResource(R.string.diagnostics_exits)) }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                item(key = "exits_unsupported") { Hint(stringResource(R.string.diagnostics_exits_unsupported)) }
            } else {
                item(key = "exits_hint") { Hint(stringResource(R.string.diagnostics_exits_hint)) }
                items(exits) { exit ->
                    val reason = exitReasonLabel(exit.reason)
                    ListItem(
                        headlineContent = { Text(reason) },
                        supportingContent = {
                            Text(
                                listOfNotNull(formatDateTime(exit.time), exit.description?.takeIf { it.isNotBlank() })
                                    .joinToString(" · "),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingContent = {
                            val failure = exit.hasTrace || exit.reason == ApplicationExitInfo.REASON_CRASH
                            Icon(if (failure) Icons.Filled.BugReport else Icons.Filled.PowerSettingsNew, contentDescription = null)
                        },
                        modifier = if (exit.hasTrace) {
                            Modifier.clickable {
                                scope.launch {
                                    val trace = withContext(Dispatchers.IO) { CrashLog.exitTrace(exit) }
                                    if (trace == null) {
                                        Toast.makeText(context, R.string.diagnostics_no_trace, Toast.LENGTH_SHORT).show()
                                    } else {
                                        open = Report(
                                            title = "$reason · ${formatDateTime(exit.time)}",
                                            text = trace,
                                            // Em inglês, como o resto da issue.
                                            issueTitle = if (exit.reason == ApplicationExitInfo.REASON_ANR) "ANR" else "Native crash",
                                        )
                                    }
                                }
                            }
                        } else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Relatório em fonte monoespaçada, rolável nos dois sentidos, com copiar, compartilhar e abrir issue. */
@Composable
private fun ReportDialog(report: Report, onReportIssue: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(report.title) },
        text = {
            SelectionContainer {
                Text(
                    report.text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    softWrap = false,
                    modifier = Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Frigate Companion · ${report.title}")
                    .putExtra(Intent.EXTRA_TEXT, report.text)
                context.startActivity(Intent.createChooser(send, null))
            }) { Text(stringResource(R.string.share)) }
        },
        dismissButton = {
            TextButton(onClick = onReportIssue) { Text(stringResource(R.string.diagnostics_issue_short)) }
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Frigate Companion", report.text))
                // O Android 13+ já mostra a própria confirmação ao copiar.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.diagnostics_copied, Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.diagnostics_copy)) }
        },
    )
}

private fun openIssue(context: Context, draft: IssueDraft) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(draft.url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.diagnostics_no_browser, Toast.LENGTH_LONG).show()
        return
    }
    // Não coube inteiro no endereço: o texto completo fica pronto para colar.
    draft.fullReport?.let {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Frigate Companion", it))
        Toast.makeText(context, R.string.diagnostics_issue_copied, Toast.LENGTH_LONG).show()
    }
}

private fun formatDateTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.getDefault()))

@Composable
private fun exitReasonLabel(reason: Int): String = stringResource(
    when (reason) {
        ApplicationExitInfo.REASON_CRASH -> R.string.exit_reason_crash
        ApplicationExitInfo.REASON_CRASH_NATIVE -> R.string.exit_reason_crash_native
        ApplicationExitInfo.REASON_ANR -> R.string.exit_reason_anr
        ApplicationExitInfo.REASON_LOW_MEMORY -> R.string.exit_reason_low_memory
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> R.string.exit_reason_resources
        ApplicationExitInfo.REASON_USER_REQUESTED -> R.string.exit_reason_user_requested
        ApplicationExitInfo.REASON_USER_STOPPED -> R.string.exit_reason_user_stopped
        ApplicationExitInfo.REASON_EXIT_SELF -> R.string.exit_reason_exit_self
        ApplicationExitInfo.REASON_SIGNALED -> R.string.exit_reason_signaled
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> R.string.exit_reason_dependency
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> R.string.exit_reason_permission
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> R.string.exit_reason_init_failure
        ApplicationExitInfo.REASON_FREEZER -> R.string.exit_reason_freezer
        else -> R.string.exit_reason_other
    },
)
