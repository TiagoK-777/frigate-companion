package io.github.frigatecompanion.ui.setup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.pluralStringResource
import io.github.frigatecompanion.data.CrashLog
import io.github.frigatecompanion.data.SavedFile
import io.github.frigatecompanion.data.SavedFiles
import io.github.frigatecompanion.ui.files.filesSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.AppLanguage
import io.github.frigatecompanion.Languages
import io.github.frigatecompanion.R
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.ui.components.CollapsingHeaderScaffold

/** Aba Ajustes: menu com uma entrada para cada grupo de configurações. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenConnection: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenBackup: () -> Unit,
) {
    val context = LocalContext.current
    val settings by context.container.settings.state.collectAsStateWithLifecycle()
    val usingLocal by context.container.addresses.usingLocal.collectAsStateWithLifecycle()
    val notifications by context.container.notificationSettings.settings.collectAsStateWithLifecycle(null)
    val status by context.container.notificationStatus.collectAsStateWithLifecycle()
    val update by context.container.updates.state.collectAsStateWithLifecycle()
    val updatePrefs by context.container.updates.prefs.collectAsStateWithLifecycle(null)
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    val language = remember { Languages.current(context) }
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    // Quantas falhas o app gravou (lido do disco fora da thread principal).
    val crashCount by produceState(0) { value = withContext(Dispatchers.IO) { CrashLog.list(context).size } }

    val savedFiles by produceState<List<SavedFile>?>(null) { value = SavedFiles.list(context) }
    val lockPrefs by context.container.appLock.prefs.collectAsStateWithLifecycle()

    if (choosingLanguage) {
        LanguageDialog(
            selected = language,
            onDismiss = { choosingLanguage = false },
            onSelect = {
                choosingLanguage = false
                if (it != language) context.findActivity()?.let { activity -> Languages.set(activity, it) }
            },
        )
    }

    CollapsingHeaderScaffold(
        header = { TopAppBar(windowInsets = WindowInsets(0), title = { Text(stringResource(R.string.tab_settings)) }) },
    ) {
        LazyColumn(Modifier.fillMaxSize()) {
            item(key = "connection") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_connection)) },
                    supportingContent = {
                        // Mostra o endereço em uso: o local, quando o celular está na rede de casa.
                        val inUse = settings?.let { if (usingLocal) it.withLocalAddress() else it }
                        OneLine(inUse?.baseUrl?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_not_configured))
                    },
                    leadingContent = { Icon(Icons.Filled.Dns, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenConnection),
                )
            }
            item(key = "status") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_status)) },
                    supportingContent = { OneLine(stringResource(R.string.settings_status_desc)) },
                    leadingContent = { Icon(Icons.Filled.MonitorHeart, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenStatus),
                )
            }
            item(key = "notifications") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_notifications)) },
                    supportingContent = {
                        OneLine(if (notifications?.enabled == true) status.text else stringResource(R.string.status_off))
                    },
                    leadingContent = { Icon(Icons.Filled.NotificationsActive, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenNotifications),
                )
            }
            item(key = "files") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_files)) },
                    supportingContent = {
                        OneLine(savedFiles?.takeIf { it.isNotEmpty() }?.let { filesSummary(it) } ?: stringResource(R.string.settings_files_desc))
                    },
                    leadingContent = { Icon(Icons.Filled.PermMedia, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenFiles),
                )
            }
            item(key = "language") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = { OneLine(languageName(language)) },
                    leadingContent = { Icon(Icons.Filled.Language, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = { choosingLanguage = true }),
                )
            }
            item(key = "security") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_security)) },
                    supportingContent = {
                        OneLine(
                            stringResource(if (lockPrefs?.enabled == true) R.string.settings_security_on else R.string.settings_security_off),
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenSecurity),
                )
            }
            item(key = "backup") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_backup)) },
                    supportingContent = { OneLine(stringResource(R.string.settings_backup_desc)) },
                    leadingContent = { Icon(Icons.Filled.SettingsBackupRestore, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenBackup),
                )
            }
            item(key = "updates") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_updates)) },
                    supportingContent = {
                        val available = update.available
                        if (available != null) {
                            Text(
                                stringResource(R.string.update_available, available.version.toString()),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            OneLine(
                                updatePrefs?.let { p ->
                                    stringResource(
                                        if (p.autoCheck) R.string.settings_updates_auto else R.string.settings_updates_manual,
                                        stringResource(p.channel.label),
                                    )
                                } ?: "GitHub Releases",
                            )
                        }
                    },
                    leadingContent = { Icon(Icons.Filled.SystemUpdate, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenUpdates),
                )
            }
            item(key = "diagnostics") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_diagnostics)) },
                    supportingContent = {
                        OneLine(
                            if (crashCount > 0) pluralStringResource(R.plurals.diagnostics_crash_count, crashCount, crashCount)
                            else stringResource(R.string.settings_diagnostics_desc),
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.BugReport, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenDiagnostics),
                )
            }
            item(key = "about") {
                ListItem(
                    headlineContent = { Text("Frigate Companion") },
                    supportingContent = {
                        // O aviso vem antes: em builds locais a versão é longa e pode ser cortada.
                        OneLine(version?.let { stringResource(R.string.about_unofficial_version, it) } ?: stringResource(R.string.about_unofficial))
                    },
                    leadingContent = { Icon(Icons.Filled.Info, contentDescription = null) },
                )
            }
        }
    }
}

/**
 * Texto de apoio numa linha só: com duas linhas o ListItem vira de três linhas e o Material 3
 * prende ícone e seta no topo, desalinhando com as outras entradas do menu.
 */
@Composable
private fun OneLine(text: String) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun languageName(language: AppLanguage): String =
    language.nativeName ?: stringResource(R.string.language_system)

/** Idioma do app: segue o sistema ou um dos idiomas traduzidos. */
@Composable
private fun LanguageDialog(selected: AppLanguage, onDismiss: () -> Unit, onSelect: (AppLanguage) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            Column(Modifier.selectableGroup()) {
                AppLanguage.entries.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .selectable(selected = option == selected, role = Role.RadioButton) { onSelect(option) },
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(languageName(option), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
