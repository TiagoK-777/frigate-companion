package io.github.frigatecompanion.ui.setup

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.AppLockPrefs
import io.github.frigatecompanion.ui.lock.AuthResult
import io.github.frigatecompanion.ui.lock.authenticate
import io.github.frigatecompanion.ui.lock.canUseAppLock

/** Ajustes > Segurança: bloqueio do app com digital ou bloqueio de tela. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appLock = context.container.appLock
    val lockPrefs by appLock.prefs.collectAsStateWithLifecycle()
    val enabled = lockPrefs?.enabled == true
    var choosingTimeout by rememberSaveable { mutableStateOf(false) }
    // Revisto a cada volta à tela: o usuário pode ter criado ou removido o bloqueio de tela do celular.
    var lockAvailable by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        lockAvailable = canUseAppLock(context)
        onPauseOrDispose {}
    }
    val confirmTitle = stringResource(R.string.app_lock_confirm_title)

    if (choosingTimeout) {
        LockTimeoutDialog(
            selected = lockPrefs?.timeoutSeconds ?: AppLockPrefs.DEFAULT_TIMEOUT,
            onDismiss = { choosingTimeout = false },
            onSelect = {
                choosingTimeout = false
                appLock.setTimeout(it)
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
                title = { Text(stringResource(R.string.settings_security)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            item(key = "app_lock") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_lock)) },
                    supportingContent = {
                        Text(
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
            if (enabled) {
                item(key = "app_lock_timeout") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.app_lock_timeout)) },
                        supportingContent = { Text(lockTimeoutLabel(lockPrefs?.timeoutSeconds ?: AppLockPrefs.DEFAULT_TIMEOUT)) },
                        leadingContent = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = { choosingTimeout = true }),
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item(key = "recents_hint") {
                    Text(
                        stringResource(R.string.app_lock_recents_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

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
