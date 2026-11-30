package io.github.frigatecompanion.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.ConnectionSettings
import io.github.frigatecompanion.data.LiveMode
import io.github.frigatecompanion.data.UntrustedCertificateException
import io.github.frigatecompanion.data.formatFingerprint
import io.github.frigatecompanion.data.friendlyMessage
import kotlinx.coroutines.launch

/**
 * Conexão com o servidor Frigate: endereço (http ou https), login, certificado
 * autoassinado e por onde chega o vídeo ao vivo.
 * [onBack] null = primeira execução (sem voltar).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(onDone: () -> Unit, onBack: (() -> Unit)? = null) {
    val container = LocalContext.current.container
    val current = remember { container.settings.current }
    val scope = rememberCoroutineScope()

    var url by rememberSaveable { mutableStateOf(current.baseUrl) }
    var username by rememberSaveable { mutableStateOf(current.username) }
    var password by rememberSaveable { mutableStateOf(current.password) }
    var pinned by rememberSaveable { mutableStateOf(current.pinnedCertificate) }
    var liveMode by rememberSaveable { mutableStateOf(current.liveMode) }
    var rtspPort by rememberSaveable { mutableStateOf(current.rtspPort.toString()) }
    var rtspUser by rememberSaveable { mutableStateOf(current.rtspUsername) }
    var rtspPassword by rememberSaveable { mutableStateOf(current.rtspPassword) }
    var showPassword by remember { mutableStateOf(false) }
    var rtspOptions by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var untrusted by remember { mutableStateOf<UntrustedCertificateException?>(null) }

    fun build() = ConnectionSettings(
        baseUrl = ConnectionSettings.normalizeUrl(url),
        username = username.trim(),
        password = password,
        rtspPort = rtspPort.toIntOrNull() ?: ConnectionSettings.DEFAULT_RTSP_PORT,
        rtspUsername = rtspUser.trim(),
        rtspPassword = rtspPassword,
        liveMode = liveMode,
        pinnedCertificate = pinned,
    )

    fun submit() {
        val settings = build()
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
                    if (it is UntrustedCertificateException) untrusted = it
                    message = it.friendlyMessage()
                    isError = true
                }
            testing = false
        }
    }

    // O RTSP só é usado se o modo escolhido (ou o automático com http) levar a ele.
    val usesRtsp = !build().liveOverServer

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onBack == null) "Conectar ao Frigate" else "Conexão com o servidor") },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                    }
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
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val fieldModifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)

            SectionTitle("Servidor")
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Endereço do Frigate") },
                placeholder = { Text("192.168.1.10:5000") },
                supportingText = {
                    Text(
                        "Porta 5000: sem login, só na rede local. Porta 8971 ou endereço https " +
                            "(proxy reverso): com usuário e senha.",
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = fieldModifier,
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Usuário (opcional)") },
                singleLine = true,
                modifier = fieldModifier,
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
                modifier = fieldModifier,
            )

            if (pinned.isNotBlank()) {
                ListItem(
                    headlineContent = { Text("Certificado autoassinado confiado") },
                    supportingContent = {
                        Text(
                            formatFingerprint(pinned).take(47) + "…",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingContent = { TextButton(onClick = { pinned = "" }) { Text("Esquecer") } },
                )
            }

            HorizontalDivider()
            SectionTitle("Vídeo ao vivo")
            Column(Modifier.selectableGroup()) {
                LiveMode.entries.forEach { mode ->
                    ListItem(
                        headlineContent = { Text(mode.label) },
                        supportingContent = { Text(mode.description) },
                        leadingContent = { RadioButton(selected = liveMode == mode, onClick = null) },
                        modifier = Modifier.selectable(
                            selected = liveMode == mode,
                            role = Role.RadioButton,
                            onClick = { liveMode = mode },
                        ),
                    )
                }
            }

            if (usesRtsp) {
                TextButton(onClick = { rtspOptions = !rtspOptions }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text("Opções do RTSP")
                    Spacer(Modifier.width(4.dp))
                    Icon(if (rtspOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
                }
                if (rtspOptions) {
                    Text(
                        "O RTSP vem do go2rtc embutido no Frigate. Só preencha usuário e senha " +
                            "se você configurou autenticação RTSP no go2rtc.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    OutlinedTextField(
                        value = rtspPort,
                        onValueChange = { rtspPort = it.filter(Char::isDigit) },
                        label = { Text("Porta RTSP") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = fieldModifier,
                    )
                    OutlinedTextField(
                        value = rtspUser,
                        onValueChange = { rtspUser = it },
                        label = { Text("Usuário RTSP") },
                        singleLine = true,
                        modifier = fieldModifier,
                    )
                    OutlinedTextField(
                        value = rtspPassword,
                        onValueChange = { rtspPassword = it },
                        label = { Text("Senha RTSP") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = fieldModifier,
                    )
                }
            }

            message?.let {
                Text(
                    it,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Button(
                onClick = ::submit,
                enabled = !testing,
                modifier = fieldModifier,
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

    untrusted?.let { cert ->
        AlertDialog(
            onDismissRequest = { untrusted = null },
            icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            title = { Text("Certificado não reconhecido") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (cert.selfSigned) {
                            "O servidor usa um certificado autoassinado, como o que o Frigate gera na " +
                                "porta 8971. Confie só se esta impressão digital (SHA-256) for a do seu servidor:"
                        } else {
                            "O Android não reconhece o certificado deste servidor. Confie só se esta " +
                                "impressão digital (SHA-256) for a do seu servidor:"
                        },
                    )
                    Text(
                        formatFingerprint(cert.fingerprint),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    untrusted = null
                    pinned = cert.fingerprint
                    submit()
                }) { Text("Confiar e conectar") }
            },
            dismissButton = {
                TextButton(onClick = { untrusted = null }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
