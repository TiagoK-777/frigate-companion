package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset

class NotificationsTest {

    private val utc = ZoneOffset.UTC

    /** Segunda-feira, 30/11/2026, às [hour]:[minute] (UTC). */
    private fun monday(hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 11, 30, hour, minute).toInstant(utc).toEpochMilli()

    private fun review(
        type: String = "new",
        id: String = "r1",
        camera: String = "garagem",
        severity: String = ReviewMessage.ALERT,
        objects: List<String> = listOf("person"),
        zones: List<String> = emptyList(),
    ) = ReviewMessage(type, id, camera, severity, 0.0, objects, emptyList(), zones, listOf("ev1"), null)

    private val on = NotificationSettings(enabled = true)

    // ---------- Agenda ----------

    @Test
    fun agendaPadraoESempre() {
        val s = NotificationSchedule()
        assertTrue(s.isAlways)
        DayOfWeek.entries.forEach { d -> (0 until 24).forEach { h -> assertTrue(s.isActive(d, h)) } }
    }

    @Test
    fun agendaAtravessandoMeiaNoite() {
        val s = NotificationSchedule.everyDay(22, 6)
        assertTrue(s.isActive(DayOfWeek.MONDAY, 22))
        assertTrue(s.isActive(DayOfWeek.MONDAY, 23))
        assertTrue(s.isActive(DayOfWeek.TUESDAY, 0))
        assertTrue(s.isActive(DayOfWeek.TUESDAY, 5))
        assertFalse(s.isActive(DayOfWeek.TUESDAY, 6))
        assertFalse(s.isActive(DayOfWeek.TUESDAY, 12))
        assertEquals(8 * 7, s.activeHours)
    }

    @Test
    fun agendaDiasUteis() {
        val s = NotificationSchedule.weekdays(8, 18)
        assertTrue(s.isActive(DayOfWeek.FRIDAY, 8))
        assertTrue(s.isActive(DayOfWeek.FRIDAY, 17))
        assertFalse(s.isActive(DayOfWeek.FRIDAY, 18))
        assertFalse(s.isActive(DayOfWeek.SATURDAY, 10))
    }

    @Test
    fun agendaMarcarEDesmarcar() {
        val s = NotificationSchedule.NEVER.with(DayOfWeek.SUNDAY, 3, true)
        assertTrue(s.isActive(DayOfWeek.SUNDAY, 3))
        assertEquals(1, s.activeHours)
        assertTrue(s.with(DayOfWeek.SUNDAY, 3, false).isNever)
        // Sem mudança devolve a mesma instância (evita recomposição à toa durante o arrasto).
        assertTrue(s.with(DayOfWeek.SUNDAY, 3, true) === s)
    }

    @Test
    fun agendaGuardaELe() {
        val s = NotificationSchedule.weekdays(8, 18).with(DayOfWeek.SUNDAY, 23, true)
        assertEquals(s, NotificationSchedule.decode(s.encode()))
        assertEquals(NotificationSchedule.ALWAYS, NotificationSchedule.decode(null))
        assertEquals(NotificationSchedule.ALWAYS, NotificationSchedule.decode("lixo"))
    }

    // ---------- Filtros ----------

    @Test
    fun desligadoOuPausadoNaoAvisa() {
        assertFalse(NotificationSettings().accepts(review(), monday(10), utc))
        assertFalse(on.copy(pausedUntil = monday(11)).accepts(review(), monday(10), utc))
        assertTrue(on.copy(pausedUntil = monday(9)).accepts(review(), monday(10), utc))
    }

    @Test
    fun filtraPorSeveridade() {
        assertTrue(on.accepts(review(), monday(10), utc))
        assertFalse(on.accepts(review(severity = ReviewMessage.DETECTION), monday(10), utc))
        assertTrue(on.copy(detections = true).accepts(review(severity = ReviewMessage.DETECTION), monday(10), utc))
        assertFalse(on.copy(alerts = false).accepts(review(), monday(10), utc))
    }

