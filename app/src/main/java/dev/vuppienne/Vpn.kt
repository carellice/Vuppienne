package dev.vuppienne

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File

enum class Kind(val label: String) { TAILSCALE("Tailscale"), SURFSHARK("Surfshark") }

/**
 * Android runs one VPN at a time. Surfshark runs inside this app as a WireGuard tunnel;
 * Tailscale stays in its own app and is driven with its public connect/disconnect broadcasts.
 */
object Vpn {
    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"
    const val ACTION_TOGGLE = "dev.vuppienne.TOGGLE"
    private const val CHANNEL = "status"

    private lateinit var app: Context
    private val backend by lazy { GoBackend(app) }
    private val tunnel = object : Tunnel {
        override fun getName() = "surfshark"
        override fun onStateChange(newState: Tunnel.State) = refresh()
    }

    /** The VPN running right now, or null. */
    val active = MutableStateFlow<Kind?>(null)

    val conf: File get() = File(app.filesDir, "surfshark.conf")
    fun hasSurfshark() = conf.exists()
    fun hasTailscale() = runCatching { app.packageManager.getPackageInfo(TAILSCALE_PACKAGE, 0) }.isSuccess

    fun init(context: Context) {
        app = context
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Stato VPN", NotificationManager.IMPORTANCE_LOW)
        )
        val vpns = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        app.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(vpns, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
        })
        refresh()
    }

    private fun surfsharkUp() = backend.getState(tunnel) == Tunnel.State.UP

    @Suppress("DEPRECATION") // allNetworks is the simplest way to ask "is any VPN up?"
    private fun anyVpnUp(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }

    // shortcut: a VPN that is not ours is taken to be Tailscale; check the owner if other VPN apps matter.
    fun refresh() {
        val now = when {
            surfsharkUp() -> Kind.SURFSHARK
            anyVpnUp() -> Kind.TAILSCALE
            else -> null
        }
        active.value = now
        notify(now)
    }

    private fun tailscale(on: Boolean) = app.sendBroadcast(
        Intent(if (on) "com.tailscale.ipn.CONNECT_VPN" else "com.tailscale.ipn.DISCONNECT_VPN")
            .setClassName(TAILSCALE_PACKAGE, "com.tailscale.ipn.IPNReceiver")
    )

    /** Needs the VPN permission (VpnService.prepare) first when turning Surfshark on. */
    suspend fun turnOn(kind: Kind) = withContext(Dispatchers.IO) {
        when (kind) {
            Kind.SURFSHARK -> {
                if (active.value == Kind.TAILSCALE) tailscale(false)
                backend.setState(tunnel, Tunnel.State.UP, conf.inputStream().use { Config.parse(it) })
            }
            Kind.TAILSCALE -> {
                if (surfsharkUp()) backend.setState(tunnel, Tunnel.State.DOWN, null)
                tailscale(true)
            }
        }
        refresh()
    }

    suspend fun turnOff() = withContext(Dispatchers.IO) {
        if (surfsharkUp()) backend.setState(tunnel, Tunnel.State.DOWN, null)
        if (active.value == Kind.TAILSCALE) tailscale(false)
        delay(800)
        refresh()
    }

    private fun notify(kind: Kind?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val toggle = PendingIntent.getActivity(
            app, 1, Intent(app, MainActivity::class.java).setAction(ACTION_TOGGLE), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(if (kind == null) "VPN spente" else "${kind.label} attivo")
            .setContentText(
                when (kind) {
                    Kind.TAILSCALE -> "Connesso alla tua tailnet"
                    Kind.SURFSHARK -> "Il tuo traffico è protetto"
                    null -> "Tocca Accendi per connetterti"
                }
            )
            .setColor(kind?.color ?: 0xFF6B7280.toInt())
            .setOngoing(kind != null)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, if (kind == null) "Accendi" else "Spegni", toggle)
            .build()
        NotificationManagerCompat.from(app).notify(1, notification)
    }
}

val Kind.color get() = if (this == Kind.TAILSCALE) 0xFF4A5CF7.toInt() else 0xFF16C4B4.toInt()
