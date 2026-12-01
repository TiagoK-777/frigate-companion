package io.github.frigatecompanion.notify

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.github.frigatecompanion.data.WifiState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Acompanha o Wi-Fi pelo `NetworkCallback` do Android (sem consultar de tempos em tempos).
 * O nome da rede só aparece com permissão de localização e com a localização do aparelho ligada;
 * sem isso o resultado é [WifiState.Unreadable].
 */
object WifiMonitor {

    fun states(context: Context): Flow<WifiState> = callbackFlow {
        val app = context.applicationContext
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        var wifiNetwork: Network? = null

        fun read(caps: NetworkCapabilities): WifiState = when {
            !hasLocationPermission(app) -> WifiState.Unreadable
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                WifiState.fromSsid((caps.transportInfo as? WifiInfo)?.ssid)
            else -> @Suppress("DEPRECATION") WifiState.fromSsid(
                app.getSystemService(WifiManager::class.java).connectionInfo?.ssid,
            )
        }

        val callback = (
            // A partir do Android 12 o nome só vem no callback se pedido explicitamente.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                WifiCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO)
            } else {
                WifiCallback()
            }
            ).apply {
            onChanged = { network, caps ->
                wifiNetwork = network
                trySend(read(caps))
            }
            onGone = { network ->
                if (network == wifiNetwork) {
                    wifiNetwork = null
                    trySend(WifiState.NotConnected)
                }
            }
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        connectivity.registerNetworkCallback(request, callback)
        // Sem Wi-Fi o callback nunca é chamado: depois de um instante, assume desconectado.
        launch {
            delay(1_500)
            if (wifiNetwork == null) trySend(WifiState.NotConnected)
        }
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Necessária para ler o Wi-Fi com o app fechado ("Permitir o tempo todo"). */
    fun hasBackgroundLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(context: Context): Boolean =
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
}

/** Callback com os dois construtores: o que recebe `flags` só existe no Android 12+. */
private class WifiCallback : ConnectivityManager.NetworkCallback {
    constructor() : super()

    @RequiresApi(Build.VERSION_CODES.S)
    constructor(flags: Int) : super(flags)

    var onChanged: (Network, NetworkCapabilities) -> Unit = { _, _ -> }
    var onGone: (Network) -> Unit = {}

    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onChanged(network, caps)

    override fun onLost(network: Network) = onGone(network)
}
