package io.github.frigatecompanion.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Escolhe entre o endereço principal e o local (opcional) da conexão.
 *
 * Sem endereço local, sempre o principal. Com ele, a cada mudança de rede (e ao abrir o app)
 * testa rapidamente se o Frigate responde no endereço local: respondeu = usa o local
 * (Wi-Fi de casa, ou VPN que alcance a rede de casa); não respondeu = volta ao principal.
 * Não depende do nome do Wi-Fi, então não precisa da permissão de localização.
 */
class AddressSelector(
    context: Context,
    private val settings: SettingsRepository,
    private val api: () -> FrigateApi,
    private val scope: CoroutineScope,
) {
    private val _usingLocal = MutableStateFlow(false)

    /** true = as requisições estão indo para o endereço local. */
    val usingLocal: StateFlow<Boolean> = _usingLocal.asStateFlow()

    /** Conexão em uso, com o [ConnectionSettings.baseUrl] já trocado quando é o local. */
    val effective: ConnectionSettings
        get() {
            val s = settings.current
            return if (_usingLocal.value && s.hasLocalAddress) s.withLocalAddress() else s
        }

    private val checks = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (unit in checks) {
                // Espera a rede nova assentar (DHCP, VPN) antes de testar.
                delay(SETTLE_MS)
                evaluate()
            }
        }
        // Endereço local mudou nos ajustes: decide de novo.
        scope.launch {
            settings.state.filterNotNull().map { it.localUrl }.distinctUntilChanged().collect { refresh() }
        }
        val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        runCatching {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refresh()
                override fun onLost(network: Network) = refresh()
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    // Só interessa quando a rede passa a funcionar (validada), não cada ajuste de sinal.
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) refresh()
                }
            })
        }
    }

    /** Pede uma nova decisão (rede mudou, app voltou para a frente). */
    fun refresh() {
        checks.trySend(Unit)
    }

    private suspend fun evaluate() {
        val s = settings.current
        val local = s.hasLocalAddress && api().isReachable(s.localUrl)
        if (local != _usingLocal.value) {
            _usingLocal.value = local
            api().onAddressChanged()
        }
    }

    private companion object {
        const val SETTLE_MS = 300L
    }
}
