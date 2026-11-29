package io.github.frigatecompanion.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.ConnectionSettings
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(firstRun: Boolean, onDone: () -> Unit) {
    val container = LocalContext.current.container
    val current = remember { container.settings.current }
    val scope = rememberCoroutineScope()

    var url by rememberSaveable { mutableStateOf(current.baseUrl) }
    var username by rememberSaveable { mutableStateOf(current.username) }
    var password by rememberSaveable { mutableStateOf(current.password) }
    var rtspPort by rememberSaveable { mutableStateOf(current.rtspPort.toString()) }
    var rtspUser by rememberSaveable { mutableStateOf(current.rtspUsername) }
    var rtspPassword by rememberSaveable { mutableStateOf(current.rtspPassword) }
    var showPassword by remember { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun submit() {
        val settings = ConnectionSettings(
            baseUrl = ConnectionSettings.normalizeUrl(url),
            username = username.trim(),
            password = password,
            rtspPort = rtspPort.toIntOrNull() ?: ConnectionSettings.DEFAULT_RTSP_PORT,
            rtspUsername = rtspUser.trim(),
            rtspPassword = rtspPassword,
        )
        if (!settings.isConfigured || settings.host == null) {
            message = "Informe o endereço do Frigate."
            isError = true
            return
        }
        scope.launch {
            testing = true
            message = null
            container.api.testConnection(settings)
                .onSuccess { count ->
                    container.settings.save(settings)
                    container.cameras.clear()
                    container.cameras.refresh()
                    message = "Conectado! $count câmera(s) encontrada(s)."
                    isError = false
                    onDone()
                }
                .onFailure {
                    message = it.friendlyMessage()
                    isError = true
                }
            testing = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (firstRun) "Conectar ao Frigate" else "Ajustes")
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                // Sem isto o imePadding somaria de novo a barra do sistema já incluída no padding.
                .consumeWindowInsets(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (firstRun) {
                Text(
                    "Informe o endereço do seu servidor Frigate na rede local.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Endereço do Frigate") },
                placeholder = { Text("192.168.1.10:5000") },
                supportingText = {
                    Text("Porta 5000: sem login (rede local). Porta 8971: com usuário e senha.")
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Usuário (opcional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Senha (opcional)") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showPassword) "Ocultar senha" else "Mostrar senha",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            TextButton(onClick = { advanced = !advanced }) {
                Text("Avançado (stream ao vivo RTSP)")
                Spacer(Modifier.width(4.dp))
                Icon(if (advanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
            }
            if (advanced) {
                Text(
                    "O vídeo ao vivo vem do go2rtc embutido no Frigate. Só preencha usuário e senha " +
                        "se você configurou autenticação RTSP no go2rtc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = rtspPort,
                    onValueChange = { rtspPort = it.filter(Char::isDigit) },
                    label = { Text("Porta RTSP") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rtspUser,
                    onValueChange = { rtspUser = it },
                    label = { Text("Usuário RTSP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rtspPassword,
                    onValueChange = { rtspPassword = it },
                    label = { Text("Senha RTSP") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            message?.let {
                Text(
                    it,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }

            Button(
                onClick = ::submit,
                enabled = !testing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (testing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (testing) "Testando…" else "Testar e salvar")
                }
            }
        }
    }
}
