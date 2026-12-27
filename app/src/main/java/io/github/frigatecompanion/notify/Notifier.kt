package io.github.frigatecompanion.notify

import io.github.frigatecompanion.plural
import io.github.frigatecompanion.str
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
import io.github.frigatecompanion.data.formatDuration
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
            State.STOPPED -> str(R.string.status_off)
            State.NOT_CONFIGURED -> str(R.string.status_not_configured)
            State.CONNECTING -> str(R.string.status_connecting)
            State.CONNECTED -> str(R.string.status_connected)
            State.RECONNECTING -> detail?.let { str(R.string.status_reconnecting_detail, it) } ?: str(R.string.status_reconnecting)
        }

    companion object {
        val STOPPED = MonitorStatus(State.STOPPED)
    }
}

/** Canais e montagem das notificações. */
object Notifier {
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_DETECTIONS = "detections"
    const val CHANNEL_OFFLINE = "offline"
    const val CHANNEL_USAGE = "server_usage"
    const val CHANNEL_SERVICE = "service"
    const val SERVICE_NOTIFICATION_ID = 1
    private const val GROUP_REVIEWS = "reviews"
    private const val GROUP_OFFLINE = "offline"

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ALERTS, str(R.string.severity_alerts), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = str(R.string.channel_alerts_desc)
                },
                NotificationChannel(CHANNEL_DETECTIONS, str(R.string.severity_detections), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = str(R.string.channel_detections_desc)
                },
                NotificationChannel(CHANNEL_OFFLINE, str(R.string.offline_alerts), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = str(R.string.channel_offline_desc)
                },
                NotificationChannel(CHANNEL_USAGE, str(R.string.usage_alerts), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = str(R.string.channel_usage_desc)
                },
                NotificationChannel(CHANNEL_SERVICE, str(R.string.channel_service), NotificationManager.IMPORTANCE_MIN)
                    .apply {
                        description = str(R.string.channel_service_desc)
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
        pauseMinutes: Int,
        presence: String? = null,
    ): android.app.Notification {
        val paused = pausedUntil > System.currentTimeMillis()
        val title = if (paused) str(R.string.notifications_paused_until, formatClock(pausedUntil)) else status.text
        val builder = NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(presence?.let { str(R.string.service_presence_tap, it) } ?: str(R.string.service_tap))
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context, MainActivity.OPEN_NOTIFICATION_SETTINGS, null, 0))
            // Android 14+ deixa descartar a notificação do serviço; o receiver a traz de volta.
            .setDeleteIntent(StatusNotificationReviveReceiver.pendingIntent(context))
        if (paused) {
            builder.addAction(0, str(R.string.resume_notifications), NotificationActions.resume(context))
        } else {
            builder.addAction(0, str(R.string.pause_for, formatDuration(pauseMinutes)), NotificationActions.snooze(context, pauseMinutes))
        }
        return builder.build()
    }

    /** Mostra uma revisão; [image] é o quadro da detecção, se houver. */
    /** [pauseMinutes] = duração do botão "Pausar" (tempo da pausa dos ajustes). */
    fun showReview(context: Context, review: ReviewMessage, image: Bitmap?, pauseMinutes: Int) {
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
            // Abre o ao vivo já gravando. O código próprio evita trocar o intent do toque no aviso.
            .addAction(
                0,
                str(R.string.record),
                openApp(context, MainActivity.OPEN_RECORD, null, "record|${review.camera}".hashCode(), camera = review.camera),
            )
            .addAction(0, str(R.string.mark_reviewed), NotificationActions.markReviewed(context, review.id, id))
            .addAction(0, str(R.string.pause_for, formatDuration(pauseMinutes)), NotificationActions.snooze(context, pauseMinutes))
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

    /**
     * Câmera ([camera]) ou servidor (null) fora do ar; com [online], troca o aviso pelo de que voltou,
     * sem tocar som. [silent] = outra câmera da mesma queda já tocou.
     */
    fun showOffline(context: Context, camera: String?, online: Boolean = false, silent: Boolean = false) {
        if (!canPost(context)) return
        val id = offlineId(camera)
        val name = camera?.let(::prettyCameraName)
        val title = when {
            name == null -> str(if (online) R.string.online_server_title else R.string.offline_server_title)
            else -> str(if (online) R.string.online_camera_title else R.string.offline_camera_title, name)
        }
        val text = when {
            online -> null
            name == null -> str(R.string.offline_server_text)
            else -> str(R.string.offline_camera_text)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_OFFLINE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setSilent(online || silent)
            .setCategory(if (online) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_ERROR)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setGroup(GROUP_OFFLINE)
            .setContentIntent(
                if (camera == null) {
                    openApp(context, MainActivity.OPEN_STATUS, null, id)
                } else {
                    openApp(context, MainActivity.OPEN_LIVE, null, id, camera = camera)
                },
            )
        text?.let { builder.setStyle(NotificationCompat.BigTextStyle().bigText(it)) }
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            // Permissão retirada entre a checagem e o envio: nada a fazer.
        }
    }

    fun cancelOffline(context: Context, camera: String?) {
        NotificationManagerCompat.from(context).cancel(offlineId(camera))
    }

    /** CPU ([memory] = false) ou memória do servidor alta há alguns minutos. */
    fun showHighUsage(context: Context, memory: Boolean, percent: Int, minutes: Int) {
        if (!canPost(context)) return
        val id = usageId(memory)
        val builder = NotificationCompat.Builder(context, CHANNEL_USAGE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(str(if (memory) R.string.usage_mem_title else R.string.usage_cpu_title, percent))
            .setContentText(str(R.string.usage_text, formatDuration(minutes)))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openApp(context, MainActivity.OPEN_STATUS, null, id))
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            // Permissão retirada entre a checagem e o envio: nada a fazer.
        }
    }

    fun cancelHighUsage(context: Context, memory: Boolean) {
        NotificationManagerCompat.from(context).cancel(usageId(memory))
    }

    private fun usageId(memory: Boolean) = (if (memory) "usage|mem" else "usage|cpu").hashCode()

    private fun offlineId(camera: String?) = "offline|${camera.orEmpty()}".hashCode()

    /** "Pessoa e Carro · Garagem" / "João (Pessoa) · Garagem". */
    fun reviewTitle(review: ReviewMessage): String {
        val labels = review.labels.map(Labels::name)
        val what = when {
            labels.isEmpty() -> str(if (review.severity == ReviewMessage.ALERT) R.string.alert else R.string.detection)
            labels.size == 1 -> labels[0]
            else -> labels.mapIndexed { i, l -> if (i == 0) l else l.lowercase() }
                .let { str(R.string.list_and, it.dropLast(1).joinToString(", "), it.last()) }
        }
        val who = review.subLabels.takeIf { it.isNotEmpty() }?.joinToString(", ")
        val subject = if (who != null) "$who ($what)" else what
        return "$subject · ${prettyCameraName(review.camera)}"
    }

    fun reviewText(review: ReviewMessage): String = listOfNotNull(
        str(if (review.severity == ReviewMessage.ALERT) R.string.alert else R.string.detection),
        review.zones.takeIf { it.isNotEmpty() }
            ?.joinToString(", ") { prettyCameraName(it) }
            ?.let { plural(R.plurals.zones_list, review.zones.size, it) },
    ).joinToString(" · ")

    private fun openApp(
        context: Context,
        open: String,
        eventId: String?,
        requestCode: Int,
        reviewId: String? = null,
        camera: String? = null,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN, open)
            eventId?.let { putExtra(MainActivity.EXTRA_EVENT_ID, it) }
            reviewId?.let { putExtra(MainActivity.EXTRA_REVIEW_ID, it) }
            camera?.let { putExtra(MainActivity.EXTRA_CAMERA, it) }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
