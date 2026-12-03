package io.github.frigatecompanion.ui.setup

import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.UpdateChannel
import io.github.frigatecompanion.data.plainReleaseNotes
import io.github.frigatecompanion.notify.Notifier
import kotlinx.coroutines.launch
import java.util.Locale

/** Atualizações pelo GitHub Releases: canal, verificação automática e instalação. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val updates = context.container.updates
    val scope = rememberCoroutineScope()
    val state by updates.state.collectAsStateWithLifecycle()
    val prefs by updates.prefs.collectAsStateWithLifecycle(null)
    var channelDialog by remember { mutableStateOf(false) }

    // A permissão de instalar muda fora do app: confere de novo sempre que a tela volta.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    val canInstall = remember(resumes) { updates.canInstall() }

    // Com a verificação automática ligada, abrir a tela já consulta o GitHub.
    LaunchedEffect(prefs?.autoCheck) {
        if (prefs?.autoCheck == true && state.available == null && !state.checking) updates.check()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(R.string.settings_updates)) },
            )
        },
    ) { padding ->
        val p = prefs
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        ) {
            val available = state.available
            item(key = "status") {
                ListItem(
                    headlineContent = {
                        Text(
                            when {
                                available != null -> stringResource(R.string.update_available, available.version.toString())
                                state.checking -> stringResource(R.string.update_checking)
                                else -> stringResource(R.string.update_none)
                            },
                        )
                    },
                    supportingContent = {
                        Text(
                            listOfNotNull(
                                stringResource(R.string.update_installed, state.installed?.toString() ?: stringResource(R.string.unknown)),
                                p?.lastCheck?.takeIf { it > 0 }?.let { stringResource(R.string.update_checked_at, Notifier.formatClock(it)) },
                            ).joinToString(" · "),
                        )
                    },
                    leadingContent = {
                        when {
                            state.checking -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            available != null -> Icon(Icons.Filled.SystemUpdate, contentDescription = null)
                            else -> Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        }
                    },
                    trailingContent = {
                        IconButton(onClick = { scope.launch { updates.check() } }, enabled = !state.checking) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.update_check_now))
                        }
                    },
                )
            }
            state.error?.let { error ->
                item(key = "error") {
                    Banner(icon = Icons.Filled.ErrorOutline, title = stringResource(R.string.update_error_title), subtitle = error, onClick = null)
                }
            }
            if (available != null) {
                if (updates.isDebugSigned) {
                    item(key = "warn-debug") {
                        Banner(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(R.string.update_debug_title),
                            subtitle = stringResource(R.string.update_debug_desc),
                            onClick = null,
                        )
                    }
                } else if (!canInstall) {
                    item(key = "warn-install") {
                        Banner(
                            icon = Icons.Filled.WarningAmber,
                            title = stringResource(R.string.update_allow_install),
                            subtitle = stringResource(R.string.update_allow_install_desc),
                            onClick = {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            },
                        )
                    }
                }
                item(key = "install") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val progress = state.progress
                        when {
                            progress != null -> {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                Text(
                                    stringResource(R.string.update_downloading, (progress * 100).toInt()),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            state.installing -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(
                                    stringResource(R.string.update_waiting_confirmation),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            else -> Button(
                                onClick = { scope.launch { updates.downloadAndInstall() } },
                                enabled = canInstall && !updates.isDebugSigned,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    if (available.apkSize > 0) {
                                        stringResource(R.string.update_download_install_size, available.apkSize / 1_048_576.0)
                                    } else {
                                        stringResource(R.string.update_download_install)
                                    },
                                )
                            }
                        }
                    }
                }
                val notes = plainReleaseNotes(available.notes)
                if (notes.isNotEmpty()) {
                    item(key = "h-notes") { Header(stringResource(R.string.update_whats_new, available.tag)) }
                    item(key = "notes") {
                        Text(
                            notes,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                available.pageUrl?.let { url ->
                    item(key = "page") {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.update_view_github)) },
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                            modifier = Modifier.clickable(role = Role.Button) {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                        )
                    }
                }
            }

            if (p != null) {
                item(key = "h-settings") { Header(stringResource(R.string.tab_settings)) }
                item(key = "auto") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.update_auto_check)) },
                        supportingContent = { Text(stringResource(R.string.update_auto_check_desc)) },
                        leadingContent = { Icon(Icons.Filled.Update, contentDescription = null) },
                        trailingContent = { Switch(checked = p.autoCheck, onCheckedChange = null) },
                        modifier = Modifier.toggleable(value = p.autoCheck, role = Role.Switch) { on ->
                            scope.launch { updates.setAutoCheck(on) }
                        },
                    )
                }
                item(key = "channel") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.update_channel)) },
                        supportingContent = { Text(stringResource(R.string.label_value, stringResource(p.channel.label), stringResource(p.channel.description))) },
                        leadingContent = { Icon(Icons.Filled.Science, contentDescription = null) },
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        },
                        modifier = Modifier.clickable(role = Role.Button) { channelDialog = true },
                    )
                }
                item(key = "footnote") {
                    Text(
                        stringResource(R.string.update_footnote),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        if (channelDialog && p != null) {
            AlertDialog(
                onDismissRequest = { channelDialog = false },
                title = { Text(stringResource(R.string.update_channel_title)) },
                text = {
                    Column(Modifier.selectableGroup()) {
                        UpdateChannel.entries.forEach { channel ->
                            ListItem(
                                headlineContent = { Text(stringResource(channel.label)) },
                                supportingContent = { Text(stringResource(channel.description)) },
                                leadingContent = { RadioButton(selected = channel == p.channel, onClick = null) },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .selectable(selected = channel == p.channel, role = Role.RadioButton) {
                                        channelDialog = false
                                        scope.launch { updates.setChannel(channel) }
                                    },
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { channelDialog = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Banner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            headlineColor = MaterialTheme.colorScheme.onErrorContainer,
            supportingColor = MaterialTheme.colorScheme.onErrorContainer,
            leadingIconColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    )
}