    @Test
    fun filtraPorCameraObjetoEZona() {
        assertFalse(on.copy(cameras = setOf("quintal")).accepts(review(), monday(10), utc))
        assertTrue(on.copy(cameras = setOf("garagem")).accepts(review(), monday(10), utc))

        assertFalse(on.copy(labels = setOf("car")).accepts(review(), monday(10), utc))
        assertTrue(on.copy(labels = setOf("car")).accepts(review(objects = listOf("person", "car")), monday(10), utc))
        // "-verified" (objeto reconhecido) conta como o próprio objeto.
        assertTrue(on.copy(labels = setOf("person")).accepts(review(objects = listOf("person-verified")), monday(10), utc))

    }

    @Test
    fun zonaMarcadaExigeAZonaSoNaPropriaCamera() {
        val portao = on.copy(zones = setOf(NotificationSettings.zoneKey("garagem", "portao")))
        // Câmera com zona marcada: só avisa quando a revisão passa pela zona.
        assertFalse(portao.accepts(review(), monday(10), utc))
        assertFalse(portao.accepts(review(zones = listOf("calcada")), monday(10), utc))
        assertTrue(portao.accepts(review(zones = listOf("calcada", "portao")), monday(10), utc))
        // Outras câmeras (sem zona, ou com zonas não marcadas) avisam normalmente.
        assertTrue(portao.accepts(review(camera = "cozinha"), monday(10), utc))
        assertTrue(portao.accepts(review(camera = "quintal", zones = listOf("portao")), monday(10), utc))
        assertTrue(portao.accepts(review(camera = "quintal", zones = listOf("horta")), monday(10), utc))
    }

    @Test
    fun respeitaAgenda() {
        val noite = on.copy(schedule = NotificationSchedule.everyDay(22, 6))
        assertFalse(noite.accepts(review(), monday(10), utc))
        assertTrue(noite.accepts(review(), monday(23, 30), utc))
        assertTrue(noite.accepts(review(), monday(2), utc))
    }

    @Test
    fun agendaPorCameraSubstituiAPadrao() {
        val s = on.copy(
            schedule = NotificationSchedule.ALWAYS,
            cameraSchedules = mapOf(
                "jardim" to NotificationSchedule.everyDay(20, 6),
                "cozinha" to NotificationSchedule.everyDay(23, 6),
            ),
        )
        assertTrue(s.accepts(review(camera = "jardim"), monday(21), utc))
        assertFalse(s.accepts(review(camera = "cozinha"), monday(21), utc))
        assertTrue(s.accepts(review(camera = "cozinha"), monday(23, 30), utc))
        assertFalse(s.accepts(review(camera = "jardim"), monday(10), utc))
        // Sem agenda própria segue a padrão.
        assertTrue(s.accepts(review(camera = "garagem"), monday(10), utc))
    }

    @Test
    fun agendasPorCameraGuardamELeem() {
        val map = mapOf("jardim" to NotificationSchedule.everyDay(20, 6), "cozinha" to NotificationSchedule.NEVER)
        assertEquals(map, decodeCameraSchedules(encodeCameraSchedules(map)))
        assertEquals(emptyMap<String, NotificationSchedule>(), decodeCameraSchedules(null))
        assertEquals(emptyMap<String, NotificationSchedule>(), decodeCameraSchedules(""))
    }

    // ---------- Repetição e intervalo ----------

    @Test
    fun cadaRevisaoAvisaUmaVez() {
        val gate = NotificationGate()
        assertTrue(gate.shouldNotify(review(), on, monday(10), utc))
        assertFalse(gate.shouldNotify(review(type = "update"), on, monday(10, 1), utc))
        assertFalse(gate.shouldNotify(review(type = "end", id = "r2"), on, monday(10, 2), utc))
    }

    @Test
    fun novaPassagemNaMesmaRevisaoAvisaDeNovo() {
        val tracker = ReviewTracker()
        val r = review(id = "rev", camera = "teste")
        assertEquals("ev1", tracker.onReview(r, on, monday(10), utc)!!.detections.first())
        // Mesma revisão, mesmo objeto: nada.
        assertNull(tracker.onReview(r.copy(type = "update"), on, monday(10, 1), utc))
        // Outra pessoa (ou outra passagem) entra na revisão ainda aberta: avisa, com ela em primeiro.
        val segunda = tracker.onReview(r.copy(type = "update", detections = listOf("ev1", "ev2")), on, monday(10, 2), utc)
        assertEquals(listOf("ev2", "ev1"), segunda!!.detections)
        assertNull(tracker.onReview(r.copy(type = "update", detections = listOf("ev1", "ev2")), on, monday(10, 3), utc))
    }

