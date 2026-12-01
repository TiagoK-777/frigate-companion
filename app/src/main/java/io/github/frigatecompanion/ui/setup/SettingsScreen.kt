package io.github.frigatecompanion.ui.setup

import androidx.compose.foundation.clickable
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

    CollapsingHeaderScaffold(
        header = { TopAppBar(windowInsets = WindowInsets(0), title = { Text("Ajustes") }) },
    ) {
        LazyColumn(Modifier.fillMaxSize()) {
            item(key = "connection") {
                ListItem(
                    headlineContent = { Text("Conexão com o servidor") },
                    supportingContent = {
                        OneLine(settings?.baseUrl?.takeIf { it.isNotBlank() } ?: "Não configurada")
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
                    headlineContent = { Text("Status do servidor") },
                    supportingContent = { OneLine("Métricas, detectores, discos e câmeras") },
                    leadingContent = { Icon(Icons.Filled.MonitorHeart, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenStatus),
                )
            }
            item(key = "notifications") {
                ListItem(
                    headlineContent = { Text("Notificações") },
                    supportingContent = {
                        OneLine(if (notifications?.enabled == true) status.text else "Desligadas")
                    },
                    leadingContent = { Icon(Icons.Filled.NotificationsActive, contentDescription = null) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier.clickable(onClick = onOpenNotifications),
                )
            }
            item(key = "updates") {
                ListItem(
                    headlineContent = { Text("Atualizações") },
                    supportingContent = {
                        val available = update.available
                        if (available != null) {
                            Text(
                                "Versão ${available.version} disponível",
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            OneLine(
                                updatePrefs?.let { p ->
                                    "Canal ${p.channel.label.lowercase()}" + if (p.autoCheck) " · verificação automática" else " · só manual"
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
            item(key = "about") {
                ListItem(
                    headlineContent = { Text("Frigate Companion") },
                    supportingContent = {
                        // O aviso vem antes: em builds locais a versão é longa e pode ser cortada.
                        OneLine(listOfNotNull("App não oficial", version?.let { "versão $it" }).joinToString(" · "))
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
