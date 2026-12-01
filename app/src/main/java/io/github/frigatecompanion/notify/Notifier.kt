package io.github.frigatecompanion.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.frigatecompanion.MainActivity
import io.github.frigatecompanion.R
import io.github.frigatecompanion.data.ReviewMessage
import io.github.frigatecompanion.data.prettyCameraName
import io.github.frigatecompanion.ui.components.Labels
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Estado da conexão do monitor de notificações com o Frigate. */
data class MonitorStatus(val state: State, val detail: String? = null) {
    enum class State { STOPPED, NOT_CONFIGURED, CONNECTING, CONNECTED, RECONNECTING }

    val text: String
        get() = when (state) {
            State.STOPPED -> "Desligadas"
            State.NOT_CONFIGURED -> "Configure a conexão com o servidor"
            State.CONNECTING -> "Conectando ao Frigate…"
            State.CONNECTED -> "Conectado ao Frigate"
            State.RECONNECTING -> "Sem conexão, tentando de novo" + (detail?.let { " ($it)" } ?: "")
        }

    companion object {
        val STOPPED = MonitorStatus(State.STOPPED)
    }
}

/** Canais e montagem das notificações. */
object Notifier {
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_DETECTIONS = "detections"
    const val CHANNEL_SERVICE = "service"
    const val SERVICE_NOTIFICATION_ID = 1
    private const val GROUP_REVIEWS = "reviews"

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ALERTS, "Alertas", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Revisões marcadas como alerta pelo Frigate"
                },
                NotificationChannel(CHANNEL_DETECTIONS, "Detecções", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Revisões marcadas como detecção (menos importantes)"
                },
                NotificationChannel(CHANNEL_SERVICE, "Conexão em segundo plano", NotificationManager.IMPORTANCE_MIN)
                    .apply {
                        description = "Aviso fixo exigido pelo Android enquanto o app escuta o Frigate"
                        setShowBadge(false)
                    },
            ),
        )
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                )

    fun formatClock(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(clock)

    /** Notificação fixa do serviço em primeiro plano. */
    /** [presence] = "Em casa" / "Fora de casa" quando o modo está ligado. */
    fun serviceNotification(
        context: Context,
        status: MonitorStatus,
        pausedUntil: Long,
        presence: String? = null,
    ): android.app.Notification {
        val paused = pausedUntil > System.currentTimeMillis()
        val title = if (paused) "Notificações pausadas até ${formatClock(pausedUntil)}" else status.text
        val builder = NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(presence?.let { "$it · toque para ajustar" } ?: "Toque para ajustar as notificações")
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context, MainActivity.OPEN_NOTIFICATION_SETTINGS, null, 0))
        if (paused) {
            builder.addAction(0, "Retomar", NotificationActions.resume(context))
        } else {
            builder.addAction(0, "Pausar 1 h", NotificationActions.snooze(context, 60))
        }
        return builder.build()
    }

    /** Mostra uma revisão; [image] é o quadro da detecção, se houver. */
    fun showReview(context: Context, review: ReviewMessage, image: Bitmap?) {
        if (!canPost(context)) return
        val alert = review.severity == ReviewMessage.ALERT
        // Um aviso por objeto: a mesma revisão pode avisar de novo quando chega outra passagem.
        val id = (review.id + "|" + review.detections.firstOrNull().orEmpty()).hashCode()
        val eventId = review.detections.firstOrNull()

        val builder = NotificationCompat.Builder(context, if (alert) CHANNEL_ALERTS else CHANNEL_DETECTIONS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reviewTitle(review))
            .setContentText(reviewText(review))
            .setWhen(if (review.startTime > 0) (review.startTime * 1000).toLong() else System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(if (alert) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(GROUP_REVIEWS)
            .setContentIntent(
                openApp(context, if (eventId != null) MainActivity.OPEN_EVENT else MainActivity.OPEN_REVIEW, eventId, id, review.id),
            )
            .addAction(0, "Marcar como revisto", NotificationActions.markReviewed(context, review.id, id))
            .addAction(0, "Pausar 1 h", NotificationActions.snooze(context, 60))
        if (image != null) {
            builder.setLargeIcon(image)
                .setStyle(NotificationCompat.BigPictureStyle().bigPicture(image).bigLargeIcon(null as Bitmap?))
        }
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            // Permissão retirada entre a checagem e o envio: nada a fazer.
        }
    }

    /** "Pessoa e Carro · Garagem" / "João (Pessoa) · Garagem". */
    fun reviewTitle(review: ReviewMessage): String {
        val labels = review.labels.map(Labels::name)
        val what = when {
            labels.isEmpty() -> if (review.severity == ReviewMessage.ALERT) "Alerta" else "Detecção"
            labels.size == 1 -> labels[0]
            else -> labels.mapIndexed { i, l -> if (i == 0) l else l.lowercase() }
                .let { it.dropLast(1).joinToString(", ") + " e " + it.last() }
        }
        val who = review.subLabels.takeIf { it.isNotEmpty() }?.joinToString(", ")
        val subject = if (who != null) "$who ($what)" else what
        return "$subject · ${prettyCameraName(review.camera)}"
    }

    fun reviewText(review: ReviewMessage): String = listOfNotNull(
        if (review.severity == ReviewMessage.ALERT) "Alerta" else "Detecção",
        review.zones.takeIf { it.isNotEmpty() }
            ?.joinToString(", ") { prettyCameraName(it) }
            ?.let { (if (review.zones.size == 1) "zona " else "zonas ") + it },
    ).joinToString(" · ")

    private fun openApp(
        context: Context,
        open: String,
        eventId: String?,
        requestCode: Int,
        reviewId: String? = null,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN, open)
            eventId?.let { putExtra(MainActivity.EXTRA_EVENT_ID, it) }
            reviewId?.let { putExtra(MainActivity.EXTRA_REVIEW_ID, it) }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
