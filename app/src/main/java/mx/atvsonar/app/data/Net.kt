package mx.atvsonar.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * ¿Hay internet que funcione? Usa la validación de Android (no basta con estar conectado
 * a un Wi-Fi: tiene que tener salida real). Sin internet la app muestra solo lo local.
 */
object Net {
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online
    @Volatile private var unmeteredNets = HashSet<Network>()
    /** ¿Hay una red sin costo por datos (Wi-Fi o similar)? */
    fun isUnmetered(): Boolean = synchronized(nets) { unmeteredNets.isNotEmpty() }
    private var started = false
    private val nets = HashSet<Network>()

    fun isOnline() = _online.value

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        _online.value = cm.getNetworkCapabilities(cm.activeNetwork)?.let { ok(it) } ?: false
        val req = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        runCatching {
            cm.registerNetworkCallback(req, object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    synchronized(nets) {
                        if (ok(caps)) nets += network else nets -= network
                        if (ok(caps) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) unmeteredNets += network else unmeteredNets -= network
                        _online.value = nets.isNotEmpty()
                    }
                }
                override fun onLost(network: Network) {
                    synchronized(nets) { nets -= network; unmeteredNets -= network; _online.value = nets.isNotEmpty() }
                }
            })
        }
    }

    private fun ok(c: NetworkCapabilities) =
        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
