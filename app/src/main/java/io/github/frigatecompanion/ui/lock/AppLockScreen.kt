package io.github.frigatecompanion.ui.lock

import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.str
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/** Digital (ou rosto) ou, sem biometria, o PIN/padrão/senha do celular. */
private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/** Se o celular tem algum bloqueio de tela para o app usar. */
fun canUseAppLock(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

sealed interface AuthResult {
    data object Success : AuthResult
    data object Cancelled : AuthResult
    /** O celular não tem mais bloqueio de tela (ou biometria) para pedir. */
    data object Unavailable : AuthResult
    data class Error(val message: String) : AuthResult
}

/** Abre o BiometricPrompt do sistema. Precisa de uma FragmentActivity (a MainActivity é uma). */
fun authenticate(context: Context, title: String, onResult: (AuthResult) -> Unit) {
    val activity = context.findFragmentActivity() ?: return onResult(AuthResult.Unavailable)
    if (!canUseAppLock(activity)) return onResult(AuthResult.Unavailable)
    val lock = activity.container.appLock
    lock.authenticating = true
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                lock.authenticating = false
                onResult(AuthResult.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                lock.authenticating = false
                onResult(
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> AuthResult.Cancelled
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT -> AuthResult.Unavailable
                        else -> AuthResult.Error(errString.toString())
                    },
                )
            }
            // onAuthenticationFailed (digital não reconhecida) o próprio diálogo já avisa.
        },
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build(),
    )
}

/** Tela que cobre o app bloqueado. Abre o pedido de digital sozinha ao aparecer. */
@Composable
fun AppLockScreen() {
    val context = LocalContext.current
    val lock = context.container.appLock
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val promptTitle = stringResource(R.string.app_lock_prompt_title)

    fun unlock() {
        error = null
        authenticate(context, promptTitle) { result ->
            when (result) {
                AuthResult.Success -> lock.unlock()
                AuthResult.Cancelled -> Unit
                // Sem bloqueio de tela no celular o app não tem o que pedir: desliga para não trancar o usuário fora.
                AuthResult.Unavailable -> {
                    Toast.makeText(context, str(R.string.app_lock_no_credential), Toast.LENGTH_LONG).show()
                    lock.disableBecauseUnavailable()
                }
                is AuthResult.Error -> error = result.message
            }
        }
    }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            lock.promptRequested.filter { it }.first()
            lock.consumePrompt()
            unlock()
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.app_lock_locked),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(32.dp))
            Button(onClick = ::unlock) { Text(stringResource(R.string.app_lock_unlock)) }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