    @Test
    fun novaPassagemRespeitaIntervalo() {
        val tracker = ReviewTracker()
        val s = on.copy(cooldownMinutes = 5)
        val r = review(id = "rev", camera = "teste")
        assertNotNull(tracker.onReview(r, s, monday(10), utc))
        assertNull(tracker.onReview(r.copy(type = "update", detections = listOf("ev1", "ev2")), s, monday(10, 2), utc))
        assertNotNull(tracker.onReview(r.copy(type = "update", detections = listOf("ev1", "ev2", "ev3")), s, monday(10, 6), utc))
    }

    @Test
    fun comZonaSoAvisaObjetoNovoQueEntrouNaZona() {
        val tracker = ReviewTracker()
        val s = on.copy(zones = setOf(NotificationSettings.zoneKey("casa", "alarme")))
        val r = review(id = "rev", camera = "casa")
        tracker.onObject(ObjectUpdate("ev1", "casa", "person", listOf("alarme")), s, monday(10), utc)
        assertNotNull(tracker.onReview(r, s, monday(10), utc))
        // ev2 entra na revisão fora da zona: não avisa.
        val r2 = r.copy(type = "update", zones = listOf("alarme"), detections = listOf("ev1", "ev2"))
        assertNull(tracker.onReview(r2, s, monday(10, 1), utc))
        // ev2 entra na zona: avisa.
        val avisos = tracker.onObject(ObjectUpdate("ev2", "casa", "person", listOf("alarme")), s, monday(10, 2), utc)
        assertEquals("ev2", avisos.single().detections.first())
    }

    @Test
    fun atualizacaoQuePassaNoFiltroAvisa() {
        val gate = NotificationGate()
        val carros = on.copy(labels = setOf("car"))
        assertFalse(gate.shouldNotify(review(), carros, monday(10), utc))
        // O carro apareceu depois: agora avisa.
        assertTrue(gate.shouldNotify(review(type = "update", objects = listOf("person", "car")), carros, monday(10), utc))
    }

    @Test
    fun intervaloPorCamera() {
        val gate = NotificationGate()
        val s = on.copy(cooldownMinutes = 5)
        assertTrue(gate.shouldNotify(review(id = "a"), s, monday(10), utc))
        assertFalse(gate.shouldNotify(review(id = "b"), s, monday(10, 2), utc))
        assertTrue(gate.shouldNotify(review(id = "c", camera = "quintal"), s, monday(10, 2), utc))
        assertTrue(gate.shouldNotify(review(id = "d"), s, monday(10, 6), utc))
        // A revisão silenciada pelo intervalo não avisa depois.
        assertFalse(gate.shouldNotify(review(id = "b", type = "update"), s, monday(10, 20), utc))
    }

    // ---------- Zonas vindas dos objetos (tópico events) ----------

    private fun objectMessage(id: String, camera: String, entered: List<String>): String {
        val inner = """{"type":"update","before":{},"after":{"id":"$id","camera":"$camera","label":"person",""" +
            """"current_zones":${entered.joinToString(",", "[", "]") { "\"$it\"" }},""" +
            """"entered_zones":${entered.joinToString(",", "[", "]") { "\"$it\"" }}}}"""
        return """{"topic":"events","payload":${kotlinx.serialization.json.JsonPrimitive(inner)}}"""
    }

