package io.github.frigatecompanion.ui.components

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import io.github.frigatecompanion.data.FrigateApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Salva a imagem atual da câmera (resolução cheia). */
suspend fun saveSnapshot(context: Context, api: FrigateApi, camera: String): Boolean =
    saveImage(context, api, api.latestImageUrl(camera), "${camera}_${System.currentTimeMillis()}.jpg", "image/jpeg")

/** Baixa uma imagem e salva em Imagens/Frigate Companion. Sem permissão extra no Android 10+. */
suspend fun saveImage(
    context: Context,
    api: FrigateApi,
    url: String,
    fileName: String,
    mimeType: String,
): Boolean {
    val bytes = api.fetchBytes(url) ?: return false
    return withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Frigate Companion")
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        resolver.openOutputStream(uri)?.use { it.write(bytes) } != null
    }
}
