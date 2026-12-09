package io.github.frigatecompanion.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Lista de câmeras em cache, compartilhada entre as telas, já na ordem escolhida pelo usuário
 * ([order], guardada no celular). Assim início, grade e ao vivo mostram sempre a mesma ordem.
 */
class CameraStore(private val api: FrigateApi, order: Flow<List<String>>, scope: CoroutineScope) {
    private val fromServer = MutableStateFlow<List<Camera>>(emptyList())
    val state: StateFlow<List<Camera>> = combine(fromServer, order, ::applyCameraOrder)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun refresh(): Result<List<Camera>> = try {
        val cameras = api.getCameras()
        fromServer.value = cameras
        Result.success(cameras)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun clear() {
        fromServer.value = emptyList()
    }
}

/**
 * Põe as câmeras na ordem salva. As que não estão na lista (câmera nova no Frigate) vão para o
 * fim, na ordem do Frigate; nomes salvos que não existem mais são ignorados.
 */
fun applyCameraOrder(cameras: List<Camera>, order: List<String>): List<Camera> {
    if (order.isEmpty()) return cameras
    val position = order.withIndex().associate { it.value to it.index }
    // sortedBy é estável: as que ficam sem posição mantêm a ordem do Frigate entre si.
    return cameras.sortedBy { position[it.name] ?: Int.MAX_VALUE }
}
