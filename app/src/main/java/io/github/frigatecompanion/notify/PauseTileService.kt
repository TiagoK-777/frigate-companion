package io.github.frigatecompanion.notify

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.frigatecompanion.R
import io.github.frigatecompanion.container
import io.github.frigatecompanion.data.NotificationSettings
import io.github.frigatecompanion.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bloco nas Configurações rápidas: tocar pausa as notificações por 1 hora (ou retoma, se já
 * estiverem pausadas). Segurar o bloco abre os ajustes de notificação no app.
 */
class PauseTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val container = applicationContext.container
        container.scope.launch {
            container.notificationSettings.update { s ->
                if (!s.enabled) s else s.copy(pausedUntil = nextPause(s, System.currentTimeMillis()))
            }
            refresh()
        }
    }

    private fun refresh() {
        val container = applicationContext.container
        container.scope.launch {
            val settings = container.notificationSettings.settings.first()
            withContext(Dispatchers.Main) { render(settings) }
        }
    }

    private fun render(s: NotificationSettings) {
        val tile = qsTile ?: return
        val now = System.currentTimeMillis()
        tile.label = str(R.string.tile_label)
        when {
            !s.enabled -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = str(R.string.tile_off)
            }
            s.isPaused(now) -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = str(R.string.tile_paused, Notifier.formatClock(s.pausedUntil))
            }
            else -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = str(R.string.tile_on)
            }
        }
        tile.updateTile()
    }

    companion object {
        const val PAUSE_MINUTES = 60

        /** Pede ao sistema para redesenhar o bloco (pausa mudou pelo app ou pela notificação). */
        fun requestUpdate(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, PauseTileService::class.java)) }
        }
    }
}

/** Pausado = retoma agora (0); ativo = pausa por [PauseTileService.PAUSE_MINUTES] a partir de [now]. */
internal fun nextPause(s: NotificationSettings, now: Long): Long =
    if (s.isPaused(now)) 0 else now + PauseTileService.PAUSE_MINUTES * 60_000L
