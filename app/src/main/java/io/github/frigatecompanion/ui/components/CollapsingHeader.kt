package io.github.frigatecompanion.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cabeçalho no padrão "quick return" (Material: enterAlways):
 * - rolar a lista para baixo recolhe o cabeçalho;
 * - qualquer rolagem para cima o traz de volta na hora (não precisa voltar ao início);
 * - ao soltar, ele termina de abrir ou fechar (nunca fica pela metade).
 */
@Stable
class CollapsingHeaderState {
    /** Altura total do cabeçalho, medida no layout (não é estado de composição). */
    internal var heightPx = 0f

    /** 0 = totalmente visível; -heightPx = totalmente recolhido. */
    var offsetPx by mutableFloatStateOf(0f)
        private set

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (heightPx == 0f) return Offset.Zero
            val old = offsetPx
            offsetPx = (offsetPx + available.y).coerceIn(-heightPx, 0f)
            // Consome o que o cabeçalho usou: primeiro ele anda, depois a lista rola.
            return Offset(0f, offsetPx - old)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle()
            return Velocity.Zero
        }
    }

    private suspend fun settle() {
        if (offsetPx == 0f || offsetPx == -heightPx) return
        val target = if (offsetPx < -heightPx / 2) -heightPx else 0f
        animate(offsetPx, target) { value, _ -> offsetPx = value }
    }
}

@Composable
fun rememberCollapsingHeaderState() = remember { CollapsingHeaderState() }

/**
 * Tela com cabeçalho recolhível sobre um conteúdo rolável.
 * O cabeçalho deve usar `windowInsets = WindowInsets(0)` no TopAppBar:
 * a área da barra de status é tratada aqui e continua sempre visível.
 */
@Composable
fun CollapsingHeaderScaffold(
    header: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    state: CollapsingHeaderState = rememberCollapsingHeaderState(),
    content: @Composable BoxScope.() -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    Column(
        modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .nestedScroll(state.connection),
    ) {
        Layout(
            content = { Column(Modifier.background(background), content = header) },
            modifier = Modifier.clipToBounds(),
        ) { measurables, constraints ->
            val placeable = measurables.first().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            state.heightPx = placeable.height.toFloat()
            val offset = state.offsetPx.coerceIn(-state.heightPx, 0f).roundToInt()
            // A altura ocupada encolhe junto: a lista ganha o espaço liberado.
            layout(placeable.width, placeable.height + offset) { placeable.place(0, offset) }
        }
        // Quando a barra inferior do app some, os botões do sistema ficam por baixo:
        // reserva esse espaço (com a barra visível, o inset já foi consumido e isto vale 0).
        Box(
            Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().clipToBounds(),
            content = content,
        )
    }
}

/**
 * Visibilidade da barra inferior: some ao rolar para baixo e volta ao rolar para cima.
 * Usa um pequeno acúmulo para não piscar com movimentos mínimos do dedo.
 */
@Stable
class BottomBarScrollState {
    var visible by mutableStateOf(true)

    private var accumulated = 0f

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy == 0f) return Offset.Zero
            // Zera o acúmulo quando o sentido muda.
            if ((dy > 0) != (accumulated > 0)) accumulated = 0f
            accumulated += dy
            if (abs(accumulated) > THRESHOLD_PX) {
                visible = accumulated > 0
                accumulated = 0f
            }
            return Offset.Zero
        }
    }

    private companion object {
        const val THRESHOLD_PX = 24f
    }
}
