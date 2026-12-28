package io.github.frigatecompanion.ui.setup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.AppLanguage
import io.github.frigatecompanion.Languages
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.BackupErrorReason
import io.github.frigatecompanion.data.BackupException
import io.github.frigatecompanion.data.SettingsBackup
import io.github.frigatecompanion.data.SettingsBackupCodec
import io.github.frigatecompanion.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.charset.StandardCharsets

/** Ajustes > Backup: exporta as configurações num JSON e importa de outro. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.container
    val manager = container.settingsBackup
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }

    var busy by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<SettingsBackup?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val json = manager.exportJson()
                    withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IOException("Sem stream de saída")
                        stream.use { it.write(json.toByteArray(StandardCharsets.UTF_8)) }
                    }
                    snackbarHost.showSnackbar(str(R.string.backup_export_done))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    snackbarHost.showSnackbar(str(R.string.backup_export_failed))
                } finally {
                    busy = false
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val backup = context.contentResolver.openInputStream(uri)?.use { manager.decode(it) }
                    if (backup != null) pendingImport = backup
                } catch (e: BackupException) {
                    snackbarHost.showSnackbar(str(e.reason.messageRes()))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    snackbarHost.showSnackbar(str(R.string.backup_error_io))
                } finally {
                    busy = false
                }
            }
        }
    }

    pendingImport?.let { backup ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingImport = null },
            title = { Text(stringResource(R.string.backup_import_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.backup_import_summary, backup.connection.baseUrl.ifBlank { "—" }))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.backup_import_password_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        pendingImport = null
                        scope.launch {
                            busy = true
                            try {
                                manager.apply(backup)
                                val current = container.settings.current
                                val needsPassword = current.username.isNotBlank() && current.password.isBlank()
                                snackbarHost.showSnackbar(
                                    str(if (needsPassword) R.string.backup_import_done_password else R.string.backup_import_done),
                                )
                                // Idioma por último: antes do Android 13 recria a activity.
                                val target = backup.general.language?.let { tag ->
                                    AppLanguage.entries.firstOrNull { it.tag == tag }
                                } ?: AppLanguage.SYSTEM
                                val activity = context.findActivity()
                                if (activity != null && target != Languages.current(context)) {
                                    Languages.set(activity, target)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                snackbarHost.showSnackbar(str(R.string.backup_import_failed))
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingImport = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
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
                title = { Text(stringResource(R.string.settings_backup)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                item(key = "info") {
                    Text(
                        stringResource(R.string.backup_info),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                item(key = "export") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.backup_export)) },
                        supportingContent = { Text(stringResource(R.string.backup_export_desc)) },
                        leadingContent = { Icon(Icons.Filled.FileUpload, contentDescription = null) },
                        modifier = Modifier.clickable(
                            enabled = !busy,
                            onClick = { exportLauncher.launch(SettingsBackupCodec.fileName()) },
                        ),
                    )
                }
                item(key = "import") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.backup_import)) },
                        supportingContent = { Text(stringResource(R.string.backup_import_desc)) },
                        leadingContent = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
                        // "*/*": provedores de arquivos às vezes marcam .json como text/plain ou octet-stream.
                        modifier = Modifier.clickable(
                            enabled = !busy,
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                        ),
                    )
                }
            }
        }
    }
}

@StringRes
private fun BackupErrorReason.messageRes(): Int = when (this) {
    BackupErrorReason.TOO_LARGE -> R.string.backup_error_too_large
    BackupErrorReason.NOT_JSON -> R.string.backup_error_not_json
    BackupErrorReason.WRONG_FORMAT -> R.string.backup_error_wrong_format
    BackupErrorReason.UNSUPPORTED_VERSION -> R.string.backup_error_version
    BackupErrorReason.IO -> R.string.backup_error_io
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
