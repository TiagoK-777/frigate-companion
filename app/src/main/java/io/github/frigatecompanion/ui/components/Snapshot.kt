package io.github.frigatecompanion.ui.components

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import io.github.frigatecompanion.R
import io.github.frigatecompanion.data.FrigateApi
import io.github.frigatecompanion.data.SavedFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Salva a imagem atual da câmera (resolução cheia). */
suspend fun saveSnapshot(context: Context, api: FrigateApi, camera: String): Uri? =
    saveImage(context, api, api.latestImageUrl(camera), "${camera}_${System.currentTimeMillis()}.jpg", "image/jpeg")

/** Baixa uma imagem e salva em Imagens/Frigate Companion (null se falhar). Sem permissão extra no Android 10+. */
suspend fun saveImage(
    context: Context,
    api: FrigateApi,
    url: String,
    fileName: String,
    mimeType: String,
): Uri? {
    val bytes = api.fetchBytes(url) ?: return null
    return withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, SavedFiles.PHOTOS_PATH)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null
        resolver.openOutputStream(uri)?.use { it.write(bytes) }?.let { uri }
    }
}

/** Avisa que a foto foi salva ([uri]) ou falhou (null). [onView] = botão "Ver", com o id do arquivo. */
suspend fun showPhotoResult(snackbar: SnackbarHostState, context: Context, uri: Uri?, onView: ((Long) -> Unit)?) {
    val answer = snackbar.showSnackbar(
        context.getString(if (uri != null) R.string.photo_saved else R.string.photo_save_failed),
        actionLabel = if (uri != null && onView != null) context.getString(R.string.files_view) else null,
        duration = SnackbarDuration.Short,
    )
    if (answer == SnackbarResult.ActionPerformed && uri != null) onView?.invoke(ContentUris.parseId(uri))
}
