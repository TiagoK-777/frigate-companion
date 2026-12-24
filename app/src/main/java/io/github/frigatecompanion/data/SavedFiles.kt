package io.github.frigatecompanion.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Foto ou vídeo que o app salvou no celular. */
data class SavedFile(
    /** Id no MediaStore, único entre fotos e vídeos. */
    val id: Long,
    val uri: Uri?,
    val name: String,
    val mimeType: String,
    val isVideo: Boolean,
    /** Quando foi salvo (segundos Unix). */
    val savedAt: Long,
    val sizeBytes: Long,
    /** 0 = desconhecida, ou foto. */
    val durationMs: Long,
    val width: Int,
    val height: Int,
)

enum class SavedFileType { ALL, PHOTOS, VIDEOS }

fun List<SavedFile>.ofType(type: SavedFileType): List<SavedFile> = when (type) {
    SavedFileType.ALL -> this
    SavedFileType.PHOTOS -> filter { !it.isVideo }
    SavedFileType.VIDEOS -> filter { it.isVideo }
}

/** Do dia mais novo para o mais antigo, e dentro do dia também. */
fun List<SavedFile>.byDay(zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, List<SavedFile>>> =
    sortedWith(compareByDescending<SavedFile> { it.savedAt }.thenByDescending { it.id })
        .groupBy { Instant.ofEpochSecond(it.savedAt).atZone(zone).toLocalDate() }
        .toList()

/**
 * Arquivos em Imagens e Filmes, na pasta do app. Sem a permissão de ler a mídia do celular, o Android
 * só devolve os que esta instalação criou, e esses o app também pode apagar sem pedir confirmação.
 */
object SavedFiles {
    private const val FOLDER = "Frigate Companion"
    val PHOTOS_PATH = "${Environment.DIRECTORY_PICTURES}/$FOLDER"
    val VIDEOS_PATH = "${Environment.DIRECTORY_MOVIES}/$FOLDER"

    suspend fun list(context: Context): List<SavedFile> = withContext(Dispatchers.IO) {
        query(context, video = false) + query(context, video = true)
    }

    /** Apaga do celular (some também da galeria); devolve quantos não deu para apagar. */
    suspend fun delete(context: Context, files: Collection<SavedFile>): Int = withContext(Dispatchers.IO) {
        files.count { file ->
            // 0 linhas = já não existia (apagado pela galeria): o resultado é o mesmo.
            val uri = file.uri ?: return@count true
            runCatching { context.contentResolver.delete(uri, null, null) }.isFailure
        }
    }

    private fun query(context: Context, video: Boolean): List<SavedFile> {
        val collection =
            if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val columns = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            if (video) add(MediaStore.MediaColumns.DURATION)
        }
        val path = if (video) VIDEOS_PATH else PHOTOS_PATH
        return context.contentResolver.query(
            collection,
            columns.toTypedArray(),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf("$path/"),
            null,
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    add(
                        SavedFile(
                            id = id,
                            uri = ContentUris.withAppendedId(collection, id),
                            name = c.getString(1).orEmpty(),
                            mimeType = c.getString(2) ?: if (video) "video/mp4" else "image/jpeg",
                            isVideo = video,
                            savedAt = c.getLong(3),
                            sizeBytes = c.getLong(4),
                            durationMs = if (video) c.getLong(7) else 0,
                            width = c.getInt(5),
                            height = c.getInt(6),
                        ),
                    )
                }
            }
        }.orEmpty()
    }
}
