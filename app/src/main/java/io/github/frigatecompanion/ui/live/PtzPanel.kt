package io.github.frigatecompanion.ui.live

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.frigatecompanion.data.PtzController
import io.github.frigatecompanion.data.PtzController.Direction
import io.github.frigatecompanion.data.PtzInfo

/**
 * Controles PTZ: direcional (segurar para mover), zoom e presets.
 * [compact] = versão menor e translúcida, para sobrepor o vídeo em tela cheia.
 */
@Composable
fun PtzPanel(
    info: PtzInfo,
    controller: PtzController,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val buttonSize = if (compact) 44.dp else 56.dp
    val colors = PtzColors(
        idle = if (compact) Color.Black.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant,
        pressed = MaterialTheme.colorScheme.primary,
        icon = if (compact) Color.White else MaterialTheme.colorScheme.onSurface,
    )

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 32.dp),
        ) {
            if (info.canPanTilt) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    HoldButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.ptz_up), buttonSize, colors,
                        onPress = { controller.move(Direction.UP) }, onRelease = controller::stop)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HoldButton(Icons.Filled.KeyboardArrowLeft, stringResource(R.string.ptz_left), buttonSize, colors,
                            onPress = { controller.move(Direction.LEFT) }, onRelease = controller::stop)
                        Spacer(Modifier.size(buttonSize))
                        HoldButton(Icons.Filled.KeyboardArrowRight, stringResource(R.string.ptz_right), buttonSize, colors,
                            onPress = { controller.move(Direction.RIGHT) }, onRelease = controller::stop)
                    }
                    HoldButton(Icons.Filled.KeyboardArrowDown, stringResource(R.string.ptz_down), buttonSize, colors,
                        onPress = { controller.move(Direction.DOWN) }, onRelease = controller::stop)
                }
            }
            if (info.canZoom) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HoldButton(Icons.Filled.Add, stringResource(R.string.ptz_zoom_in), buttonSize, colors,
                        onPress = controller::zoomIn, onRelease = controller::stop)
                    HoldButton(Icons.Filled.Remove, stringResource(R.string.ptz_zoom_out), buttonSize, colors,
                        onPress = controller::zoomOut, onRelease = controller::stop)
                }
            }
        }
        if (info.presets.isNotEmpty() && !compact) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                items(info.presets, key = { it }) { preset ->
                    AssistChip(
                        onClick = { controller.goToPreset(preset) },
                        label = { Text(preset.replace('_', ' ')) },
                    )
                }
            }
        }
    }
}

private data class PtzColors(val idle: Color, val pressed: Color, val icon: Color)

/** Botão que dispara [onPress] ao encostar e [onRelease] ao soltar (ou se o gesto for cancelado). */
@Composable
private fun HoldButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    colors: PtzColors,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(2.dp)
            .size(size)
            .clip(CircleShape)
            .background(if (pressed) colors.pressed else colors.idle)
            .semantics {
                role = Role.Button
                contentDescription = description
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    press()
                    try {
                        tryAwaitRelease()
                    } finally {
                        pressed = false
                        release()
                    }
                })
            },
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (pressed) MaterialTheme.colorScheme.onPrimary else colors.icon,
        )
    }
}
