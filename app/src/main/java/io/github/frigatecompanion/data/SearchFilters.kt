package io.github.frigatecompanion.data

import androidx.annotation.StringRes
import io.github.frigatecompanion.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class SearchPeriod(@StringRes val label: Int, val seconds: Long?) {
    DAY(R.string.period_day, 86_400),
    WEEK(R.string.period_week, 7 * 86_400),
    MONTH(R.string.period_month, 30 * 86_400),
    ALL(R.string.period_all, null),
}

/** Dias escolhidos no calendário (os dois inclusos). */
data class DateRange(val start: LocalDate, val end: LocalDate)

/** Faixa de horário, em qualquer dia. Início depois do fim = passa da meia-noite (22:00 às 05:00). */
data class TimeRange(val start: LocalTime, val end: LocalTime)

/** Ordem dos resultados; [apiValue] é o parâmetro `sort` do Frigate. */
enum class SearchSort(val apiValue: String?, @StringRes val label: Int) {
    /** Padrão do Frigate: relevância na busca por texto ou parecidos; sem busca, os mais recentes. */
    DEFAULT(null, R.string.sort_relevance),
    NEWEST("date_desc", R.string.sort_newest),
    OLDEST("date_asc", R.string.sort_oldest),
    SCORE_HIGH("score_desc", R.string.sort_score_high),
    SCORE_LOW("score_asc", R.string.sort_score_low),
    SPEED_HIGH("speed_desc", R.string.sort_speed_high),
    SPEED_LOW("speed_asc", R.string.sort_speed_low),
}

/** Filtros da busca (os mesmos da tela Explorar do Frigate). Vazio ou nulo = sem filtro. */
data class SearchFilters(
    val cameras: Set<String> = emptySet(),
    val labels: Set<String> = emptySet(),
    val plates: Set<String> = emptySet(),
    val subLabels: Set<String> = emptySet(),
    val zones: Set<String> = emptySet(),
    /** Atributos dos modelos de classificação (0.17+). */
    val attributes: Set<String> = emptySet(),
    val period: SearchPeriod = SearchPeriod.ALL,
    /** Datas escolhidas no calendário; valem no lugar de [period]. */
    val dates: DateRange? = null,
    val time: TimeRange? = null,
    /** Pontuação em %, dentro de [SCORE_RANGE]. */
    val score: IntRange = SCORE_RANGE,
    /** Velocidade estimada na unidade do servidor, dentro de [SPEED_RANGE]. */
    val speed: IntRange = SPEED_RANGE,
    val hasSnapshot: Boolean? = null,
    val hasClip: Boolean? = null,
    /** Já enviado ao Frigate+. */
    val submitted: Boolean? = null,
    val sort: SearchSort = SearchSort.DEFAULT,
) {
    val isEmpty: Boolean get() = this == SearchFilters()

    /** Há algo ligado na folha "Mais filtros" (fora câmeras e objetos, que têm botão próprio). */
    val hasMore: Boolean get() = !copy(cameras = emptySet(), labels = emptySet()).isEmpty

    /** Mantém câmeras e objetos e limpa o resto. */
    fun withoutMore() = SearchFilters(cameras = cameras, labels = labels)

    /** Parâmetros da API; só entra o que está filtrado. */
    fun queryParameters(now: Instant, zone: ZoneId): List<Pair<String, String>> = buildList {
        fun list(name: String, values: Set<String>) {
            if (values.isNotEmpty()) add(name to values.joinToString(","))
        }
        fun time(name: String, epochSeconds: Double) = add(name to String.format(Locale.US, "%.3f", epochSeconds))
        fun flag(name: String, value: Boolean?) {
            if (value != null) add(name to if (value) "1" else "0")
        }
        list("cameras", cameras)
        list("labels", labels)
        list("recognized_license_plate", plates)
        list("sub_labels", subLabels)
        list("zones", zones)
        list("attributes", attributes)
        if (dates != null) {
            time("after", dates.start.atStartOfDay(zone).toEpochSecond().toDouble())
            time("before", dates.end.plusDays(1).atStartOfDay(zone).toEpochSecond().toDouble())
        } else {
            period.seconds?.let { time("after", now.toEpochMilli() / 1000.0 - it) }
        }
        this@SearchFilters.time?.let {
            // 23:59 = até o fim do dia.
            val end = if (it.end == LAST_MINUTE) "24:00" else it.end.format(HOUR_MINUTE)
            add("time_range" to "${it.start.format(HOUR_MINUTE)},$end")
            add("timezone" to zone.id)
        }
        if (score.first > SCORE_RANGE.first) add("min_score" to (score.first / 100.0).toString())
        if (score.last < SCORE_RANGE.last) add("max_score" to (score.last / 100.0).toString())
        if (speed.first > SPEED_RANGE.first) add("min_speed" to speed.first.toString())
        if (speed.last < SPEED_RANGE.last) add("max_speed" to speed.last.toString())
        flag("has_snapshot", hasSnapshot)
        flag("has_clip", hasClip)
        flag("is_submitted", submitted)
        sort.apiValue?.let { add("sort" to it) }
    }

    companion object {
        val SCORE_RANGE = 50..100
        val SPEED_RANGE = 1..150
        val LAST_MINUTE: LocalTime = LocalTime.of(23, 59)
        private val HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    }
}
