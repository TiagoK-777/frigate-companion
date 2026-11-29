package io.github.frigatecompanion.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lista de câmeras em cache, compartilhada entre as telas. */
class CameraStore(private val api: FrigateApi) {
    private val _state = MutableStateFlow<List<Camera>>(emptyList())
    val state: StateFlow<List<Camera>> = _state.asStateFlow()

    suspend fun refresh(): Result<List<Camera>> = try {
        val cameras = api.getCameras()
        _state.value = cameras
        Result.success(cameras)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun clear() {
        _state.value = emptyList()
    }
}
