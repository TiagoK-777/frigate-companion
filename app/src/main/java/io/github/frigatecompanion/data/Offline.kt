package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Lê as métricas que o Frigate publica no WebSocket `/ws` (tópico `stats`, a cada 60 s por padrão).
 * Null se a mensagem não for desse tópico.
 */
fun parseStatsMessage(text: String): ServerStats? {
    val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
    if ((root["topic"] as? JsonPrimitive)?.contentOrNull != "stats") return null
    // O Frigate manda o conteúdo como texto JSON dentro do JSON; aceita também o objeto direto.
    val payload = when (val p = root["payload"]) {
        is JsonPrimitive -> p.contentOrNull?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }
        else -> p
    } ?: return null
    return ServerStats.parse(payload)
}

/**
 * Decide quando avisar que uma câmera ou o servidor saiu do ar: só depois de um tempo seguido
 * fora e uma vez por queda. Os instantes são em milissegundos de um relógio que não volta atrás.
 */
class OfflineTracker {
    private val since = HashMap<String, Long>()
    private val alertedKeys = mutableSetOf<String>()
    private var lastSample: Long? = null
    private var serverSince: Long? = null

    /** Quem já teve o aviso de queda e ainda não voltou (câmeras e [SERVER]). */
    val alerted: Set<String> get() = alertedKeys.toSet()

    /** Avisos dados antes de o serviço reiniciar: não repetir a mesma queda. */
    fun restore(keys: Set<String>) {
        alertedKeys += keys
    }

    /** Esquece as câmeras; devolve as que tinham aviso. */
    fun clearCameras(): Set<String> {
        since.clear()
        val cleared = alertedKeys - SERVER
        alertedKeys.removeAll(cleared)
        return cleared
    }

    /**
     * [due] = fora há tempo suficiente e ainda sem aviso (repete até [markAlerted] ou [postpone]);
     * [recovered] = voltaram depois do aviso; [gone] = avisadas que saíram do Frigate ou do filtro.
     */
    data class Step(val due: List<String>, val recovered: List<String>, val gone: List<String>)

    fun onCameras(offline: Map<String, Boolean>, now: Long, delayMillis: Long): Step {
        // Muito tempo sem notícias (celular dormindo): a câmera pode ter voltado no meio, conta de novo.
        if (lastSample?.let { now - it > MAX_GAP } == true) since.clear()
        lastSample = now
        since.keys.retainAll(offline.keys)
        val due = mutableListOf<String>()
        val recovered = mutableListOf<String>()
        offline.forEach { (name, isOffline) ->
            if (!isOffline) {
                since.remove(name)
                if (alertedKeys.remove(name)) recovered += name
            } else if (name !in alertedKeys && now - since.getOrPut(name) { now } >= delayMillis) {
                due += name
            }
        }
        val gone = alertedKeys.filter { it != SERVER && it !in offline }
        alertedKeys.removeAll(gone.toSet())
        return Step(due, recovered, gone)
    }

    fun markAlerted(key: String) {
        since.remove(key)
        alertedKeys += key
    }

    /** Câmera desligada de propósito no Frigate: só volta a contar a partir de [until]. */
    fun postpone(name: String, until: Long) {
        since[name] = until
    }

    /**
     * Uma tentativa de conexão falhou. [reliable] = a falha aponta para o servidor, e não para o
     * celular (sem rede, em outra rede, dormindo). Devolve true quando é hora de avisar.
     */
    fun onServerFailure(now: Long, delayMillis: Long, reliable: Boolean): Boolean {
        if (!reliable) {
            serverSince = null
            return false
        }
        val start = serverSince ?: now.also { serverSince = it }
        return SERVER !in alertedKeys && now - start >= delayMillis
    }

    /** Conectou; true se havia aviso de servidor fora do ar. */
    fun onServerConnected(): Boolean {
        serverSince = null
        return alertedKeys.remove(SERVER)
    }

    companion object {
        /** Chave do servidor em [alerted]; nome de câmera nunca é vazio. */
        const val SERVER = ""
        private const val MAX_GAP = 10 * 60_000L
    }
}

/**
 * Uso alto (CPU ou memória) do servidor: avisa só depois de [HOLD] seguido no limite ou acima, porque
 * picos curtos são normais, e uma vez até o uso baixar de verdade ([MARGIN] pontos abaixo).
 */
class UsageTracker {
    enum class Result { NONE, DUE, NORMAL }

    private var since: Long? = null
    private var alerted = false

    /** [Result.DUE] repete até [markAlerted]; [Result.NORMAL] = abaixo do limite, tirar o aviso. */
    fun onSample(percent: Double?, limit: Int, now: Long): Result {
        if (percent == null) return Result.NONE
        if (percent < limit) {
            since = null
            if (alerted && percent > limit - MARGIN) return Result.NONE
            alerted = false
            return Result.NORMAL
        }
        if (alerted) return Result.NONE
        val start = since ?: now.also { since = it }
        return if (now - start >= HOLD) Result.DUE else Result.NONE
    }

    fun markAlerted() {
        alerted = true
        since = null
    }

    fun clear() {
        alerted = false
        since = null
    }

    companion object {
        const val HOLD = 5 * 60_000L
        private const val MARGIN = 5
    }
}
