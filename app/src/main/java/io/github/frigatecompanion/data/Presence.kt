package io.github.frigatecompanion.data

import kotlinx.serialization.Serializable

/** Se o celular está em casa (no Wi-Fi de casa) ou fora. */
enum class Presence { HOME, AWAY }

/** O que muda nas notificações fora de casa. */
@Serializable
enum class AwayMode {
    /** Nada: vale o mesmo horário de casa. */
    SAME,

    /** Avisa a qualquer hora, ignorando o horário padrão e o das câmeras. */
    ALWAYS,

    /** Usa um horário próprio para quando estiver fora. */
    SCHEDULE,
}

/** Wi-Fi atual, do ponto de vista do app. */
sealed interface WifiState {
    data object NotConnected : WifiState

    /** Conectado, mas o Android escondeu o nome (sem permissão de localização ou localização desligada). */
    data object Unreadable : WifiState

    data class Connected(val ssid: String) : WifiState

    companion object {
        /** SSID como o Android devolve: entre aspas, ou "<unknown ssid>" quando escondido. */
        fun fromSsid(raw: String?): WifiState {
            val ssid = raw?.trim()?.removeSurrounding("\"")
            return if (ssid.isNullOrBlank() || ssid == UNKNOWN_SSID) Unreadable else Connected(ssid)
        }

        private const val UNKNOWN_SSID = "<unknown ssid>"
    }
}

/**
 * Decide em casa / fora a partir do Wi-Fi. Chegar em casa vale na hora; sair só depois de
 * [awayDelayMillis] longe da rede de casa, para uma queda rápida do Wi-Fi ou o roteador
 * reiniciando não trocarem o modo. Sem informação (Wi-Fi desligado, nome escondido) conta como
 * fora: no pior caso chega aviso a mais, nunca a menos.
 */
class PresenceTracker(var awayDelayMillis: Long = DEFAULT_AWAY_DELAY_MS) {
    var presence: Presence = Presence.AWAY
        private set
    private var leftAt: Long? = null

    fun update(wifi: WifiState, homeSsids: Set<String>, nowMillis: Long): Presence {
        val atHome = wifi is WifiState.Connected && wifi.ssid in homeSsids
        when {
            atHome -> {
                presence = Presence.HOME
                leftAt = null
            }
            presence == Presence.HOME -> {
                val since = leftAt ?: nowMillis.also { leftAt = it }
                if (nowMillis - since >= awayDelayMillis) {
                    presence = Presence.AWAY
                    leftAt = null
                }
            }
        }
        return presence
    }

    /** Quando conferir de novo para confirmar a saída de casa, ou null se nada pendente. */
    fun recheckAt(): Long? = leftAt?.plus(awayDelayMillis)

    companion object {
        const val DEFAULT_AWAY_DELAY_MS = 3 * 60_000L
    }
}

/** Situação do modo em casa / fora, para mostrar na tela de ajustes e na notificação fixa. */
data class PresenceStatus(val presence: Presence, val wifi: WifiState)
