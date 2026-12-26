package io.github.frigatecompanion.ui.components

import java.time.format.FormatStyle
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

object Labels {
    private val names = mapOf(
        "person" to R.string.label_person,
        "car" to R.string.label_car,
        "motorcycle" to R.string.label_motorcycle,
        "bicycle" to R.string.label_bicycle,
        "truck" to R.string.label_truck,
        "bus" to R.string.label_bus,
        "dog" to R.string.label_dog,
        "cat" to R.string.label_cat,
        "bird" to R.string.label_bird,
        "horse" to R.string.label_horse,
        "package" to R.string.label_package,
        "face" to R.string.label_face,
        "license_plate" to R.string.label_license_plate,
        "on_demand" to R.string.label_on_demand,
    )

    fun name(label: String): String =
        names[label]?.let { str(it) } ?: label.replace('_', ' ').replaceFirstChar { it.uppercase() }

    fun icon(label: String): ImageVector = when (label) {
        "person" -> Icons.Filled.Person
        "car" -> Icons.Filled.DirectionsCar
        "motorcycle" -> Icons.Filled.TwoWheeler
        "bicycle" -> Icons.Filled.PedalBike
        "truck" -> Icons.Filled.LocalShipping
        "bus" -> Icons.Filled.DirectionsBus
        "dog", "cat", "bird", "horse", "bear", "deer" -> Icons.Filled.Pets
        "package" -> Icons.Filled.Inventory2
        "face" -> Icons.Filled.Face
        "license_plate" -> Icons.Filled.Badge
        "on_demand" -> Icons.Filled.Videocam
        else -> Icons.Filled.CenterFocusWeak
    }

    fun color(label: String): Color = when (label) {
        "person", "face" -> Color(0xFF5CC8FF)
        "car", "motorcycle", "bicycle", "truck", "bus", "license_plate" -> Color(0xFFFFB74D)
        "dog", "cat", "bird", "horse", "bear", "deer" -> Color(0xFF81C784)
        "package" -> Color(0xFFCE93D8)
        else -> Color(0xFFB0BEC5)
    }
}

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

private fun Double.toLocalDateTime() =
    Instant.ofEpochMilli((this * 1000).toLong()).atZone(ZoneId.systemDefault())

fun formatTime(epochSeconds: Double): String = epochSeconds.toLocalDateTime().format(timeFormat)

fun formatDay(epochSeconds: Double): String {
    val date = epochSeconds.toLocalDateTime().toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> str(R.string.today)
        today.minusDays(1) -> str(R.string.yesterday)
        // Formato curto do idioma do app (dd/MM/yyyy, MM/dd/yyyy...).
        else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT))
    }
}

fun formatDateTime(epochSeconds: Double): String =
    "${formatDay(epochSeconds)}, ${formatTime(epochSeconds)}"

fun formatDuration(start: Double, end: Double?): String {
    if (end == null) return str(R.string.event_in_progress)
    val total = (end - start).roundToInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return if (m > 0) "${m}min ${s}s" else "${s}s"
}

/** Há quanto tempo, em minutos ou horas: "agora", "há 26 min", "há 3 h". */
fun formatAge(seconds: Double): String {
    val minutes = (seconds / 60).toInt()
    return when {
        minutes < 1 -> str(R.string.age_now)
        minutes < 60 -> str(R.string.age_minutes, minutes)
        else -> str(R.string.age_hours, minutes / 60)
    }
}

/** null também para 0: é o que o Frigate põe nos eventos manuais, que não têm detecção. */
fun formatScore(score: Double?): String? = score?.takeIf { it > 0 }?.let { "${(it * 100).roundToInt()}%" }
