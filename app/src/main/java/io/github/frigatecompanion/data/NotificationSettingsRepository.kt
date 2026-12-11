package io.github.frigatecompanion.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.notificationStore by preferencesDataStore(name = "notifications")

/** Ajustes das notificações, num arquivo separado do da conexão. */
class NotificationSettingsRepository(private val context: Context) {

    private object Keys {
        val ENABLED = booleanPreferencesKey("enabled")
        val ALERTS = booleanPreferencesKey("alerts")
        val DETECTIONS = booleanPreferencesKey("detections")
        val CAMERAS = stringSetPreferencesKey("cameras")
        val LABELS = stringSetPreferencesKey("labels")
        // "camera/zona". A chave antiga "zones" guardava só o nome da zona e é ignorada.
        val ZONES = stringSetPreferencesKey("zone_filters")
        val SCHEDULE = stringPreferencesKey("schedule")
        val CAMERA_SCHEDULES = stringPreferencesKey("camera_schedules")
        val COOLDOWN = intPreferencesKey("cooldown_minutes")
        val SHOW_IMAGE = booleanPreferencesKey("show_image")
        val PAUSED_UNTIL = longPreferencesKey("paused_until")
        val QUICK_PAUSE = intPreferencesKey("quick_pause_minutes")
        val HOME_SSIDS = stringSetPreferencesKey("home_ssids")
        val AWAY_MODE = stringPreferencesKey("away_mode")
        val AWAY_SCHEDULE = stringPreferencesKey("away_schedule")
        val AWAY_DELAY = intPreferencesKey("away_delay_minutes")
    }

    val settings: Flow<NotificationSettings> =
        context.notificationStore.data.map { it.toSettings() }.distinctUntilChanged()

    suspend fun current(): NotificationSettings = settings.first()

    suspend fun update(transform: (NotificationSettings) -> NotificationSettings) {
        context.notificationStore.edit { p -> p.write(transform(p.toSettings())) }
    }

    private fun Preferences.toSettings(): NotificationSettings {
        val defaults = NotificationSettings()
        return NotificationSettings(
            enabled = this[Keys.ENABLED] ?: defaults.enabled,
            alerts = this[Keys.ALERTS] ?: defaults.alerts,
            detections = this[Keys.DETECTIONS] ?: defaults.detections,
            cameras = this[Keys.CAMERAS] ?: emptySet(),
            labels = this[Keys.LABELS] ?: emptySet(),
            zones = this[Keys.ZONES] ?: emptySet(),
            schedule = NotificationSchedule.decode(this[Keys.SCHEDULE]),
            cameraSchedules = decodeCameraSchedules(this[Keys.CAMERA_SCHEDULES]),
            cooldownMinutes = this[Keys.COOLDOWN] ?: defaults.cooldownMinutes,
            showImage = this[Keys.SHOW_IMAGE] ?: defaults.showImage,
            pausedUntil = this[Keys.PAUSED_UNTIL] ?: 0L,
            quickPauseMinutes = this[Keys.QUICK_PAUSE] ?: defaults.quickPauseMinutes,
            homeSsids = this[Keys.HOME_SSIDS] ?: emptySet(),
            awayMode = AwayMode.entries.firstOrNull { it.name == this[Keys.AWAY_MODE] } ?: defaults.awayMode,
            awaySchedule = NotificationSchedule.decode(this[Keys.AWAY_SCHEDULE]),
            awayDelayMinutes = this[Keys.AWAY_DELAY] ?: defaults.awayDelayMinutes,
        )
    }

    private fun MutablePreferences.write(s: NotificationSettings) {
        this[Keys.ENABLED] = s.enabled
        this[Keys.ALERTS] = s.alerts
        this[Keys.DETECTIONS] = s.detections
        this[Keys.CAMERAS] = s.cameras
        this[Keys.LABELS] = s.labels
        this[Keys.ZONES] = s.zones
        this[Keys.SCHEDULE] = s.schedule.encode()
        this[Keys.CAMERA_SCHEDULES] = encodeCameraSchedules(s.cameraSchedules)
        this[Keys.COOLDOWN] = s.cooldownMinutes
        this[Keys.SHOW_IMAGE] = s.showImage
        this[Keys.PAUSED_UNTIL] = s.pausedUntil
        this[Keys.QUICK_PAUSE] = s.quickPauseMinutes
        this[Keys.HOME_SSIDS] = s.homeSsids
        this[Keys.AWAY_MODE] = s.awayMode.name
        this[Keys.AWAY_SCHEDULE] = s.awaySchedule.encode()
        this[Keys.AWAY_DELAY] = s.awayDelayMinutes
    }
}

/** Uma linha por câmera: "jardim=16777215,...". Nomes de câmera do Frigate não têm "=" nem quebra de linha. */
internal fun encodeCameraSchedules(map: Map<String, NotificationSchedule>): String =
    map.entries.sortedBy { it.key }.joinToString("\n") { (camera, schedule) -> "$camera=${schedule.encode()}" }

internal fun decodeCameraSchedules(text: String?): Map<String, NotificationSchedule> =
    text.orEmpty().lineSequence()
        .mapNotNull { line ->
            val camera = line.substringBefore('=', "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            camera to NotificationSchedule.decode(line.substringAfter('='))
        }
        .toMap()