    /** Sequência real (Frigate 0.18): revisão já nasce alerta sem zona; a zona só chega pelo objeto. */
    @Test
    fun zonaQueChegaPeloObjetoLiberaAviso() {
        val tracker = ReviewTracker()
        val s = on.copy(zones = setOf(NotificationSettings.zoneKey("casa", "alarme")))
        val r = review(id = "rev", camera = "casa")

        assertNull(tracker.onReview(r, s, monday(10), utc))
        val obj = ObjectUpdate.fromWebSocket(objectMessage("ev1", "casa", listOf("alarme")))!!
        assertEquals(listOf("alarme"), obj.enteredZones)
        val avisos = tracker.onObject(obj, s, monday(10), utc)
        assertEquals(1, avisos.size)
        assertEquals(listOf("alarme"), avisos[0].zones)
        // Mais atualizações do mesmo objeto não repetem o aviso.
        assertTrue(tracker.onObject(obj, s, monday(10), utc).isEmpty())
        assertNull(tracker.onReview(r.copy(type = "end", zones = listOf("alarme")), s, monday(10, 1), utc))
    }

    @Test
    fun objetoAntesDaRevisaoTambemConta() {
        val tracker = ReviewTracker()
        val s = on.copy(zones = setOf(NotificationSettings.zoneKey("casa", "alarme")))
        tracker.onObject(ObjectUpdate("ev1", "casa", "person", listOf("alarme")), s, monday(10), utc)
        assertNotNull(tracker.onReview(review(id = "rev", camera = "casa"), s, monday(10), utc))
    }

    @Test
    fun zonaDeOutraRevisaoNaoLibera() {
        val tracker = ReviewTracker()
        val s = on.copy(zones = setOf(NotificationSettings.zoneKey("casa", "alarme")))
        assertNull(tracker.onReview(review(id = "rev", camera = "casa"), s, monday(10), utc))
        // Objeto que não pertence à revisão (ev2) entrando na zona.
        assertTrue(tracker.onObject(ObjectUpdate("ev2", "casa", "person", listOf("alarme")), s, monday(10), utc).isEmpty())
        assertTrue(tracker.onObject(ObjectUpdate("ev1", "casa", "person", listOf("calcada")), s, monday(10), utc).isEmpty())
    }

    // ---------- Mensagens do WebSocket ----------

    @Test
    fun leMensagemDoWebSocket() {
        val inner = """
            {"type":"new","before":{},"after":{"id":"1700000000.0-abc","camera":"garagem",
            "start_time":1700000000.5,"end_time":null,"severity":"alert",
            "thumb_path":"/media/frigate/clips/review/thumb-garagem-1700000000.0-abc.webp",
            "data":{"detections":["1700000000.0-ev"],"objects":["person","car-verified"],
            "sub_labels":["Joao"],"zones":["portao"],"audio":[]}}}
        """.trimIndent()
        val text = """{"topic":"reviews","payload":${kotlinx.serialization.json.JsonPrimitive(inner)}}"""
        val r = ReviewMessage.fromWebSocket(text)
        assertNotNull(r)
        r!!
        assertEquals("new", r.type)
        assertEquals("garagem", r.camera)
        assertEquals(ReviewMessage.ALERT, r.severity)
        assertEquals(listOf("person", "car"), r.labels)
        assertEquals(listOf("Joao"), r.subLabels)
        assertEquals(listOf("portao"), r.zones)
        assertEquals(listOf("1700000000.0-ev"), r.detections)
        assertEquals(1700000000.5, r.startTime, 0.0001)
    }

    @Test
    fun aceitaPayloadComoObjetoESubLabelComScore() {
        val text = """{"topic":"reviews","payload":{"type":"update","after":{"id":"x","camera":"c",
            "severity":"detection","data":{"objects":["dog"],"sub_labels":[["Rex",0.9]]}}}}"""
        val r = ReviewMessage.fromWebSocket(text)!!
        assertEquals("update", r.type)
        assertEquals(listOf("Rex"), r.subLabels)
        assertEquals(emptyList<String>(), r.zones)
    }

    @Test
    fun ignoraOutrosTopicos() {
        assertNull(ReviewMessage.fromWebSocket("""{"topic":"stats","payload":"{}"}"""))
        assertNull(ReviewMessage.fromWebSocket("não é json"))
        assertNull(ReviewMessage.fromWebSocket("""{"topic":"reviews","payload":"{\"type\":\"new\"}"}"""))
    }
}
