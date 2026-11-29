package io.github.frigatecompanion.ui.components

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

object Labels {
    private val names = mapOf(
        "person" to "Pessoa",
        "car" to "Carro",
        "motorcycle" to "Moto",
        "bicycle" to "Bicicleta",
        "truck" to "Caminhão",
        "bus" to "Ônibus",
        "dog" to "Cachorro",
        "cat" to "Gato",
        "bird" to "Pássaro",
        "horse" to "Cavalo",
        "package" to "Pacote",
        "face" to "Rosto",
        "license_plate" to "Placa",
    )

    fun name(label: String): String =
        names[label] ?: label.replace('_', ' ').replaceFirstChar { it.uppercase() }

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
private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

private fun Double.toLocalDateTime() =
    Instant.ofEpochMilli((this * 1000).toLong()).atZone(ZoneId.systemDefault())

fun formatTime(epochSeconds: Double): String = epochSeconds.toLocalDateTime().format(timeFormat)

fun formatDay(epochSeconds: Double): String {
    val date = epochSeconds.toLocalDateTime().toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> "Hoje"
        today.minusDays(1) -> "Ontem"
        else -> date.format(dateFormat)
    }
}

fun formatDateTime(epochSeconds: Double): String =
    "${formatDay(epochSeconds)}, ${formatTime(epochSeconds)}"

fun formatDuration(start: Double, end: Double?): String {
    if (end == null) return "Em andamento"
    val total = (end - start).roundToInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return if (m > 0) "${m}min ${s}s" else "${s}s"
}

fun formatScore(score: Double?): String? = score?.let { "${(it * 100).roundToInt()}%" }
