package com.aistudio.bravova.adapters

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.os.Handler
import android.os.Looper

/**
 * ¿Hay internet? Lo dice el sistema y cambia en vivo. Se usa para guardar un pedido como
 * "Esperando conexión" y confirmarlo solo en cuanto vuelve la red.
 */
class Connectivity(context: Context) {
    /** null hasta que el sistema responde por primera vez: nunca se confirma con un "hay internet" supuesto */
    var isOnline: Boolean? by mutableStateOf(null)
        private set

    /** Solo cuando el sistema dijo que no hay red */
    val isOffline: Boolean get() = isOnline == false

    private val main = Handler(Looper.getMainLooper())

    init {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val current = manager.getNetworkCapabilities(manager.activeNetwork)
        isOnline = current?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                main.post { isOnline = online }
            }

            override fun onLost(network: Network) {
                main.post { isOnline = false }
            }
        })
    }
}
