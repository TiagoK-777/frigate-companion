package io.github.frigatecompanion.ui.player

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.FrigateEvent
import io.github.frigatecompanion.data.friendlyMessage
import io.github.frigatecompanion.ui.components.Labels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private enum class Confirm { FALSE_POSITIVE, DELETE }

/**
 * Ações da barra do evento: guardar (não expira) e, no menu, falso positivo do Frigate+ e apagar.
 * As duas do menu não têm volta, por isso pedem confirmação.
 */
@Composable
fun EventActions(
    event: FrigateEvent,
    plusEnabled: Boolean,
    snackbar: SnackbarHostState,
    onEventChange: (FrigateEvent) -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    fun run(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            val error = try {
                action()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.friendlyMessage()
            } finally {
                busy = false
            }
            // Depois do finally: o aviso fica na tela por segundos e não pode travar os botões.
            error?.let { snackbar.showSnackbar(context.getString(R.string.event_action_failed, it)) }
        }
    }

    fun notify(message: Int) {
        scope.launch { snackbar.showSnackbar(context.getString(message)) }
    }

    IconToggleButton(
        checked = event.retained,
        onCheckedChange = { keep ->
            run {
                container.api.setEventRetained(event.id, keep)
                onEventChange(event.copy(retained = keep))
                notify(if (keep) R.string.event_kept else R.string.event_not_kept)
            }
        },
        enabled = !busy,
    ) {
        Icon(
            if (event.retained) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
            contentDescription = stringResource(R.string.keep_event),
        )
    }
    Box {
        IconButton(onClick = { menu = true }, enabled = !busy) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (plusEnabled) {
                val sent = event.falsePositive == true
                DropdownMenuItem(
                    text = { Text(stringResource(if (sent) R.string.false_positive_already_sent else R.string.send_false_positive)) },
                    leadingIcon = { Icon(Icons.Outlined.ThumbDown, contentDescription = null) },
                    // O Frigate+ recebe a imagem do evento, que só fica pronta quando ele termina.
                    enabled = event.canSendFalsePositive,
                    onClick = {
                        menu = false
                        confirm = Confirm.FALSE_POSITIVE
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_event)) },
                leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                onClick = {
                    menu = false
                    confirm = Confirm.DELETE
                },
            )
        }
    }

    when (confirm) {
        Confirm.FALSE_POSITIVE -> ConfirmDialog(
            icon = Icons.Outlined.ThumbDown,
            title = stringResource(R.string.send_false_positive_title),
            text = stringResource(R.string.send_false_positive_text, Labels.name(event.label)),
            action = stringResource(R.string.send),
            destructive = false,
            onDismiss = { confirm = null },
            onConfirm = {
                confirm = null
                run {
                    container.api.sendFalsePositive(event.id)
                    onEventChange(event.copy(falsePositive = true))
                    notify(R.string.false_positive_sent)
                }
            },
        )
        Confirm.DELETE -> ConfirmDialog(
            icon = Icons.Outlined.Delete,
            title = stringResource(R.string.delete_event_title),
            text = stringResource(if (event.retained) R.string.delete_kept_event_text else R.string.delete_event_text),
            action = stringResource(R.string.delete),
            destructive = true,
            onDismiss = { confirm = null },
            onConfirm = {
                confirm = null
                run {
                    container.api.deleteEvent(event.id)
                    container.deletedEvents.update { it + event.id }
                    Toast.makeText(context, context.getString(R.string.event_deleted), Toast.LENGTH_SHORT).show()
                    onDeleted()
                }
            },
        )
        null -> Unit
    }
}

@Composable
private fun ConfirmDialog(
    icon: ImageVector,
    title: String,
    text: String,
    action: String,
    destructive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (destructive) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
