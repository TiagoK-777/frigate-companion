package io.github.frigatecompanion.ui.setup

import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlinx.coroutines.CancellationException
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
    // As senhas salvas nunca voltam para a tela: os campos guardam só o que for digitado agora,
    // e vazio = manter a que já está salva.
    var password by rememberSaveable { mutableStateOf("") }
    var pinned by rememberSaveable { mutableStateOf(current.pinnedCertificate) }
    var localUrl by rememberSaveable { mutableStateOf(current.localUrl) }
    var localPinned by rememberSaveable { mutableStateOf(current.localPinnedCertificate) }
    // O certificado a confirmar no diálogo é o do endereço local (true) ou o do principal.
    var untrustedLocal by remember { mutableStateOf(false) }
    val usingLocal by container.addresses.usingLocal.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var liveMode by rememberSaveable { mutableStateOf(current.liveMode) }
    var rtspPort by rememberSaveable { mutableStateOf(current.rtspPort.toString()) }
    var rtspUser by rememberSaveable { mutableStateOf(current.rtspUsername) }
    var rtspPassword by rememberSaveable { mutableStateOf("") }
    var rtspOptions by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var untrusted by remember { mutableStateOf<UntrustedCertificateException?>(null) }

    fun build() = ConnectionSettings(
        baseUrl = ConnectionSettings.normalizeUrl(url),
        username = username.trim(),
        // Sem usuário não há login: a senha salva é descartada.
        password = if (username.isBlank()) "" else password.ifEmpty { current.password },
        rtspPort = rtspPort.toIntOrNull() ?: ConnectionSettings.DEFAULT_RTSP_PORT,
        rtspUsername = rtspUser.trim(),
        rtspPassword = if (rtspUser.isBlank()) "" else rtspPassword.ifEmpty { current.rtspPassword },
        liveMode = liveMode,
        pinnedCertificate = pinned,
        localUrl = ConnectionSettings.normalizeUrl(localUrl),
        localPinnedCertificate = localPinned,
    )

    suspend fun saveAndFinish(settings: ConnectionSettings, count: Int) {
        try {
            container.settings.save(settings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ConnectionScreen", "Falha ao salvar a conexão", e)
            message = str(R.string.connection_save_failed)
            isError = true
            return
        }
        container.addresses.refresh()
        container.cameras.clear()
        container.cameras.refresh()
        message = plural(R.plurals.connection_ok, count, count)
        isError = false
        onDone()
    }

    fun submit() {
        val settings = build()
        if (!settings.isConfigured || settings.host == null) {
            message = str(R.string.connection_enter_address)
            isError = true
            return
        }
        scope.launch {
            testing = true
            message = null
            val main = container.api.testConnection(settings)
            val count = main.getOrElse {
                if (it is UntrustedCertificateException) {
                    untrustedLocal = false
                    untrusted = it
                }
                message = it.friendlyMessage()
                isError = true
                testing = false
                return@launch
            }
            if (!settings.hasLocalAddress) {
                saveAndFinish(settings, count)
            } else {
                // Endereço local: testa também. Fora de casa ele não responde, e tudo bem: salva assim mesmo.
                val local = settings.copy(baseUrl = settings.localUrl, pinnedCertificate = settings.localPinnedCertificate)
                val localResult = container.api.testConnection(local, loginFirst = false)
                val error = localResult.exceptionOrNull()
                when {
                    error is UntrustedCertificateException -> {
                        untrustedLocal = true
                        untrusted = error
                        message = str(R.string.connection_local_error, error.friendlyMessage())
                        isError = true
                    }
                    error != null -> {
                        Toast.makeText(context, str(R.string.connection_local_unreachable), Toast.LENGTH_LONG).show()
                        saveAndFinish(settings, count)
                    }
                    else -> saveAndFinish(settings, count)
                }
            }
            testing = false
        }
    }

    // O RTSP só é usado se o modo escolhido (ou o automático com http) levar a ele.
    val usesRtsp = !build().liveOverServer

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (onBack == null) R.string.connection_connect_title else R.string.settings_connection)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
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

            SectionTitle(stringResource(R.string.connection_server))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.connection_address)) },
                placeholder = { Text("192.168.1.10:5000") },
                supportingText = {
                    Text(
                        stringResource(R.string.connection_address_hint),
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = fieldModifier,
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(stringResource(R.string.connection_username)) },
                singleLine = true,
                modifier = fieldModifier,
            )
            PasswordField(
                value = password,
                onValueChange = { password = it },
                label = stringResource(R.string.connection_password),
                saved = current.password.isNotEmpty() && username.isNotBlank(),
                modifier = fieldModifier,
            )

            if (pinned.isNotBlank()) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.connection_trusted_cert)) },
                    supportingContent = {
                        Text(
                            formatFingerprint(pinned).take(47) + "…",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingContent = { TextButton(onClick = { pinned = "" }) { Text(stringResource(R.string.forget)) } },
                )
            }

            HorizontalDivider()
            SectionTitle(stringResource(R.string.connection_local_title))
            OutlinedTextField(
                value = localUrl,
                onValueChange = { localUrl = it },
                label = { Text(stringResource(R.string.connection_local_address)) },
                placeholder = { Text("192.168.1.10:5000") },
                supportingText = { Text(stringResource(R.string.connection_local_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = fieldModifier,
            )
            if (localPinned.isNotBlank()) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.connection_trusted_cert)) },
                    supportingContent = {
                        Text(
                            formatFingerprint(localPinned).take(47) + "…",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingContent = { TextButton(onClick = { localPinned = "" }) { Text(stringResource(R.string.forget)) } },
                )
            }
            // Qual dos dois está em uso agora (só faz sentido com o local já salvo).
            if (current.hasLocalAddress) {
                ListItem(
                    headlineContent = {
                        Text(
                            stringResource(if (usingLocal) R.string.connection_in_use_local else R.string.connection_in_use_main),
                        )
                    },
                    leadingContent = {
                        Icon(if (usingLocal) Icons.Filled.Home else Icons.Filled.Public, contentDescription = null)
                    },
                )
            }

            HorizontalDivider()
            SectionTitle(stringResource(R.string.connection_live_video))
            Column(Modifier.selectableGroup()) {
                LiveMode.entries.forEach { mode ->
                    ListItem(
                        headlineContent = { Text(stringResource(mode.label)) },
                        supportingContent = { Text(stringResource(mode.description)) },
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
                    Text(stringResource(R.string.connection_rtsp_options))
                    Spacer(Modifier.width(4.dp))
                    Icon(if (rtspOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
                }
                if (rtspOptions) {
                    Text(
                        stringResource(R.string.connection_rtsp_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    OutlinedTextField(
                        value = rtspPort,
                        onValueChange = { rtspPort = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.connection_rtsp_port)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = fieldModifier,
                    )
                    OutlinedTextField(
                        value = rtspUser,
                        onValueChange = { rtspUser = it },
                        label = { Text(stringResource(R.string.connection_rtsp_username)) },
                        singleLine = true,
                        modifier = fieldModifier,
                    )
                    PasswordField(
                        value = rtspPassword,
                        onValueChange = { rtspPassword = it },
                        label = stringResource(R.string.connection_rtsp_password),
                        saved = current.rtspPassword.isNotEmpty() && rtspUser.isNotBlank(),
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
                    Text(stringResource(if (testing) R.string.connection_testing else R.string.connection_test_save))
                }
            }
        }
    }

    untrusted?.let { cert ->
        AlertDialog(
            onDismissRequest = { untrusted = null },
            icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            title = { Text(stringResource(R.string.connection_untrusted_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            if (cert.selfSigned) R.string.connection_self_signed else R.string.connection_unknown_cert,
                        ),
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
                    if (untrustedLocal) localPinned = cert.fingerprint else pinned = cert.fingerprint
                    submit()
                }) { Text(stringResource(R.string.connection_trust_connect)) }
            },
            dismissButton = {
                TextButton(onClick = { untrusted = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/**
 * Campo de senha. Com uma senha já salva ([saved]) ele fica vazio e só avisa que ela existe;
 * o botão de mostrar aparece apenas para o que está sendo digitado.
 */
@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    saved: Boolean,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            // Campo limpo: a próxima senha digitada começa oculta de novo.
            if (it.isEmpty()) visible = false
            onValueChange(it)
        },
        label = { Text(label) },
        supportingText = if (saved && value.isEmpty()) {
            { Text(stringResource(R.string.connection_password_saved)) }
        } else {
            null
        },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(if (visible) R.string.hide_password else R.string.show_password),
                    )
                }
            }
        } else {
            null
        },
        modifier = modifier,
    )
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
