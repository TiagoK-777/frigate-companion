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
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Timer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.frigatecompanion.data.AppLockPrefs
import io.github.frigatecompanion.ui.lock.AuthResult
import io.github.frigatecompanion.ui.lock.authenticate
import io.github.frigatecompanion.ui.lock.canUseAppLock
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.pluralStringResource
import io.github.frigatecompanion.data.CrashLog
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
) {
    val context = LocalContext.current
    val settings by context.container.settings.state.collectAsStateWithLifecycle()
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

    val appLock = context.container.appLock
    val lockPrefs by appLock.prefs.collectAsStateWithLifecycle()
    var choosingLockTimeout by rememberSaveable { mutableStateOf(false) }
    // Revisto a cada volta à tela: o usuário pode ter criado ou removido o bloqueio de tela do celular.
    var lockAvailable by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        lockAvailable = canUseAppLock(context)
        onPauseOrDispose {}
    }
    val confirmTitle = stringResource(R.string.app_lock_confirm_title)

    if (choosingLockTimeout) {
        LockTimeoutDialog(
            selected = lockPrefs?.timeoutSeconds ?: AppLockPrefs.DEFAULT_TIMEOUT,
            onDismiss = { choosingLockTimeout = false },
            onSelect = {
                choosingLockTimeout = false
                appLock.setTimeout(it)
            },
        )
    }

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
                        OneLine(settings?.baseUrl?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_not_configured))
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
            item(key = "language") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = { OneLine(languageName(language)) },
                    leadingContent = { Icon(Icons.Filled.Language, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = { choosingLanguage = true }),
                )
            }
            item(key = "app_lock") {
                val enabled = lockPrefs?.enabled == true
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_lock)) },
                    supportingContent = {
                        OneLine(
                            stringResource(
                                if (lockAvailable || enabled) R.string.app_lock_desc else R.string.app_lock_unavailable,
                            ),
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Fingerprint, contentDescription = null) },
                    trailingContent = { Switch(checked = enabled, onCheckedChange = null, enabled = lockAvailable || enabled) },
                    // Ligar e desligar pedem a digital: confirma que ela funciona e que é o dono do celular.
                    modifier = Modifier.toggleable(
                        value = enabled,
                        enabled = lockPrefs != null && (lockAvailable || enabled),
                        role = Role.Switch,
                    ) { on ->
                        authenticate(context, confirmTitle) { result ->
                            when (result) {
                                AuthResult.Success -> appLock.setEnabled(on)
                                AuthResult.Unavailable -> {
                                    lockAvailable = false
                                    if (!on) appLock.setEnabled(false)
                                }
                                else -> Unit
                            }
                        }
                    },
                )
            }
            if (lockPrefs?.enabled == true) {
                item(key = "app_lock_timeout") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.app_lock_timeout)) },
                        supportingContent = { OneLine(lockTimeoutLabel(lockPrefs?.timeoutSeconds ?: AppLockPrefs.DEFAULT_TIMEOUT)) },
                        leadingContent = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = { choosingLockTimeout = true }),
                    )
                }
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

@Composable
private fun lockTimeoutLabel(seconds: Int): String =
    if (seconds == 0) stringResource(R.string.app_lock_immediately)
    else pluralStringResource(R.plurals.app_lock_minutes, seconds / 60, seconds / 60)

/** Quanto tempo o app pode ficar em segundo plano antes de pedir a digital de novo. */
@Composable
private fun LockTimeoutDialog(selected: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_lock_timeout)) },
        text = {
            Column(Modifier.selectableGroup()) {
                AppLockPrefs.TIMEOUT_OPTIONS.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .selectable(selected = option == selected, role = Role.RadioButton) { onSelect(option) },
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(lockTimeoutLabel(option), modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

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
