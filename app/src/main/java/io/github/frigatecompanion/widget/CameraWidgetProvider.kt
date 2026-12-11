package io.github.frigatecompanion.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import io.github.frigatecompanion.MainActivity
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.notify.Notifier
import io.github.frigatecompanion.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Widget da tela inicial com a última imagem (`latest.jpg`) de uma câmera.
 * Tocar na imagem abre o ao vivo da câmera; o botão atualiza a imagem na hora.
 * O Android atualiza sozinho no máximo a cada 30 min; o app também atualiza ao abrir.
 */
class CameraWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        context.container.scope.launch {
            try {
                ids.forEach { render(context, it) }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(id))
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { WidgetPrefs.remove(context, it) }
    }

    companion object {
        private const val ACTION_REFRESH = "io.github.frigatecompanion.widget.REFRESH"

        /** Altura pedida ao Frigate: nítida o bastante para o widget e leve para o limite do RemoteViews. */
        private const val IMAGE_HEIGHT = 360

        /** Atualiza todos os widgets da câmera (ex.: ao abrir o app). */
        fun updateAll(context: Context) {
            val app = context.applicationContext
            val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, CameraWidgetProvider::class.java))
            if (ids.isEmpty()) return
            app.container.scope.launch { ids.forEach { render(app, it) } }
        }

        suspend fun render(context: Context, id: Int) {
            val manager = AppWidgetManager.getInstance(context)
            val camera = WidgetPrefs.camera(context, id) ?: return // ainda sem câmera escolhida
            val name = WidgetPrefs.label(context, id) ?: camera

            // Primeiro o texto (mantém a imagem anterior), depois a imagem nova.
            manager.partiallyUpdateAppWidget(
                id,
                RemoteViews(context.packageName, R.layout.widget_camera).apply {
                    setTextViewText(R.id.widget_time, str(R.string.widget_updating))
                },
            )
            val bitmap = fetch(context, camera)
            val views = RemoteViews(context.packageName, R.layout.widget_camera).apply {
                setTextViewText(R.id.widget_name, name)
                setOnClickPendingIntent(R.id.widget_root, openLive(context, id, camera))
                setOnClickPendingIntent(R.id.widget_refresh, refresh(context, id))
            }
            if (bitmap != null) {
                views.setImageViewBitmap(R.id.widget_image, bitmap)
                views.setViewVisibility(R.id.widget_message, View.GONE)
                views.setTextViewText(
                    R.id.widget_time,
                    str(R.string.widget_updated, Notifier.formatClock(System.currentTimeMillis())),
                )
                manager.updateAppWidget(id, views)
            } else {
                // Sem conexão: só avisa, sem apagar a última imagem que deu certo.
                views.setTextViewText(R.id.widget_time, str(R.string.widget_offline))
                manager.partiallyUpdateAppWidget(id, views)
            }
        }

        private suspend fun fetch(context: Context, camera: String): Bitmap? = withContext(Dispatchers.IO) {
            val container = context.container
            // Com o processo recém-aberto pelo widget, a conexão ainda pode estar carregando do disco.
            if (!container.settings.state.filterNotNull().first().isConfigured) return@withContext null
            try {
                val request = Request.Builder().url(container.api.latestImageUrl(camera, IMAGE_HEIGHT)).build()
                container.api.client.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val bytes = r.body?.bytes() ?: return@use null
                    BitmapFactory.decodeByteArray(
                        bytes,
                        0,
                        bytes.size,
                        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

        private fun openLive(context: Context, id: Int, camera: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_LIVE)
                .putExtra(MainActivity.EXTRA_CAMERA, camera)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                context,
                id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun refresh(context: Context, id: Int): PendingIntent {
            val intent = Intent(context, CameraWidgetProvider::class.java)
                .setAction(ACTION_REFRESH)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            return PendingIntent.getBroadcast(
                context,
                id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}

/** Câmera escolhida para cada widget (o provider precisa ler sem esperar, por isso SharedPreferences). */
internal object WidgetPrefs {
    private fun prefs(context: Context) = context.getSharedPreferences("camera_widgets", Context.MODE_PRIVATE)

    fun camera(context: Context, id: Int): String? = prefs(context).getString("camera_$id", null)

    fun label(context: Context, id: Int): String? = prefs(context).getString("label_$id", null)

    fun set(context: Context, id: Int, camera: String, label: String) {
        prefs(context).edit().putString("camera_$id", camera).putString("label_$id", label).apply()
    }

    fun remove(context: Context, id: Int) {
        prefs(context).edit().remove("camera_$id").remove("label_$id").apply()
    }
}
