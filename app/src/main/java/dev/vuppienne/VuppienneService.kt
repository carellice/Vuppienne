// VPN service in the shape of Tailscale's IPNService (BSD-3-Clause), shared with Surfshark.
package dev.vuppienne

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import java.net.InetSocketAddress
import java.util.UUID
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import libtailscale.Libtailscale

class VuppienneService : VpnService(), libtailscale.IPNService {
    private val id = UUID.randomUUID().toString()
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    @Volatile private var closed = false
    private var restart: Job? = null
    /** The apps chosen in "App e VPN", as the engine sees them. */
    @Volatile private var appUids = emptySet<Int>()

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            notificationManager().createNotificationChannel(NotificationChannel(CHANNEL, "Stato VPN", NotificationManager.IMPORTANCE_LOW))
            notificationManager().createNotificationChannel(NotificationChannel(SWITCH_CHANNEL, "Cambio di rete", NotificationManager.IMPORTANCE_DEFAULT))
        }
        NetworkChangeCallback.listener = { network -> setUnderlyingNetworks(network?.let { arrayOf(it) }) }
        NetworkChangeCallback.onSwitch = ::networkSwitched
    }

    /** Wi-Fi to mobile data or back: restarts Tailscale, if it is on and the setting asks for it. */
    private fun networkSwitched(mobile: Boolean) {
        if (!Vpn.restartOnSwitch) return
        restart?.cancel()
        restart = scope.launch {
            delay(2_000) // the new network settles; flipping back and forth restarts once
            if (closed || !Vpn.state.value.tailscaleOn) return@launch
            val network = if (mobile) "dati mobili" else "Wi-Fi"
            // once off, it must come back on even if the network changes again
            withContext(NonCancellable) {
                notificationManager().cancel(SWITCH_NOTIFICATION) // a leftover one would keep this from alerting
                notifySwitch("Ora usi: $network", "Riavvio Tailscale…")
                val ok = runCatching { Vpn.restartTailscale() }.isSuccess
                if (ok) notifySwitch("Ora usi: $network", "Tailscale riavviato")
                else notifySwitch("Tailscale non è ripartito", "Tocca per aprire D Net e riaccenderlo")
            }
        }
    }

    private fun notifySwitch(title: String, text: String) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        notificationManager().notify(
            SWITCH_NOTIFICATION,
            NotificationCompat.Builder(this, SWITCH_CHANNEL).setSmallIcon(R.drawable.ic_notify).setColor(0xFFFFB800.toInt())
                .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (closed) return START_NOT_STICKY
            scope.launch {
                runCatching { Vpn.switch(this@VuppienneService, tailscale = false, surfshark = false, stopWhenIdle = false) }
                close()
            }
            return START_NOT_STICKY
        }
        startInForeground(notification(Vpn.state.value))
        scope.launch { Vpn.state.collect { s -> if (!closed) notificationManager().notify(NOTIFICATION, notification(s)) } }
        thread {
            Libtailscale.requestVPN(this)
            Vpn.onServiceReady()
        }
        return START_STICKY
    }

    private fun startInForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        else startForeground(NOTIFICATION, n)
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun notification(s: Vpn.State): Notification {
        val (title, text) = Vpn.statusText(s)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VuppienneService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(if (s.anyOn) 0xFFFFB800.toInt() else 0xFFB8AA8D.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Spegni", stop)
            .build()
    }

    override fun id(): String = id
    override fun protect(fd: Int): Boolean = super.protect(fd)
    override fun updateVpnStatus(active: Boolean) {}
    override fun disconnectVPN() = stopSelf()

    override fun close() {
        if (closed) return
        closed = true
        Vpn.onServiceGone()
        thread { Libtailscale.serviceDisconnect(this) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        // another VPN app took over
        close()
        super.onRevoke()
    }

    override fun onDestroy() {
        NetworkChangeCallback.listener = null
        NetworkChangeCallback.onSwitch = null
        close()
        scope.cancel()
        super.onDestroy()
    }

    override fun newBuilder(tailscale: Boolean, internet: Boolean): libtailscale.VPNServiceBuilder {
        val b = Builder()
            .setSession("D Net")
            .setConfigureIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .allowFamily(OsConstants.AF_INET)
            .allowFamily(OsConstants.AF_INET6)
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
        b.setUnderlyingNetworks(NetworkChangeCallback.defaultNetwork?.let { arrayOf(it) })
        // D Net itself always stays in the VPN: its diagnostics test it from the inside
        val apps = Vpn.apps - packageName
        appUids = apps.mapNotNull { runCatching { packageManager.getPackageUid(it, 0) }.getOrNull() }.toSet()
        // while the other VPN is on too, the apps left out of one still need this one, and the engine sorts their traffic
        val sorted = when (Vpn.appsFor) {
            Vpn.AppsFor.BOTH -> false
            Vpn.AppsFor.TAILSCALE -> internet
            Vpn.AppsFor.INTERNET -> tailscale
        }
        if (apps.isNotEmpty() && !sorted) for (pkg in if (Vpn.onlyApps) apps + packageName else apps) {
            // fails for an app uninstalled since
            runCatching { if (Vpn.onlyApps) b.addAllowedApplication(pkg) else b.addDisallowedApplication(pkg) }
        }
        return VpnBuilder(b)
    }

    override fun splitsApps() = Vpn.apps.isNotEmpty() && Vpn.appsFor != Vpn.AppsFor.BOTH

    override fun appVPNs(uid: Int): Int = when {
        uid == applicationInfo.uid || (uid in appUids) == Vpn.onlyApps -> TAILSCALE or INTERNET
        Vpn.appsFor == Vpn.AppsFor.TAILSCALE -> INTERNET
        else -> TAILSCALE
    }

    override fun connectionOwner(protocol: Int, src: String, srcPort: Int, dst: String, dstPort: Int): Int {
        if (Build.VERSION.SDK_INT < 29) return -1
        return runCatching {
            getSystemService(ConnectivityManager::class.java)
                .getConnectionOwnerUid(protocol, InetSocketAddress(src, srcPort), InetSocketAddress(dst, dstPort))
        }.getOrDefault(-1) // fails once another VPN app has taken over
    }

    companion object {
        const val ACTION_STOP = "dev.vuppienne.STOP"
        private const val CHANNEL = "status"
        private const val NOTIFICATION = 1
        private const val SWITCH_CHANNEL = "switch"
        private const val SWITCH_NOTIFICATION = 2
        // the engine's bits for what an app uses (go/approute)
        private const val TAILSCALE = 1
        private const val INTERNET = 2
    }
}

private class VpnBuilder(private val b: VpnService.Builder) : libtailscale.VPNServiceBuilder {
    override fun addAddress(addr: String, prefix: Int) { b.addAddress(addr, prefix) }
    override fun addDNSServer(addr: String) { b.addDnsServer(addr) }
    override fun addRoute(addr: String, prefix: Int) { b.addRoute(addr, prefix) }
    override fun excludeRoute(addr: String, prefix: Int) {
        if (Build.VERSION.SDK_INT >= 33) b.excludeRoute(android.net.IpPrefix(java.net.InetAddress.getByName(addr), prefix))
    }
    override fun addSearchDomain(domain: String) { b.addSearchDomain(domain) }
    override fun setMTU(mtu: Int) { b.setMtu(mtu) }
    override fun establish(): libtailscale.ParcelFileDescriptor? =
        b.establish()?.let { pfd -> libtailscale.ParcelFileDescriptor { pfd.detachFd() } }
}
