// Adapted from Tailscale's Android app (NetworkChangeCallback.kt), BSD-3-Clause.
package dev.vuppienne

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import libtailscale.Libtailscale

/** Tells the Go engine which physical network to use and which DNS servers it has. */
object NetworkChangeCallback {
    private class Info(var caps: NetworkCapabilities? = null, var props: LinkProperties? = null)

    private val networks = mutableMapOf<Network, Info>()
    private var published: List<Any?>? = null

    @Volatile var defaultNetwork: Network? = null
        private set
    @Volatile var listener: ((Network?) -> Unit)? = null
    /** The phone moved between Wi-Fi and mobile data; true when it is now on mobile data. */
    @Volatile var onSwitch: ((Boolean) -> Unit)? = null
    /** The last of the two in use: kept while offline, so Wi-Fi, nothing, mobile data still counts as a switch. */
    private var mobile: Boolean? = null

    fun monitor(cm: ConnectivityManager) {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            // before Android 8 the details do not follow on their own: read them here
            override fun onAvailable(network: Network) = update {
                networks[network] = if (Build.VERSION.SDK_INT >= 26) Info()
                else Info(cm.getNetworkCapabilities(network), cm.getLinkProperties(network))
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                update { networks[network]?.caps = caps }
            override fun onLinkPropertiesChanged(network: Network, props: LinkProperties) =
                update { networks[network]?.props = props }
            override fun onLost(network: Network) = update { networks.remove(network) }
        })
    }

    @Synchronized
    private fun update(change: () -> Unit) {
        change()
        fun pick(validated: Boolean) = networks.entries.filter { (_, i) ->
            val c = i.caps ?: return@filter false
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
                (!validated || c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        }.sortedBy { if (it.value.caps!!.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) 0 else 1 }
            .firstOrNull()?.key
        val chosen = pick(true) ?: pick(false)
        if (chosen != defaultNetwork) {
            defaultNetwork = chosen
            listener?.invoke(chosen)
            val caps = networks[chosen]?.caps
            val now = when {
                caps == null -> null
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> false
                else -> null
            }
            if (now != null) {
                if (mobile == !now) onSwitch?.invoke(now)
                mobile = now
            }
        }
        val props = chosen?.let { networks[it]?.props }
        if (chosen != null && props == null) return // wait for its link properties
        val dns = props?.let { p ->
            p.dnsServers.joinToString(" ") { it.hostAddress ?: "" } + (p.domains?.let { "\n$it" } ?: "")
        } ?: ""
        val gateway = props?.routes?.filter { it.isDefaultRoute && it.gateway != null }
            ?.sortedBy { if (it.gateway is java.net.Inet4Address) 0 else 1 }
            ?.firstNotNullOfOrNull { it.gateway?.hostAddress } ?: ""
        val next = listOf(chosen, props?.interfaceName ?: "", gateway, dns)
        if (next == published) return
        published = next
        Libtailscale.onAndroidNetworkChanged(props?.interfaceName ?: "", chosen?.networkHandle ?: 0L, gateway, dns)
    }
}
