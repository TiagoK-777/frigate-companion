package io.github.frigatecompanion.ui.components

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer

/** Limites de proporção aceitos pelo Android para a janela flutuante (1:2,39 a 2,39:1). */
private const val MAX_PIP_ASPECT = 2.39f

fun Context.supportsPictureInPicture(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** Abre a janela flutuante; false se o Android recusar (ex.: desligada nos ajustes do sistema). */
fun Context.enterPictureInPicture(aspectRatio: Float): Boolean {
    val activity: Activity = findActivity() ?: return false
    val aspect = aspectRatio.coerceIn(1 / MAX_PIP_ASPECT + 0.01f, MAX_PIP_ASPECT - 0.01f)
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational((aspect * 1_000).toInt(), 1_000))
        .build()
    return try {
        activity.enterPictureInPictureMode(params)
    } catch (e: IllegalStateException) {
        false
    }
}

/** true enquanto o app está na janela flutuante. */
@Composable
fun isInPictureInPicture(): Boolean {
    val activity = LocalContext.current.findActivity() as? ComponentActivity
    var active by remember(activity) { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { active = it.isInPictureInPictureMode }
        activity?.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity?.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return active
}
