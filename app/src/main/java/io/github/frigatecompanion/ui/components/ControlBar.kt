package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Barra de controles do vídeo: pausar, som, foto, qualidade e tela cheia. */
@Composable
fun ControlBar(
    paused: Boolean,
    onTogglePause: () -> Unit,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onSnapshot: () -> Unit,
    streamLabel: String?,
    onSwitchStream: (() -> Unit)?,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    /** null = sem o botão de janela flutuante. */
    onPictureInPicture: (() -> Unit)? = null,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    recording: Boolean = false,
    /** null = sem o botão de gravar (gravação desligada na câmera). */
    onToggleRecording: (() -> Unit)? = null,
    recordingEnabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onTogglePause) {
            Icon(
                if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = stringResource(if (paused) R.string.resume else R.string.pause),
                tint = contentColor,
            )
        }
        IconButton(onClick = onToggleMute) {
            Icon(
                if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(if (muted) R.string.unmute else R.string.mute),
                tint = contentColor,
            )
        }
        IconButton(onClick = onSnapshot) {
            Icon(Icons.Filled.PhotoCamera, contentDescription = stringResource(R.string.save_photo), tint = contentColor)
        }
        if (onToggleRecording != null) {
            IconButton(onClick = onToggleRecording, enabled = recordingEnabled) {
                Icon(
                    if (recording) Icons.Filled.StopCircle else Icons.Filled.FiberManualRecord,
                    contentDescription = stringResource(if (recording) R.string.stop_recording else R.string.record),
                    tint = MaterialTheme.colorScheme.error.copy(alpha = if (recordingEnabled) 1f else 0.38f),
                )
            }
        }
        if (streamLabel != null && onSwitchStream != null) {
            OutlinedButton(onClick = onSwitchStream) {
                Text(streamLabel, color = contentColor, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (onPictureInPicture != null) {
            IconButton(onClick = onPictureInPicture) {
                Icon(
                    Icons.Filled.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.picture_in_picture),
                    tint = contentColor,
                )
            }
        }
        IconButton(onClick = onToggleFullscreen) {
            Icon(
                if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                contentDescription = stringResource(R.string.fullscreen),
                tint = contentColor,
            )
        }
    }
}
